"""The new listener against the old one (Vosk) on the same scenes, sample by sample as on the phone. usage: compare.py <model.npz> <n of each>"""
import sys, json, pickle, numpy as np
sys.argv, args = ["feat.py","none","1","none","7"], sys.argv[1:]
import importlib.util
sp=importlib.util.spec_from_file_location("feat","feat.py"); f=importlib.util.module_from_spec(sp); sp.loader.exec_module(f)
from vosk import Model, KaldiRecognizer, SetLogLevel
SetLogLevel(-1); V=Model("assets/wake-model"); m=np.load(args[0]); K=int(args[1]); W=int(m["W"])
CALLS=["hey","hi","hello","ok","okay"]; ALIKE=["keith","cash","chris","kids","kick","keys","fish","kiss","guys","case"]; ALSO=["quiche","kesh"]
G=json.dumps([x for w in ["kish"]+ALSO+ALIKE for x in [f"{c} {w}" for c in CALLS]+[w]]+["[unk]"])
def vosk(y):
    """When Vosk wakes, in seconds, or None."""
    r=KaldiRecognizer(V,16000,G); r.SetWords(True); b=np.r_[y,np.zeros(16000*2)].clip(-32768,32767).astype(np.int16).tobytes()
    def ok(j):
        w=json.loads(j).get("result",[]); return any(w[i]["word"] in ["kish"]+ALSO and w[i]["conf"]>=.45 and w[i-1]["word"] in CALLS for i in range(1,len(w)))
    for i in range(0,len(b),3200):
        if r.AcceptWaveform(b[i:i+3200]) and ok(r.Result()): return i/32000+.1
    return len(b)/32000 if ok(r.FinalResult()) else None
relu=lambda x: np.maximum(x,0)
def net(y):
    e=f.emb(f.mel(np.r_[np.zeros(4000,np.float32),y,np.zeros(16000,np.float32)]))
    if len(e)<W: return np.zeros(0),0
    w=np.lib.stride_tricks.sliding_window_view(e,(W,96))[:,0]; h=relu((w-m["mu"])/m["sd"]@m["a"]+m["ab"]).reshape(len(w),-1); s=(relu(relu(h@m["b"]+m["bb"])@m["c"]+m["cb"])@m["d"]+m["db"])[:,0]
    return np.r_[-99,(s[1:]+s[:-1])/2],W-1
out={}
for name in ("test_pos","test_hard","test_neg"):
    rows=pickle.load(open(f"t/{name}.pkl","rb")); rng=np.random.default_rng(5); rows=[rows[i] for i in rng.permutation(len(rows))[:K]]; got=[]
    for r in rows:
        y,e=f.scene(r[1],True); s,o=net(y); got.append((r[0],float(s.max(initial=-99)),vosk(y),float(((np.argmax(s)+o)*8+76)*.01-.25-e/16000) if len(s) else 0,(r[1].shape[0]/16000)))
    out[name]=got; print(name,len(got),flush=True)
pickle.dump(out,open("compare.pkl","wb"))
