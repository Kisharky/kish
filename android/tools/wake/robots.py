import subprocess,random,wave,numpy as np,pickle,re
src=open("gen.py").read(); rng=random.Random(9); ns={"rng":rng,"random":random,"re":re}
exec(src[src.index("CALLS="):src.index("def sentences")],ns)
V=[f"{l}{v}" for l in ("en-gb","en-us","en-gb-scotland","hi","kn","en-gb-x-rp") for v in ("","+m1","+m3","+m7","+f1","+f2","+f4")]
def say(t):
    subprocess.run(["espeak-ng","-v",rng.choice(V),"-s",str(rng.choice([125,140,150,160,175])),"-p",str(rng.choice([35,50,60])),"-w","/tmp/es.wav",t],check=True,stderr=subprocess.DEVNULL)
    subprocess.run("ffmpeg -v error -y -i /tmp/es.wav -ar 16000 -ac 1 -f s16le /tmp/es.raw",shell=True,check=True); x=np.fromfile("/tmp/es.raw",np.int16)
    k=np.where(np.abs(x)>300)[0]; return x[k[0]:k[-1]+1]
pickle.dump([("es",say(ns["wake"]())) for _ in range(260)],open("t/pos_e.pkl","wb")); pickle.dump([("es",say(ns["hard"]() if rng.random()<.8 else "hey kids dinner is ready, okay cash or card")) for _ in range(300)],open("t/hard_e.pkl","wb"))
