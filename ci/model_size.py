#!/usr/bin/env python3
"""Buat varian model pemisah dengan ukuran masukan lebih kecil (768/640): memori & waktu jauh lebih hemat.
Pemakaian: model_size.py masuk.onnx keluar.onnx UKURAN   (tanpa pustaka tambahan, protobuf ditulis ulang langsung)"""
import sys,struct
def rv(b,i):
    s=0; r=0
    while True:
        c=b[i]; r|=(c&127)<<s; i+=1
        if c<128: return r,i
        s+=7
def wv(n):
    o=bytearray()
    while True:
        c=n&127; n>>=7
        o.append(c|(128 if n else 0))
        if not n: return bytes(o)
def fields(b):
    i=0
    while i<len(b):
        s=i; k,i=rv(b,i); f,w=k>>3,k&7
        if w==0: v,i=rv(b,i)
        elif w==1: v=b[i:i+8]; i+=8
        elif w==2:
            n,i=rv(b,i); v=b[i:i+n]; i+=n
        elif w==5: v=b[i:i+4]; i+=4
        else: raise ValueError(w)
        yield f,w,v,b[s:i]
def ld(f,p): return wv((f<<3)|2)+wv(len(p))+p
def sub(b,num,fn): return b''.join(ld(num,fn(v)) if f==num and w==2 else raw for f,w,v,raw in fields(b))
S=int(sys.argv[3])
def patch_tensor(t):
    fl=list(fields(t)); typ=[v for f,w,v,r in fl if f==2]
    if not typ or typ[0]!=7: return bytes(t)
    raw=[v for f,w,v,r in fl if f==9]
    i64=[v for f,w,v,r in fl if f==7]
    if raw: vals=list(struct.unpack('<%dq'%(len(raw[0])//8),raw[0]))
    else:
        vals=[]
        for f,w,v,r in fl:
            if f==7:
                if w==0: vals.append(v)
                else:
                    j=0
                    while j<len(v): x,j=rv(v,j); vals.append(x)
    if len(vals)!=4 or vals[2]!=vals[3] or vals[2] not in (32,64,128,256,512,1024): return bytes(t)
    vals[2]=vals[3]=vals[2]*S//1024
    out=[]; done=False
    for f,w,v,r in fl:
        if f==9: out.append(ld(9,struct.pack('<%dq'%len(vals),*vals)))
        elif f==7:
            if not done: out.append(ld(7,b''.join(wv(x) for x in vals))); done=True
        else: out.append(bytes(r))
    return b''.join(out)
def node(n):
    fl=list(fields(n))
    op=[bytes(v) for f,w,v,r in fl if f==4]
    if op!=[b'Constant']: return bytes(n)
    return sub(n,5,lambda a: sub(a,5,patch_tensor))
def graph(g):
    o=[]
    for f,w,v,raw in fields(g):
        if f==5: o.append(ld(5,patch_tensor(v)))
        elif f==1: o.append(ld(1,node(v)))
        elif f in (11,12):
            def dims2(shape):
                x=[]; i=0
                for ff,ww,vv,rr in fields(shape):
                    if ff==1:
                        x.append(ld(1,wv((1<<3)|0)+wv(S)) if i>=2 else bytes(rr)); i+=1
                    else: x.append(bytes(rr))
                return b''.join(x)
            o.append(ld(f,sub(v,2,lambda t: sub(t,1,lambda tt: sub(tt,2,dims2)))))
        elif f==13: pass
        else: o.append(bytes(raw))
    return b''.join(o)
m=memoryview(open(sys.argv[1],'rb').read())
out=b''.join(ld(7,graph(v)) if f==7 else bytes(raw) for f,w,v,raw in fields(m))
open(sys.argv[2],'wb').write(out); print(S,len(out))
