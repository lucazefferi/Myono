# Sfondo grigio che scorre da destra a sinistra dietro la corsa: colonne lontane, sagome vicine, strisce, tacche a terra
import cv2,numpy as np
P=2600; _c={}
def _strati(K):
    if K in _c: return _c[K]
    w,h=int(P*K),int(1920*K); r=np.random.default_rng(21); out=[]
    def fascia(n,l0,l1,a0,a1,sf,mosso):
        m=np.zeros((h,3*w),np.float32); x=0; passo=P/n
        for i in range(n):
            X=i*passo+r.uniform(0,passo*.35); L=r.uniform(l0,l1); A=r.uniform(a0,a1); v=r.uniform(.6,1)
            for j in range(3): cv2.rectangle(m,(int((X+j*P)*K),int((1560-A)*K)),(int((X+L+j*P)*K),int(1560*K)),float(v),-1)
        m=cv2.GaussianBlur(cv2.blur(m,(max(1,int(mosso*K))|1,1)),(0,0),sf*K); m[int(1561*K):]=0; return m[:,w:2*w]
    out.append(fascia(9,120,230,560,1050,9,60)); out.append(fascia(7,46,90,300,760,5,90))
    s=np.zeros((h,3*w),np.float32)
    for i in range(26):
        X,Y,L,v=r.uniform(0,P),r.uniform(480,1500),r.uniform(220,620),r.uniform(.45,1)
        for j in range(3): cv2.line(s,(int((X+j*P)*K),int(Y*K)),(int((X+L+j*P)*K),int(Y*K)),float(v),max(1,int(r.uniform(3,7)*K)) if j==0 else max(1,int(5*K)),cv2.LINE_AA)
    out.append(cv2.blur(s,(int(50*K)|1,1))[:,w:2*w]); t=np.zeros((h,3*w),np.float32)
    for i in range(20):
        for j in range(3): cv2.line(t,(int((i*130+j*P)*K),int(1590*K)),(int((i*130+62+j*P)*K),int(1590*K)),1.,max(1,int(9*K)),cv2.LINE_AA)
    out.append(cv2.blur(t,(int(26*K)|1,1))[:,w:2*w]); _c[K]=out; return out
def scorre(f,s,te,a,K,tacche=True,y0=430):
    """s = strada in pixel (a corsa ferma non cambia), te = altezza del suolo, a = quanto si vede"""
    if a<=.01: return
    H,W=f.shape[:2]; L=_strati(K); al=np.zeros((H,W),np.float32); giu=int(round((te-1560)*K))
    for m,vel,forza in zip(L,(.38,.85,1.9,1.),(.17,.25,.42,.55 if tacche else 0)):
        if not forza: continue
        w=m.shape[1]; d=(s*vel*K)%w; i=int(d); q=d-i; z=np.take(m,np.arange(i,i+W+1)%w,1); z=z[:,:-1]*(1-q)+z[:,1:]*q; z=np.roll(z,giu,0)
        if giu>0: z[:giu]=0
        elif giu<0: z[giu:]=0
        al=np.maximum(al,z*forza)
    al*=np.clip((np.arange(H)[:,None]/K-y0)/160,0,1)*a; f[:]=f*(1-al[...,None])+np.array([112,110,110],np.float32)*al[...,None]
