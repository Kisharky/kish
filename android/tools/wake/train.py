import pickle, numpy as np, jax, jax.numpy as jnp, optax, sys, time, os
W=int(os.environ.get("W","12")); H=int(os.environ.get("H","48")); rng=np.random.default_rng(0)
def load(n): X,e,w=pickle.load(open(f"t/{n}.f.pkl","rb")); return [np.asarray(x,np.float32) for x in X],np.asarray(e),w
tend=lambda i: (8*i+76)*.01+.0125
def windows(x): return np.lib.stride_tricks.sliding_window_view(x,(W,96))[:,0] if len(x)>=W else np.zeros((0,W,96),np.float32)
def split(X,E,positive,keep=None):
    P,N=[],[]
    for x,e in zip(X,E):
        w=windows(x); t=tend(np.arange(len(w))+W-1)
        if positive:
            P.append(w[(t>e+.08)&(t<e+.42)]); n=w[(t<e-.14)|(t>e+1.0)]
        else: n=w
        if keep and len(n)>keep: n=n[rng.choice(len(n),keep,replace=False)]
        N.append(n)
    return (np.concatenate(P).astype(np.float16) if P else None),np.concatenate(N).astype(np.float16)
names=sys.argv[1:] ; P,N,Hd=[],[],[]
for n in ("pos_a","pos_b","pos_e"):
    p,q=split(*load(n)[:2],True,3); P.append(p); N.append(q)
for n in [n for n in ("hard_a","hard_b","hard_e","hard_k","hard_k") if os.path.exists(f"t/{n}.f.pkl")]: Hd.append(split(*load(n)[:2],False,14)[1])
for n in ("neg_a","neg_b","neg_n"): N.append(split(*load(n)[:2],False,14)[1])
for f in sorted(os.listdir("t")):
    if f.startswith("real_"): N.append(np.load("t/"+f))
P,N,Hd=map(np.concatenate,(P,N,Hd)); print("positive",len(P),"hard",len(Hd),"other",len(N),flush=True)
mu=P[:20000].astype(np.float32).mean((0,1)); sd=N[:40000].astype(np.float32).std((0,1))+1e-3
def init(key):
    k=jax.random.split(key,4); g=lambda k,a,b: jax.random.normal(k,(a,b))*np.sqrt(2/a)
    return dict(a=g(k[0],96,H),ab=jnp.zeros(H),b=g(k[1],H*W,64),bb=jnp.zeros(64),c=g(k[2],64,32),cb=jnp.zeros(32),d=g(k[3],32,1),db=jnp.zeros(1))
def net(p,x,key=None):
    h=jax.nn.relu((x-mu)/sd@p["a"]+p["ab"]); h=h.reshape(h.shape[0],-1)
    if key is not None: h=h*jax.random.bernoulli(key,.8,h.shape)/.8
    h=jax.nn.relu(h@p["b"]+p["bb"]); h=jax.nn.relu(h@p["c"]+p["cb"]); return (h@p["d"]+p["db"])[:,0]
STEPS=int(os.environ.get("STEPS","9000")); opt=optax.chain(optax.clip_by_global_norm(1.),optax.adamw(optax.cosine_onecycle_schedule(STEPS,2e-3),weight_decay=1e-3))
@jax.jit
def step(p,s,x,y,w,key):
    f=lambda p: (optax.sigmoid_binary_cross_entropy(net(p,x,key),y*.97+.01)*w).mean()
    l,g=jax.value_and_grad(f)(p); u,s=opt.update(g,s,p); return optax.apply_updates(p,u),s,l
fwd=jax.jit(net); p=init(jax.random.PRNGKey(1)); s=opt.init(p); key=jax.random.PRNGKey(2); t0=time.time()
def mine(pool,k):
    c=pool[rng.integers(len(pool),size=k*6)].astype(np.float32); r=np.asarray(fwd(p,c)); return c[np.argsort(-r)[:k]]
for i in range(STEPS):
    a=P[rng.integers(len(P),size=256)].astype(np.float32)
    if i>1500: h=mine(Hd,192); n=mine(N,192); h=np.concatenate([h,Hd[rng.integers(len(Hd),size=64)].astype(np.float32)]); n=np.concatenate([n,N[rng.integers(len(N),size=192)].astype(np.float32)])
    else: h=Hd[rng.integers(len(Hd),size=256)].astype(np.float32); n=N[rng.integers(len(N),size=384)].astype(np.float32)
    x=np.concatenate([a,h,n]); y=np.r_[np.ones(len(a)),np.zeros(len(h)+len(n))]; w=np.r_[np.ones(len(a)),np.full(len(h),1.5),np.full(len(n),2.5)]
    key,k=jax.random.split(key); p,s,l=step(p,s,x,y,w,k)
    if i%1500==0: print(i,round(float(l),4),round(time.time()-t0),"s",flush=True)
p={k:np.asarray(v,np.float32) for k,v in p.items()}; np.savez("model.npz",mu=mu,sd=sd,W=W,**p)
def scores(x): w=windows(x); return np.asarray(fwd(p,w)) if len(w) else np.zeros(0)
sm=lambda r: (r[1:]+r[:-1])/2 if len(r)>1 else r # two looks in a row
tp,te,tw=load("test_pos"); hp,_,hw=load("test_hard"); npx,_,_=load("test_neg")
best=lambda xs: np.array([sm(scores(x)).max(initial=-99) for x in xs]); a,b=best(tp),best(hp); c=np.concatenate([sm(scores(x)) for x in npx]); mins=sum(len(x)*.08 for x in npx)/60
for thr in (-2,-1,0,1,2,3,4):
    late=np.mean([tend(np.argmax(sm(scores(x))>thr)+W)-e for x,e,m in zip(tp[:300],te,a) if m>thr])
    print(f"thr {thr}: heard {np.mean(a>thr):.3f}  hard ones that wake {np.mean(b>thr):.3f}  ordinary talk {np.sum((c[1:]>thr)&(c[:-1]<=thr))} in {mins:.0f} min  delay {late:.2f} s")
import collections
g=collections.defaultdict(list)
for w,m in zip(tw,a): g["".join(ch for ch in w if not ch.isdigit())].append(m>1)
print({k:round(float(np.mean(v)),3) for k,v in g.items()})
