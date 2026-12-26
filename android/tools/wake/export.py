"""The model and the other voices, as the app reads them. usage: export.py <model.npz> <folder>"""
import numpy as np, struct, pickle, sys
m=np.load(sys.argv[1]); out=sys.argv[2]; W=int(m["W"]); H=m["a"].shape[1]
with open(f"{out}/wake_kish.bin","wb") as f:
    f.write(struct.pack("<ii",W,H)); [f.write(np.asarray(m[k],"<f4").tobytes()) for k in ("mu","sd","a","ab","b","bb","c","cb","d","db")]
X,E,w=pickle.load(open("t/pos_b.f.pkl","rb")); rng=np.random.default_rng(3); rows=[]
for x,e in zip(X,E):
    i=int(round(((e+rng.uniform(.1,.36)-.0125)*100-76)/8))
    if i-W+1>=0 and i<len(x): rows.append(x[i-W+1:i+1].astype(np.float32).ravel())
B=np.array(rows); mu,sd=B.mean(0),B.std(0)+1e-3; q=np.clip(np.round(B[rng.choice(len(B),360,replace=False)]/.55),-127,127).astype(np.int8)
with open(f"{out}/wake_others.bin","wb") as f: f.write(struct.pack("<ii",len(q),q.shape[1])); f.write(mu.astype("<f4").tobytes()); f.write(sd.astype("<f4").tobytes()); f.write(q.tobytes())
# A few scenes with what the model says about them, for the app's own test.
relu=lambda x: np.maximum(x,0)
def score(r): h=relu((r-m["mu"])/m["sd"]@m["a"]+m["ab"]).ravel(); return float((relu(relu(h@m["b"]+m["bb"])@m["c"]+m["cb"])@m["d"]+m["db"])[0])
S=[]
for n,k in (("test_pos",12),("test_hard",8)):
    X,E,w=pickle.load(open(f"t/{n}.f.pkl","rb"))
    for x,e in list(zip(X,E))[:k]:
        i=int(round(((e+.24-.0125)*100-76)/8))
        if i-W+1>=0 and i<len(x): r=x[i-W+1:i+1].astype(np.float32); S.append((score(r),r))
with open(sys.argv[3],"wb") as f:
    f.write(struct.pack("<ii",len(S),W)); [f.write(struct.pack("<f",s)+r.astype("<f4").tobytes()) for s,r in S]
print(len(S),"scenes",[round(s,1) for s,_ in S])
