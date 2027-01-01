# lo sfondo del reel Hyrox (Davide): niente case, un palazzetto stilizzato. Due file di pubblico che tifa e davanti le transenne a grata che segnano il percorso. Solo sagome. Nero ai bordi e un faro grigio dietro l'atleta: vestito di nero su nero non si vedrebbe (Davide).
import cv2,numpy as np,math,film as F,film2 as C
K=F.K; ORA=[0.]; SH=4; M16=1<<SH; xx,yy=F.xx,F.yy
P=lambda x,y:(int(round(x*K*M16)),int(round(y*K*M16)))
def disco(m,x,y,r,v=1.): cv2.circle(m,P(x,y),int(r*K*M16),v,-1,cv2.LINE_AA,SH)
def asta(m,x0,y0,x1,y1,sp,v=1.): cv2.line(m,P(x0,y0),P(x1,y1),v,max(1,int(round(sp*K))),cv2.LINE_AA,SH)
def poli(m,q,v=1.): cv2.fillPoly(m,[np.array([P(*p) for p in q],np.int32)],v,cv2.LINE_AA,SH)
def persona(m,lu,x,y,u,tipo,fa,t):      # y = altezza degli occhi; tipo: 0 guarda, 1 braccia al cielo, 2 pugno, 3 applaude in alto, 4 filma
    salto=abs(math.sin(t*(5.2 if tipo in (1,2) else 3.4)+fa))*(16 if tipo in (1,2) else 7)*u; y-=salto; on=math.sin(t*6.5+fa); r=25*u; s=44*u
    disco(m,x,y,r); poli(m,[(x-10*u,y+14*u),(x+10*u,y+14*u),(x+14*u,y+40*u),(x-14*u,y+40*u)]); poli(m,[(x-s*.72,y+36*u),(x+s*.72,y+36*u),(x+s,y+58*u),(x+s*.9,y+420*u),(x-s*.9,y+420*u),(x-s,y+58*u)]); g=15*u
    def braccio(l,gx,gy,mx,my): asta(m,x+l*s*.82,y+52*u,x+gx*u,y+gy*u,g); asta(m,x+gx*u,y+gy*u,x+mx*u,y+my*u,g*.86); disco(m,x+mx*u,y+my*u,10*u)
    if tipo==1: braccio(-1,-62,2,-52+on*10,-62); braccio(1,62,2,52+on*10,-62)
    elif tipo==2: braccio(1,60,8,46,-46-on*16)
    elif tipo==3: a=9+13*abs(on); braccio(-1,-56,-2,-a,-50); braccio(1,56,-2,a,-50)
    elif tipo==4:
        braccio(-1,-50,16,-17,-36); braccio(1,50,16,17,-36); q=[(x-25*u,y-62*u),(x+25*u,y-62*u),(x+25*u,y-33*u),(x-25*u,y-33*u)]; poli(m,q); poli(lu,[(a*.86+x*.14,b*.86+(y-47.5*u)*.14) for a,b in q])
def fila(f,sp,y,u,passo,seme,scuro):
    m=np.zeros(f.shape[:2],np.float32); lu=np.zeros_like(m); pa=passo*u
    for i in range(math.floor((sp-130)/pa),math.ceil((sp+1210)/pa)+1):
        r=np.random.default_rng(seme*1000+i%997); persona(m,lu,i*pa+r.uniform(-14,14)*u-sp,y+r.uniform(-20,20)*u,u*r.uniform(.94,1.06),int(r.choice(5,p=(.26,.24,.18,.18,.14))),r.uniform(0,6.28),ORA[0])
    m=cv2.GaussianBlur(m,(0,0),1.3*K)[...,None]; f*=1-m*scuro; f+=lu[...,None]*np.array((215,205,210),np.float32)*.42
def grata(f,sp,te,u):      # transenne: pannelli da 330, tubo attorno, sbarre fitte, piedini
    m=np.zeros(f.shape[:2],np.float32); L=330*u; h=206*u; y0=te-h; y1=te-26*u
    for i in range(math.floor(sp/L)-1,math.ceil((sp+1080)/L)+1):
        x0=i*L-sp+7*u; x1=x0+L-14*u
        if x1<-20 or x0>1100: continue
        for k in range(1,11): X=x0+(x1-x0)*k/11; asta(m,X,y0,X,y1,4.2*u,.62)
        asta(m,x0,y0,x1,y0,11*u); asta(m,x0,y1,x1,y1,8*u); asta(m,x0,y0,x0,te,10*u); asta(m,x1,y0,x1,te,10*u)
        for X in (x0+34*u,x1-34*u): asta(m,X,y1,X,te-2,8*u); asta(m,X-24*u,te-3,X+24*u,te-3,7*u)
    F.met(f,np.array((232,226,228),np.float32),m*.55)
NERO=np.array([17,14,15],np.float32); FARO=np.array([186,178,180],np.float32)
def fondo(t,x,te,sc,c):
    d=np.sqrt((xx-x)**2+((yy-te+330*sc)/1.12)**2)/(560*sc+130); lu=np.exp(-(d**2)*1.25)[...,None]; f=NERO+FARO*lu
    u=sc/1.25; s=t*C.VEL*.22      # quanto scorreva il fondo di prima; piu' una cosa e' vicina, piu' corre
    fila(f,s*1.15,te-392*u,.80*u,118,3,.20); fila(f,s*1.55,te-282*u,u,128,7,.36); grata(f,s*2.1,te,u)
    q=yy>te; f[q]=NERO*.7+FARO*.22*np.exp(-((xx[q]-x)/620)**2)[:,None]*np.exp(-(yy[q]-te)/260)[:,None]
    F.met(f,np.array((215,205,210),np.float32),np.clip(1-np.abs(yy-te-9)/3,0,1)*.9); return f
C.fondo=fondo
