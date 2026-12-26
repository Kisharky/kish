"""Turns the spoken clips into what the wake model sees. usage: feat.py <name of clips> <copies> <out>"""
import sys, pickle, numpy as np, onnxruntime as ort, random, os
from scipy.signal import fftconvolve, butter, sosfilt, resample_poly
name,copies,out=sys.argv[1],int(sys.argv[2]),sys.argv[3]; rng=np.random.default_rng(abs(hash(name))%2**31 if len(sys.argv)<5 else int(sys.argv[4])); random.seed(int(rng.integers(1e9)))
o=ort.SessionOptions(); o.intra_op_num_threads=1; o.inter_op_num_threads=1
M=ort.InferenceSession("oww/mel_unclipped.onnx",o,providers=["CPUExecutionProvider"]); E=ort.InferenceSession("oww/embedding_model.onnx",o,providers=["CPUExecutionProvider"])
mi,ei=M.get_inputs()[0].name,E.get_inputs()[0].name
def mel(x): # as the phone does it, in pieces of 8 rows: each piece is cut off 80 dB below its own loudest part
    m=M.run(None,{mi:x[None].astype(np.float32)})[0].reshape(-1,32); m=m[:len(m)//8*8].reshape(-1,8,32)
    return np.maximum(m,m.max((1,2),keepdims=True)-80).reshape(-1,32)/10+2
def emb(m):
    n=(len(m)-76)//8+1
    if n<1: return np.zeros((0,96),np.float32)
    w=np.stack([m[i*8:i*8+76] for i in range(n)])[...,None].astype(np.float32)
    return E.run(None,{ei:w})[0].reshape(n,96)
NOISE=None
def babble():
    global NOISE
    if NOISE is None: NOISE=[c[1] for c in pickle.load(open("t/neg_b.pkl","rb"))] if os.path.exists("t/neg_b.pkl") else [c[1] for c in pickle.load(open("t/hard_b.pkl","rb"))]
    return NOISE
def coloured(n):
    k=rng.choice([0,1,2,3])
    w=rng.normal(size=n)
    if k==1: w=np.convolve(w,np.ones(24)/24**.5,"same")
    if k==2: w=np.convolve(w,np.ones(90)/90**.5,"same")+.1*rng.normal(size=n)
    if k==3: t=np.arange(n)/16000; f=rng.uniform(80,240); w=.4*w+sum(np.sin(2*np.pi*f*h*t+rng.uniform(0,6))/h for h in range(1,6))
    return w/np.sqrt((w**2).mean()+1e-9)
def room(x):
    n=int(16000*rng.uniform(.08,.5)); h=rng.normal(size=n)*np.exp(-np.arange(n)/(n/6.9)); h[0]=0; h*=rng.uniform(.05,.6)/np.sqrt((h**2).sum()); h[0]=1
    return fftconvolve(x,h)[:len(x)]
def line(x):
    r=rng.random()
    if r<.3: x=resample_poly(resample_poly(x,1,2),2,1)[:len(x)]; x=sosfilt(butter(2,250,"hp",fs=16000,output="sos"),x) # an old-fashioned Bluetooth call
    elif r<.65: x=sosfilt(butter(2,[120,7000],"bp",fs=16000,output="sos"),x)
    if rng.random()<.25: x=np.tanh(x/9000)*9000
    return x
def scene(x,wake,clean=False):
    """The clip in a room, with something before and after it. Also where it ends, in samples."""
    lead=int(16000*rng.uniform(1.0,1.6)); tail=int(16000*rng.uniform(.7,1.1)); x=x.astype(np.float32)
    if not clean and rng.random()<.35: k=2**rng.uniform(-.2,.2); x=np.interp(np.arange(0,len(x)-1,k),np.arange(len(x)),x).astype(np.float32)
    n=lead+len(x)+tail; y=np.zeros(n,np.float32); y[lead:lead+len(x)]=x
    if not clean:
        B=babble()
        if rng.random()<.35: b=B[rng.integers(len(B))].astype(np.float32); g=int(16000*rng.uniform(.08,.6)); b=b[-max(1,lead-g):]; y[lead-g-len(b):lead-g]+=b*rng.uniform(.5,1.1)
        if rng.random()<.4: b=B[rng.integers(len(B))].astype(np.float32); g=int(16000*rng.uniform(.0,.35)); s=lead+len(x)+g; m=min(len(b),n-s); y[s:s+m]+=b[:max(0,m)]*rng.uniform(.6,1.1)
        if rng.random()<.6: y=room(y)
    level=10**rng.uniform(2.4,4.1)/ (np.sqrt((x**2).mean())+1e-6); y*=level if not clean else .3
    if not clean:
        s=np.sqrt((y[lead:lead+len(x)]**2).mean()); snr=rng.uniform(2,34)
        y+=coloured(n)*s*10**(-snr/20)
        if rng.random()<.3:
            b=np.concatenate([B[rng.integers(len(B))].astype(np.float32) for _ in range(6)])[:n]; b=np.pad(b,(0,n-len(b))); y+=b/(np.sqrt((b**2).mean())+1)*s*10**(-rng.uniform(6,24)/20)
        y=line(y)
        y+=rng.normal(size=n)*rng.uniform(2,30)
    return np.clip(y,-32767,32767),lead+len(x)
if __name__=="__main__":
    rows=pickle.load(open(f"t/{name}.pkl","rb")); X=[];end=[];who=[]
    for c in range(copies):
        for r in rows:
            if r[1] is None or len(r[1])<1600: continue
            y,e=scene(r[1],True); X.append(emb(mel(y)).astype(np.float16)); end.append(e/16000); who.append(r[0])
            if len(X)%2000==0: print(name,len(X),flush=True)
    pickle.dump((X,end,who),open(f"t/{out}.f.pkl","wb")); print("done",name,len(X),flush=True)
