"""How often a model would wake in real recordings kept out of the training. usage: real.py model.npz ..."""
import numpy as np,sys,glob,os
R="real/"; relu=lambda x: np.maximum(x,0)
def held():
    for f in sorted(glob.glob(R+"*.npz")):
        n=os.path.basename(f)[:-4]; z=np.load(f); c=np.r_[0,np.cumsum(z["n"])]; X=z["x"]; L=[X[c[i]:c[i+1]] for i in range(len(c)-1)]
        if n.startswith("musan"): L=L[1::2]
        elif "test" not in n: continue
        yield n,L
if __name__=="__main__":
    for mf in sys.argv[1:]:
        m=np.load(mf); W=int(m["W"]); tot={}; H=0
        for n,L in held():
            h=0; ev={t:0 for t in (-1.5,0,1,2,3)}
            for x in L:
                h+=len(x)*.08/3600
                if len(x)<W+1: continue
                x=x.astype(np.float32)*.55; s=[]
                for a in range(0,len(x)-W+1,1024): w=np.lib.stride_tricks.sliding_window_view(x[a:a+1024+W-1],(W,96))[:,0]; q=relu((w-m["mu"])/m["sd"]@m["a"]+m["ab"]).reshape(len(w),-1); s.append((relu(relu(q@m["b"]+m["bb"])@m["c"]+m["cb"])@m["d"]+m["db"])[:,0])
                s=np.concatenate(s); s=(s[1:]+s[:-1])/2
                for t in ev:
                    k=np.where(s>t)[0]; ev[t]+=0 if len(k)==0 else 1+int((np.diff(k)>25).sum())
            print(os.path.basename(mf),f"{n:18s} {h:5.2f} h",ev,flush=True); H+=h
            for t in ev: tot[t]=tot.get(t,0)+ev[t]
        print(os.path.basename(mf),"ALL",round(H,2),"h, per hour:",{t:round(v/H,2) for t,v in tot.items()},flush=True)
