# i fotogrammi che non sono in 3D (uomo, Home, finale) portati a 1080x1920, senza le scritte che poi si ridisegnano nitide
import sys,os,cv2,numpy as np
import video8 as v
from piano10 import E
v.scritte=lambda a,t:a; v.TRF=-1; W,H=1080,1920; OUT='../tre/web/base/'
def grande(a):
    b=cv2.resize(a,(W,H),interpolation=cv2.INTER_LANCZOS4); return np.clip(b.astype(np.float32)*1.45-cv2.GaussianBlur(b,(0,0),1.5).astype(np.float32)*.45,0,255).astype(np.uint8)
def casa(t):   # la Home disegnata direttamente a 1080
    if v.HO is None: v.prepara()
    K=v.HK; x=(t-v.T0)/(v.FA-v.T0); e=v.es((x-.08)/.92)*.92+.08*x; k=1.385+(2.28-1.385)*e; px=min(780-540/k,390+182*e); py=720+38*e; C=v.HO.copy(); y0,y1=590,872
    if t>v.TL-.05:
        u=(t-v.TL)/.72; yy=(np.arange(C.shape[0])/K)[:,None]; fr=y1-(y1-y0+30)*u; acc=np.clip((yy-fr)/34,0,1); onda=np.exp(-((yy-fr-12)/20)**2)*(u<1.15); puls=.86+.14*np.sin((t-v.TL)*8.5) if u>1 else 1
        m=v.GM*acc; al=(m*.94*puls)[...,None]; lum=(C.mean(2,keepdims=True)/115).clip(.75,1.25); C=C*(1-al)+(np.array([150,46,255],np.float32)*lum).clip(0,255)*al; bag=cv2.GaussianBlur(cv2.resize(m,None,fx=.25,fy=.25),(0,0),7*K/4*1.6); bag=cv2.resize(bag,(m.shape[1],m.shape[0]))[...,None]; C=C+bag*np.array([150,30,235],np.float32)*(.62*puls)+(v.GM*onda)[...,None]*np.array([190,190,255],np.float32)*.75
    a=cv2.warpAffine(C.clip(0,255),np.float32([[k/K,0,540-px*k],[0,k/K,960-py*k]]),(W,H),flags=cv2.INTER_CUBIC,borderValue=(22,7,11)).clip(0,255); a=np.clip(a*1.4-cv2.GaussianBlur(a,(0,0),1.6)*.4,0,255); al=(np.clip((520-np.arange(H))/370,0,1)*.92)[:,None,None]; return (a*(1-al)+np.array([16,3,8])*al).clip(0,255).astype(np.uint8)
def quadro(n):
    t=n/30
    if v.T0-.10<=t<v.FA:
        if t>=v.T0: return casa(t)
        b=v.pulisci(n,113,176)
        g=grande(b); return cv2.addWeighted(g,1-(t-4.30)/.10,casa(v.T0),(t-4.30)/.10,0) if t>4.30 else g
    return grande(v.quadro(n))
if __name__=='__main__':
    os.makedirs(OUT,exist_ok=True); a,b=int(sys.argv[1]),int(sys.argv[2])
    for n in range(a,b):
        t=n/30
        if (t>=E['fem'] and t<E['seg']) or (t>=E['polp'] and t<E['fine']): continue
        cv2.imwrite(OUT+f'{n:04d}.jpg',quadro(n),[1,96])
