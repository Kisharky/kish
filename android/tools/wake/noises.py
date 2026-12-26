"""Sounds that nobody made with their mouth: sweeps, clicks, hiss in bursts, motors, bells."""
import numpy as np, pickle
from scipy.signal import butter, sosfilt
r=np.random.default_rng(4); out=[]; n=int(16000*3.2); t=np.arange(n)/16000
def env(k): e=np.zeros(n)
def bursts():
    y=np.zeros(n)
    for _ in range(r.integers(1,8)): a=r.integers(0,n-4000); l=r.integers(300,9000); l=min(l,n-a); y[a:a+l]=np.maximum(y[a:a+l],np.sin(np.linspace(0,np.pi,l))**r.uniform(.2,2)*r.uniform(.3,1))
    return y
for i in range(1500):
    k=i%7
    if k==0: f=r.uniform(200,1500)*2**(r.uniform(.2,1.2)*np.sin(2*np.pi*r.uniform(.2,4)*t)); y=np.sin(2*np.pi*np.cumsum(f)/16000)+.4*np.sin(4*np.pi*np.cumsum(f)/16000)
    elif k==1: lo=r.uniform(300,4000); y=sosfilt(butter(2,[lo,min(7800,lo*r.uniform(1.3,3))],"bp",fs=16000,output="sos"),r.normal(size=n))*bursts()
    elif k==2: f=r.uniform(60,260)*(1+.1*np.sin(2*np.pi*r.uniform(.3,6)*t)); p=2*np.pi*np.cumsum(f)/16000; y=sum(np.sin(h*p)/h**r.uniform(.5,1.5) for h in range(1,14))*bursts()
    elif k==3: y=np.zeros(n); y[r.integers(0,n,r.integers(3,60))]=r.normal(size=1); y=sosfilt(butter(2,[r.uniform(200,900),r.uniform(1500,6000)],"bp",fs=16000,output="sos"),y)
    elif k==4: y=sum(np.sin(2*np.pi*f*t+r.uniform(0,6)) for f in r.uniform(200,3000,r.integers(1,5)))*bursts()
    elif k==5: h=r.uniform(120,400); y=sosfilt(butter(2,[r.uniform(400,1200),r.uniform(1800,3500)],"bp",fs=16000,output="sos"),np.sign(np.sin(2*np.pi*h*t)))*bursts()+sosfilt(butter(2,[2500,6500],"bp",fs=16000,output="sos"),r.normal(size=n))*bursts()*r.uniform(.1,1)
    else: y=r.normal(size=n)*(1+np.sin(2*np.pi*r.uniform(1,20)*t))*bursts()
    y=y/(np.abs(y).max()+1e-6)*30000; out.append(("noise",y.astype(np.int16)))
pickle.dump(out,open("t/neg_n.pkl","wb"))
