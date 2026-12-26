"""Speaks everything the wake model learns from and is tried on. usage: gen.py pos|neg|hard|test"""
import sys, re, random, glob, numpy as np, pickle
import glob, sherpa_onnx, numpy as np, os
def load(d, threads=1):
    d=f"v/{d}" if not d.startswith("/") else d
    if "kokoro" in d:
        c=sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(model=f"{d}/model.onnx",voices=f"{d}/voices.bin",tokens=f"{d}/tokens.txt",data_dir=f"{d}/espeak-ng-data",lexicon=f"{d}/lexicon-us-en.txt,{d}/lexicon-zh.txt",dict_dir=f"{d}/dict"),num_threads=threads))
    else:
        m=[f for f in glob.glob(f"{d}/*.onnx")][0]
        c=sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(vits=sherpa_onnx.OfflineTtsVitsModelConfig(model=m,tokens=f"{d}/tokens.txt",data_dir=f"{d}/espeak-ng-data"),num_threads=threads))
    return sherpa_onnx.OfflineTts(c)
def to16(x, rate):
    from scipy.signal import resample_poly
    from math import gcd
    g=gcd(16000,rate); return resample_poly(np.asarray(x,np.float32),16000//g,rate//g).astype(np.float32)
kind=sys.argv[1]; rng=random.Random({"pos":1,"neg":2,"hard":3,"test":4,"own":6}[kind])
LIB="vits-piper-en_US-libritts_r-medium"; ARC="vits-piper-en_US-arctic-medium"; VCTK="vits-piper-en_GB-vctk-medium"; L2="vits-piper-en_US-l2arctic-medium"; SEM="vits-piper-en_GB-semaine-medium"; KOK="kokoro-multi-lang-v1_0"; HI="vits-piper-hi_IN-pratham-medium"
def trim(x):
    e=np.convolve(np.abs(x),np.ones(160)/160,"same"); k=np.where(e>max(.004,e.max()*.03))[0]
    return x[max(0,k[0]-160):k[-1]+160] if len(k) else x
def say(t,text,sid,speed):
    a=t.generate(text,sid=sid,speed=speed)
    return (trim(to16(a.samples,a.sample_rate))*32000/max(1e-3,np.abs(a.samples).max())).astype(np.int16) if len(a.samples) else None
CALLS=["hey"]*10+["hi","hi","okay","okay","hello","hello"]
def wake(): 
    c=rng.choice(CALLS).capitalize(); return f"{c}{rng.choice([' ',' ',' ',', '])}{rng.choice(['Kish','Kish','Kish','Kish','Keesh'])}{rng.choice(['.','.','!','?',','])}"
NAMES="Kishan Kishore Krish Krishna Kisha Kit Kip Keith Chris Kris Trish Josh Ash Nish Dish Mish Kiran Kieran Kirsten Kim Ken Kate Katie Cass Karsh Kush Kaush Harish Girish Satish Suresh Mahesh Ganesh Nitish Irish Rick Mick Nick Beth Liz Tish".split()
ALIKE="kids kiss kick kicks keys case cash catch fish dish wish cushion kitchen quick quiche which this is cheese keep ketchup kitsch miss mix fix six sis guys geese guess gosh push bush kiss me kids come here Siri Google Meta Alexa Jarvis Hermes computer man mate there you what's up how are you listen look wait sis bro guru".split()
def hard():
    r=rng.random(); c=rng.choice(["Hey","Hey","Hey","Hey","Hi","Okay","Hello","Say","They","Hay","A","The","May"])
    if r<.42: return f"{c} {rng.choice(NAMES)}{rng.choice(['.','!',',',' come here.',' how are you?',' what are you doing?',''])}"
    if r<.75: return f"{c} {rng.choice(ALIKE)}{rng.choice(['.','!',',',' please.',' over there.',' now.',''])}"
    if r<.85: return rng.choice(["Kish.","Kish!","Kish is on my phone.","I built Kish myself.","Ask Kish.","The Kish app.","My app is called Kish.","Tell Kish later.","Kish, Kish, Kish."])
    return rng.choice(["Hey.","Hey!","Hey, hey.","Hey you.","Hey is this okay?","Hey can you quickly check this?","Hey, keep it shut.","Hey, kick it, shall we?","Okay kitchen's ready.","Okay, is she here?","He kisses her.","Hey, he's finished.","They kiss.","A cushion.","Hey, it's shiny.","Hey kid, shh.","Okay, his shoes are here.","Hey, key, shop."])
def sentences():
    s=[]
    for f in glob.glob("txt/webtext/*.txt")+glob.glob("txt/gutenberg/*.txt"):
        for l in re.split(r"(?<=[.!?])\s+|\n\s*\n",open(f,errors="ignore").read()):
            l=re.sub(r"\s+"," ",re.sub(r"[^A-Za-z0-9,.!?' -]"," ",l)).strip()
            if 25<=len(l)<=140 and "kish" not in l.lower(): s.append(l)
    rng.shuffle(s); return s
def dump(name,rows): pickle.dump(rows,open(f"t/{name}.pkl","wb")); print(name,len(rows),"clips",round(sum(len(r[1]) for r in rows)/16000/60,1),"min",flush=True)
sp=lambda: rng.choice([.75,.85,.92,1,1,1.08,1.18,1.3])
if kind=="pos":
    rows=[]
    t=load(LIB)
    for i in range(9000): sid=i%800; w=say(t,wake(),sid,sp()); rows.append((f"lib{sid}",w)) if w is not None else 0
    dump("pos_a",rows); rows=[]
    t=load(ARC)
    for i in range(16*120): sid=i%16; rows.append((f"arc{sid}",say(t,wake(),sid,sp())))
    t=load(VCTK)
    for i in range(75*30): sid=i%75; rows.append((f"vctk{sid}",say(t,wake(),sid,sp())))
    dump("pos_b",rows)
if kind=="hard":
    rows=[]; t=load(LIB)
    for i in range(8000): sid=(i*7)%800; rows.append((f"lib{sid}",say(t,hard(),sid,sp())))
    dump("hard_a",rows); rows=[]
    for m,n,k in ((ARC,16,1200),(VCTK,75,1800)):
        t=load(m)
        for i in range(k): sid=i%n; rows.append((f"{'arc' if m==ARC else 'vctk'}{sid}",say(t,hard(),sid,sp())))
    dump("hard_b",rows)
if kind=="neg":
    S=sentences(); print(len(S),"sentences"); rows=[]
    t=load(LIB)
    for i in range(5000): sid=(i*11)%800; rows.append((f"lib{sid}",say(t,S[i],sid,sp())))
    dump("neg_a",rows); rows=[]
    t=load(VCTK)
    for i in range(1500): rows.append((f"vctk{i%75}",say(t,S[6000+i],i%75,sp())))
    dump("neg_b",rows)
if kind=="test":
    S=sentences()[-4000:]
    V=[(LIB,range(800,904),2),(ARC,range(16,18),8),(VCTK,range(75,109),4),(L2,range(24),8),(SEM,range(4),4),(KOK,list(range(0,28))+[31,32,33,34],2),(HI,[0],8)]
    P,H,N=[],[],[]
    for m,sids,k in V:
        t=load(m); tag=re.sub(r".*(?:_US-|_GB-|_IN-)?(libritts_r|arctic|vctk|l2arctic|semaine|pratham|kokoro).*",r"\1",m.split("/")[-1])
        if "l2arctic" in m: tag="l2arctic"
        for sid in sids:
            for j in range(k):
                P.append((f"{tag}{sid}",say(t,rng.choice(["Hey Kish.","Hey Kish!","Hey, Kish."]),sid,rng.choice([.85,1,1.15])),"hey" ))
                H.append((f"{tag}{sid}",say(t,hard(),sid,rng.choice([.85,1,1.15]))))
            N.append((f"{tag}{sid}",say(t,S.pop(),sid,1.0)))
        print(tag,len(P),flush=True)
    dump("test_pos",P); dump("test_hard",H); dump("test_neg",N)
if kind=="own": # a common name begins with it
    R=[]; T=lambda: rng.choice(["Hey","Hey","Hey","Hi","Hello","Okay"])+rng.choice([" ",", "])+rng.choice(["Kishan"]*7+["Kisha","Kishore","Kishen"])+rng.choice([".","!","?",""," come here."," what's up?"," how are you?"," are you there?"])
    for m,s,n in ((LIB,800,700),(ARC,16,240),(VCTK,75,360)):
        t=load(m)
        for i in range(n): R.append((f"n{i}",say(t,T(),(i*3)%s,sp())))
    dump("hard_k",R)
