import numpy as np, onnxruntime as ort, subprocess, os, tarfile, time, json, urllib.request
from concurrent.futures import ProcessPoolExecutor
os.makedirs("out",exist_ok=True); notes={}; S=None
def models():
    o=ort.SessionOptions(); o.intra_op_num_threads=1; o.inter_op_num_threads=1
    return [ort.InferenceSession(f+".onnx",o,providers=["CPUExecutionProvider"]) for f in ("melspectrogram","embedding_model")]
def emb(x):
    """x: 16 kHz, -1..1. One row every 80 ms, as int8 in steps of 0.55."""
    global S
    if S is None: S=models()
    M,E=S; mi,ei=M.get_inputs()[0].name,E.get_inputs()[0].name; x=(np.clip(x,-1,1)*32767).astype(np.float32)
    if len(x)<16000: return np.zeros((0,96),np.int8)
    m=np.concatenate([M.run(None,{mi:x[None,i:i+1760]})[0].reshape(8,32) for i in range(0,len(x)-1759,1280)])/10+2
    n=(len(m)-76)//8+1
    if n<1: return np.zeros((0,96),np.int8)
    out=[E.run(None,{ei:np.stack([m[i*8:i*8+76] for i in range(a,min(n,a+64))])[...,None].astype(np.float32)})[0].reshape(-1,96) for a in range(0,n,64)]
    return np.clip(np.round(np.concatenate(out)/.55),-127,127).astype(np.int8)
def one(b):
    p=subprocess.run(["ffmpeg","-v","error","-i","pipe:0","-ac","1","-ar","16000","-f","f32le","-"],input=b,capture_output=True); return emb(np.frombuffer(p.stdout,np.float32))
def files(url,want,most):
    n=0
    with urllib.request.urlopen(urllib.request.Request(url,headers={"User-Agent":"kish"}),timeout=60) as r, tarfile.open(fileobj=r,mode="r|*") as t:
        for m in t:
            if m.isfile() and want(m.name):
                yield t.extractfile(m).read(); n+=1
                if n>=most: return
def do(name,url,want,most=10**9):
    t=time.time()
    try:
        with ProcessPoolExecutor(4) as ex:
            rows=[]; todo=[]
            for b in files(url,want,most):
                todo.append(ex.submit(one,b))
                if len(todo)>200: rows.append(todo.pop(0).result())
            rows+=[f.result() for f in todo]
        rows=[r for r in rows if len(r)]; a=np.concatenate(rows); np.savez_compressed(f"out/{name}.npz",x=a,n=np.array([len(r) for r in rows]))
        notes[name]=dict(files=len(rows),hours=round(len(a)*.08/3600,2),seconds=round(time.time()-t))
    except Exception as e: notes[name]=repr(e)[:300]
    print(name,notes[name],flush=True); json.dump(notes,open("out/notes.json","w"),indent=1)
if __name__=="__main__":
    flac=lambda n: n.endswith(".flac"); wav=lambda n: n.endswith(".wav")
    do("libri_dev","https://www.openslr.org/resources/12/dev-clean.tar.gz",flac)
    do("libri_test","https://www.openslr.org/resources/12/test-clean.tar.gz",flac,1500)
    for l in ("kn_in","hi_in","te_in","en_us"):
        for s in ("dev","test"): do(f"fleurs_{l}_{s}",f"https://huggingface.co/datasets/google/fleurs/resolve/main/data/{l}/audio/{s}.tar.gz",wav,500)
    do("musan_noise","https://www.openslr.org/resources/17/musan.tar.gz",lambda n: wav(n) and "/noise/" in n)
    do("musan_music","https://www.openslr.org/resources/17/musan.tar.gz",lambda n: wav(n) and "/music/" in n,120)
