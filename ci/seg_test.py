#!/usr/bin/env python3
"""Uji akurasi pemisah orang/latar (rancangan = persis alur yang dipakai aplikasi) terhadap gambar yang hasil benarnya diketahui.
Gambar uji: d0.webp (karakter anime ber-alpha = kebenaran dasar) ditempel pada berbagai latar; d1..d3 untuk penilaian visual."""
import os, sys, time, json, resource
import numpy as np, cv2
from PIL import Image
import onnxruntime as ort

RES = 'app/src/main/res/drawable-nodpi'
OUT = sys.argv[1] if len(sys.argv) > 1 else 'out'
MODELS = [m for m in (sys.argv[2].split(',') if len(sys.argv) > 2 else ['isnet-general-use']) if os.path.exists(f'models/{m}.onnx')]
SKIP_PHOTO2 = True
os.makedirs(OUT, exist_ok=True)
LOG = open(f'{OUT}/report.txt', 'w')
def log(*a):
    s = ' '.join(str(x) for x in a); print(s, flush=True); LOG.write(s + '\n'); LOG.flush()

def mem_mb(): return resource.getrusage(resource.RUSAGE_SELF).ru_maxrss / 1024

# ---------- model ----------
def session(name):
    so = ort.SessionOptions(); so.intra_op_num_threads = 4
    if os.environ.get('NOARENA'):
        so.enable_cpu_mem_arena = False; so.enable_mem_pattern = False
    s = ort.InferenceSession(f'models/{name}.onnx', so, providers=['CPUExecutionProvider'])
    log(f'[{name}] input', s.get_inputs()[0].name, s.get_inputs()[0].shape, 'output', [(o.name, o.shape) for o in s.get_outputs()][:3])
    return s

def run_model(s, img, S, mean=(0.485, 0.456, 0.406), std=(1.0, 1.0, 1.0)):
    im = cv2.resize(img, (S, S), interpolation=cv2.INTER_AREA if max(img.shape[:2]) > S else cv2.INTER_CUBIC).astype(np.float32)
    im = im / max(im.max(), 1e-6)
    im = (im - np.array(mean, np.float32)) / np.array(std, np.float32)
    x = im.transpose(2, 0, 1)[None].astype(np.float32)
    out = s.run(None, {s.get_inputs()[0].name: x})[0]
    p = out[0, 0]
    mi, ma = float(p.min()), float(p.max())
    return (p - mi) / max(ma - mi, 1e-6)

# ---------- pascaproses ----------
def box(a, r):
    return cv2.boxFilter(a, -1, (2 * r + 1, 2 * r + 1), borderType=cv2.BORDER_REFLECT)

def guided(I, p, r, eps):
    """penyaring terpandu (He et al.): I abu-abu 0..1, p topeng 0..1"""
    mI, mp = box(I, r), box(p, r)
    cov = box(I * p, r) - mI * mp
    var = box(I * I, r) - mI * mI
    a = cov / (var + eps)
    b = mp - a * mI
    return box(a, r) * I + box(b, r)

def components(alpha, keep_ratio=0.10, grow=12):
    m = (alpha > 0.5).astype(np.uint8)
    n, lab, st, _ = cv2.connectedComponentsWithStats(m, connectivity=8)
    if n <= 1: return alpha, None
    areas = st[1:, cv2.CC_STAT_AREA]; big = areas.max()
    keep = np.zeros(alpha.shape, np.uint8)
    for i, a in enumerate(areas):
        if a >= keep_ratio * big: keep[lab == i + 1] = 1
    k = cv2.dilate(keep, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * grow + 1, 2 * grow + 1)))
    return alpha * k, keep

def fill_pushpull(img, valid):
    """isi area tak-valid dengan warna sekitar (piramida dorong-tarik); img float32 HxWx3, valid float32 HxW (1 = diketahui)"""
    levels = []
    I = img * valid[..., None]; W = valid.copy()
    while True:
        levels.append((I, W))
        h, w = W.shape
        if max(h, w) <= 1: break
        I = cv2.resize(I, (max(1, w // 2), max(1, h // 2)), interpolation=cv2.INTER_AREA)
        W = cv2.resize(W, (max(1, w // 2), max(1, h // 2)), interpolation=cv2.INTER_AREA)
    I, W = levels[-1]
    F = I / np.maximum(W[..., None], 1e-6)
    for I, W in reversed(levels[:-1]):
        h, w = W.shape
        up = cv2.resize(F, (w, h), interpolation=cv2.INTER_LINEAR)
        col = I / np.maximum(W[..., None], 1e-6)
        c = np.clip(W * 2.0, 0, 1)[..., None]       # sel yang sebagian besar diketahui dipercaya
        F = c * col + (1 - c) * up
    return F

def cutout(img_u8, p, ref_gray=None, ref_r=8, ref_eps=1e-4, lo=0.04, hi=0.96, keep=True, refine=True):
    H, W = img_u8.shape[:2]
    q = cv2.resize(p, (W, H), interpolation=cv2.INTER_CUBIC).clip(0, 1)
    if refine:
        g = cv2.cvtColor(img_u8, cv2.COLOR_RGB2GRAY).astype(np.float32) / 255
        r = max(2, int(round(ref_r * max(H, W) / 1600)))
        q = guided(g, q, r, ref_eps).clip(0, 1)
    q = ((q - lo) / (hi - lo)).clip(0, 1)
    if keep: q, _ = components(q)
    return q

def build_layers(img_u8, alpha):
    """latar yang ditambal di bawah orang + warna depan bebas-kontaminasi; kotak orang"""
    img = img_u8.astype(np.float32) / 255
    H, W = alpha.shape
    sil = (alpha > 0.01).astype(np.uint8)
    d = max(2, int(round(3 * max(H, W) / 1600)))
    sil = cv2.dilate(sil, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * d + 1, 2 * d + 1))).astype(np.float32)
    valid = 1 - sil
    fill = fill_pushpull(img, valid)
    # tepi: F = (I - (1-a) B) / a
    a = alpha[..., None]
    F = np.where(a > 0.04, (img - (1 - a) * fill) / np.maximum(a, 0.04), fill).clip(0, 1)
    F = np.where(a > 0.97, img, F)
    soft = cv2.GaussianBlur(sil, (0, 0), 1.2)[..., None]
    bg = soft * fill + (1 - soft) * img
    ys, xs = np.where(alpha > 0.5)
    box_ = [xs.min() / W, ys.min() / H, (xs.max() + 1) / W, (ys.max() + 1) / H] if len(xs) else [0, 0, 1, 1]
    return bg.clip(0, 1), F, box_

def comp(F, a, B, dx=0, dy=0):
    M = np.float32([[1, 0, dx], [0, 1, dy]])
    H, W = a.shape
    Fs = cv2.warpAffine(F, M, (W, H), borderMode=cv2.BORDER_CONSTANT)
    As = cv2.warpAffine(a, M, (W, H), borderMode=cv2.BORDER_CONSTANT)
    return Fs * As[..., None] + B * (1 - As[..., None])

def shift(B, dx, dy):
    H, W = B.shape[:2]
    return cv2.warpAffine(B, np.float32([[1, 0, dx], [0, 1, dy]]), (W, H), borderMode=cv2.BORDER_REPLICATE)

# ---------- data ----------
def load_rgba(name):
    return np.array(Image.open(f'{RES}/{name}').convert('RGBA'))

def cover(img, W, H):
    h, w = img.shape[:2]; s = max(W / w, H / h)
    r = cv2.resize(img, (int(np.ceil(w * s)), int(np.ceil(h * s))), interpolation=cv2.INTER_AREA)
    y0 = (r.shape[0] - H) // 2; x0 = (r.shape[1] - W) // 2
    return r[y0:y0 + H, x0:x0 + W]

def backgrounds(W, H):
    rng = np.random.RandomState(3)
    bgs = {}
    bgs['flat'] = np.full((H, W, 3), (120, 160, 220), np.uint8)
    for n in ('d4', 'd5', 'd6'):
        bgs[n] = cover(np.array(Image.open(f'{RES}/{n}.jpg').convert('RGB')), W, H)
    if not SKIP_PHOTO2: bgs['photo2'] = cover(np.array(Image.open(f'{RES}/d2.jpg').convert('RGB')), W, H)
    yy, xx = np.mgrid[0:H, 0:W]
    stripes = (((xx // 24 + yy // 24) % 2) * 120 + 70).astype(np.uint8)
    bgs['check'] = np.stack([stripes, (stripes * .6).astype(np.uint8), 255 - stripes], -1)
    bgs['noise'] = (rng.rand(H, W, 3) * 255).astype(np.uint8)
    return bgs

def metrics(alpha, gt):
    a = alpha > .5; g = gt > .5
    iou = (a & g).sum() / max((a | g).sum(), 1)
    mae = np.abs(alpha - gt).mean()
    k = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (9, 9))
    band = cv2.dilate(g.astype(np.uint8), k) - cv2.erode(g.astype(np.uint8), k)
    bm = band > 0
    bmae = np.abs(alpha - gt)[bm].mean() if bm.any() else 0
    return iou, mae, bmae

def checker(H, W):
    yy, xx = np.mgrid[0:H, 0:W]
    c = (((xx // 16 + yy // 16) % 2) * 60 + 150).astype(np.float32) / 255
    return np.stack([c, c, c], -1)

def save(name, arr):
    arr = (np.clip(arr, 0, 1) * 255).astype(np.uint8) if arr.dtype != np.uint8 else arr
    Image.fromarray(arr).save(f'{OUT}/{name}')

def main():
    rgba = load_rgba('d0.webp')
    H, W = rgba.shape[:2]
    gt = rgba[..., 3].astype(np.float32) / 255
    fgimg = rgba[..., :3].astype(np.float32)
    bgs = backgrounds(W, H)
    summary = {}
    for mname in MODELS:
        s = session(mname)
        for S in ([1024, 768, 512] if '--sizes' in sys.argv else [1024]):
            try:
                tot = []
                t_all = 0
                for bn, bg in bgs.items():
                    img = (gt[..., None] * fgimg + (1 - gt[..., None]) * bg).clip(0, 255).astype(np.uint8)
                    t0 = time.time(); p = run_model(s, img, S); dt = time.time() - t0; t_all += dt
                    if os.environ.get('ONE'):
                        log(f'{mname} satu gambar: {dt:.2f}s, memori puncak setelah inferensi={mem_mb():.0f} MB (NOARENA={os.environ.get("NOARENA")})'); sys.exit(0)
                    raw = cutout(img, p, keep=False, refine=False, lo=0, hi=1)
                    mid = cutout(img, p, keep=True, refine=False)
                    fin = cutout(img, p, keep=True, refine=False)
                    r = [metrics(x, gt) for x in (raw, mid, fin)]
                    tot.append(r)
                    log(f'{mname} S={S} bg={bn}: t={dt:.2f}s  raw IoU={r[0][0]:.4f} MAE={r[0][1]:.4f} | +komponen IoU={r[1][0]:.4f} MAE={r[1][1]:.4f} | +terpandu IoU={r[2][0]:.4f} MAE={r[2][1]:.4f} bandMAE={r[2][2]:.4f}')
                    if S == 1024 or True:
                        save(f'{mname}_{S}_{bn}_img.png', img)
                        save(f'{mname}_{S}_{bn}_alpha.png', np.concatenate([gt, fin, np.abs(fin - gt) * 4], 1))
                t = np.array(tot)
                log(f'== {mname} S={S}: rata-rata IoU raw={t[:,0,0].mean():.4f} komp={t[:,1,0].mean():.4f} terpandu={t[:,2,0].mean():.4f}  MAE terpandu={t[:,2,1].mean():.4f}  bandMAE={t[:,2,2].mean():.4f}  min IoU={t[:,2,0].min():.4f}  waktu/gambar={t_all/len(bgs):.2f}s  memori puncak={mem_mb():.0f} MB')
                summary[f'{mname}_{S}'] = float(t[:, 2, 0].mean())
            except Exception as e:
                log(f'{mname} S={S} gagal: {e}')
        # penilaian visual pada d1..d3 + uji layer & paralaks pada semuanya
        for n in ('d1', 'd2', 'd3', 'd0'):
            img = np.array(Image.open(f'{RES}/{n}.jpg').convert('RGB')) if n != 'd0' else np.array(Image.open(f'{RES}/d0.webp').convert('RGB'))
            if n == 'd0':
                img = (gt[..., None] * fgimg + (1 - gt[..., None]) * bgs['d5']).clip(0, 255).astype(np.uint8)
            t0 = time.time(); p = run_model(s, img, 1024); dt = time.time() - t0
            a = cutout(img, p)
            t1 = time.time(); B, F, bx = build_layers(img, a); dt2 = time.time() - t1
            I = img.astype(np.float32) / 255
            rest = comp(F, a, B)
            psnr = 10 * np.log10(1 / max(((rest - I) ** 2).mean(), 1e-12))
            log(f'{mname} {n}: model {dt:.2f}s, layer {dt2:.2f}s, kotak={np.round(bx,3).tolist()}, PSNR diam vs asli={psnr:.2f} dB')
            hh, ww = a.shape
            d = int(.03 * ww)
            panel = np.concatenate([I,
                                    np.stack([a] * 3, -1),
                                    comp(F, a, checker(hh, ww)),
                                    B,
                                    comp(F, a, shift(B, d, 0), -d // 3, 0),
                                    comp(F, a, shift(B, -d, 0), d // 3, 0)], 1)
            sc = 700 / panel.shape[1] * 3 if panel.shape[1] > 2100 else 1
            panel = cv2.resize(panel, (int(panel.shape[1] * 0.5), int(panel.shape[0] * 0.5)), interpolation=cv2.INTER_AREA)
            save(f'{mname}_{n}_panel.png', panel)
    json.dump(summary, open(f'{OUT}/summary.json', 'w'))

main()
