#!/usr/bin/env python3
"""Buat varian model yang lebih kecil (int8 dinamis, int8 statis QDQ, fp16) dari isnet-anime untuk dibandingkan akurasinya."""
import sys, os, glob
import numpy as np, cv2
from PIL import Image
import onnx
from onnxruntime.quantization import quantize_dynamic, quantize_static, QuantType, QuantFormat, CalibrationDataReader, CalibrationMethod
from onnxruntime.quantization.shape_inference import quant_pre_process

SRC = sys.argv[1]; RES = 'app/src/main/res/drawable-nodpi'
os.makedirs('models', exist_ok=True)

def prep(img):
    im = cv2.resize(img, (1024, 1024), interpolation=cv2.INTER_AREA).astype(np.float32)
    im = im / max(im.max(), 1e-6)
    im = (im - np.array([0.485, 0.456, 0.406], np.float32))
    return im.transpose(2, 0, 1)[None].astype(np.float32)

def samples():
    rgba = np.array(Image.open(f'{RES}/d0.webp').convert('RGBA'))
    H, W = rgba.shape[:2]; gt = rgba[..., 3:4].astype(np.float32) / 255; fg = rgba[..., :3].astype(np.float32)
    out = []
    for n in ('d4', 'd5', 'd6'):
        b = np.array(Image.open(f'{RES}/{n}.jpg').convert('RGB'))
        h, w = b.shape[:2]; s = max(W / w, H / h)
        b = cv2.resize(b, (int(np.ceil(w * s)), int(np.ceil(h * s))))[:H, :W]
        out.append((gt * fg + (1 - gt) * b).astype(np.uint8))
    out.append((gt * fg + (1 - gt) * np.array([200, 120, 90], np.float32)).astype(np.uint8))
    for n in ('d1', 'd3'):
        out.append(np.array(Image.open(f'{RES}/{n}.jpg').convert('RGB')))
    return out

class Reader(CalibrationDataReader):
    def __init__(self, name):
        self.it = iter([{name: prep(x)} for x in samples()])
    def get_next(self): return next(self.it, None)

m = onnx.load(SRC); iname = m.graph.input[0].name
print('input', iname)
print('orig MB', os.path.getsize(SRC) / 1e6)

quantize_dynamic(SRC, 'models/isnet-anime-dyn.onnx', weight_type=QuantType.QUInt8)
print('dyn MB', os.path.getsize('models/isnet-anime-dyn.onnx') / 1e6)

try:
    from onnxconverter_common import float16
    m16 = float16.convert_float_to_float16(onnx.load(SRC), keep_io_types=True)
    onnx.save(m16, 'models/isnet-anime-fp16.onnx')
    print('fp16 MB', os.path.getsize('models/isnet-anime-fp16.onnx') / 1e6)
except Exception as e:
    print('fp16 gagal', e)

def free(src, dst):
    mm = onnx.load(src)
    for t in list(mm.graph.input) + list(mm.graph.output):
        for i, d in enumerate(t.type.tensor_type.shape.dim):
            if i >= 2:
                d.ClearField('dim_value'); d.dim_param = f'd{i}'
    del mm.graph.value_info[:]
    onnx.save(mm, dst)
    print(dst, os.path.getsize(dst) / 1e6)

for a, b in ((SRC, 'models/isnet-anime-free.onnx'), ('models/isnet-anime-dyn.onnx', 'models/isnet-anime-dyn-free.onnx')):
    try: free(a, b)
    except Exception as e: print('free gagal', a, repr(e))

try:
    quant_pre_process(SRC, 'models/_pre.onnx')
    quantize_static('models/_pre.onnx', 'models/isnet-anime-q8.onnx', Reader(iname), quant_format=QuantFormat.QDQ,
                    per_channel=True, weight_type=QuantType.QInt8, activation_type=QuantType.QUInt8,
                    calibrate_method=CalibrationMethod.MinMax)
    print('q8 MB', os.path.getsize('models/isnet-anime-q8.onnx') / 1e6)
    free('models/isnet-anime-q8.onnx', 'models/isnet-anime-q8-free.onnx')
except Exception as e:
    print('q8 gagal', repr(e))
