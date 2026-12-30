# Sfondo grigio che scorre da destra a sinistra dietro la corsa: fondale anime piatto (citta' lontana, alberi), poche linee di velocita' affusolate, tacche a terra. Tenue: il protagonista e' il runner
import cv2,numpy as np
P=2600; _c={}
def _strati(K):
    if K in _c: return _c[K]
    w,h=int(P*K),int(1920*K); r=np.random.default_rng(21); R=lambda v:int(round(v*K*8))
    nuovo=lambda:np.zeros((h,3*w),np.float32); tre=range(3)
    c=nuovo(); x=0                      # citta': palazzi piatti, con il lato in ombra come nel cel shading
    while x<P-70:
        L=min(r.uniform(110,210),P-x); A=r.uniform(250,560); t=r.uniform(0,1)
        for j in tre:
            X=x+j*P; cv2.rectangle(c,(R(X),R(1560-A)),(R(X+L),R(1560)),.62,-1,cv2.LINE_AA,3); cv2.rectangle(c,(R(X+L*.68),R(1560-A)),(R(X+L),R(1560)),1.,-1,cv2.LINE_AA,3)
            if t>.55: cv2.rectangle(c,(R(X+L*.3),R(1560-A-46)),(R(X+L*.36),R(1560-A)),.8,-1,cv2.LINE_AA,3)
        x+=L+(r.uniform(0,90) if r.uniform()<.5 else 0)
    a=nuovo()                           # alberi: chiome tonde piatte con la macchia d'ombra
    for i in range(7):
        X0,A,q=i*P/7+r.uniform(0,150),r.uniform(230,330),r.uniform(.85,1.15)
        for j in tre:
            X=X0+j*P; cv2.rectangle(a,(R(X-9),R(1560-A)),(R(X+9),R(1560)),1.,-1,cv2.LINE_AA,3)
            for v,ox,oy in ((1.,0,0),(.66,-10,-12)):
                for dx,dy,ra in ((0,-20,78),(-62,24,56),(62,26,58)): cv2.circle(a,(R(X+dx*q+ox),R(1560-A+dy*q+oy)),R((ra-(0 if v==1 else 9))*q),v,-1,cv2.LINE_AA,3)
    s=nuovo()                           # linee di velocita' affusolate, da manga
    for i in range(9):
        X,Y,L,g=r.uniform(0,P),r.uniform(520,1440),r.uniform(260,560),r.uniform(3,5.5)
        for j in tre: x_=X+j*P; cv2.fillPoly(s,[np.array([(R(x_),R(Y)),(R(x_+L*.25),R(Y-g)),(R(x_+L),R(Y)),(R(x_+L*.25),R(Y+g))],np.int32)],1.,cv2.LINE_AA,3)
    t=nuovo()
    for i in range(10):
        for j in tre: x_=i*260+j*P; cv2.fillPoly(t,[np.array([(R(x_),R(1592)),(R(x_+40),R(1588)),(R(x_+130),R(1592)),(R(x_+40),R(1596))],np.int32)],1.,cv2.LINE_AA,3)
    _c[K]=[z[:,w:2*w] for z in (c,a,s,t)]; return _c[K]
def scorre(f,s,te,a,K,tacche=True,y0=430):
    """s = strada in pixel (a corsa ferma non cambia), te = altezza del suolo, a = quanto si vede"""
    if a<=.01: return
    H,W=f.shape[:2]; L=_strati(K); al=np.zeros((H,W),np.float32); giu=int(round((te-1560)*K))
    for m,vel,forza in zip(L,(.22,.5,1.5,1.),(.085,.12,.30,.38 if tacche else 0)):
        if not forza: continue
        w=m.shape[1]; d=(s*vel*K)%w; i=int(d); q=d-i; z=np.take(m,np.arange(i,i+W+1)%w,1); z=z[:,:-1]*(1-q)+z[:,1:]*q; z=np.roll(z,giu,0)
        if giu>0: z[:giu]=0
        elif giu<0: z[giu:]=0
        al=np.maximum(al,z*forza)
    al*=np.clip((np.arange(H)[:,None]/K-y0)/160,0,1)*a; f[:]=f*(1-al[...,None])+np.array([112,110,110],np.float32)*al[...,None]
