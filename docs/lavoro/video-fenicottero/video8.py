import cv2,sys,os,numpy as np
from PIL import Image,ImageDraw,ImageFont
from piano7 import *
import home; F=30; HK=home.K
src=lambda i:cv2.imread(f'src/{max(0,min(1318,int(i))):04d}.jpg'); E3=lambda u:1-(1-min(1,max(0,u)))**3; es=lambda u:(lambda v:v*v*(3-2*v))(min(1,max(0,u)))
BOX=(196,292); M={}; PUL={}
def masc(a):
    b,g,r=[a[BOX[0]:BOX[1],:,i].astype(int) for i in range(3)]; m=((np.minimum(np.minimum(b,g),r)>150)|((b>165)&(g>150)&(r<130))).astype(np.uint8); m[:14,560:]=0; return cv2.dilate(m,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(27,27)))
def pulisci(i,lo,hi,num=False):
    k=(i,num)
    if k in PUL: return PUL[k].copy()
    a=src(i); m=np.zeros((BOX[1]-BOX[0],720),np.uint8)
    for j in range(max(lo,i-7),min(hi,i+8)):
        if j not in M: M[j]=masc(src(j))
        m|=M[j]
    if m.any():
        y0=BOX[0]-30; z=a[y0:BOX[1]+30].copy(); q=np.zeros(z.shape[:2],np.uint8); q[30:30+m.shape[0]]=m; s=cv2.resize(cv2.inpaint(cv2.resize(z,None,fx=.5,fy=.5,interpolation=cv2.INTER_AREA),(cv2.resize(q,None,fx=.5,fy=.5)>0).astype(np.uint8),7,cv2.INPAINT_TELEA),(720,z.shape[0]),interpolation=cv2.INTER_CUBIC); s=cv2.GaussianBlur(s,(0,0),5); w=cv2.GaussianBlur(q.astype(np.float32),(0,0),2.5)[...,None]; a[y0:BOX[1]+30]=(z*(1-w)+s*w).astype(np.uint8)
    if num:
        z=a[850:1050,170:550]; m=np.zeros(z.shape[:2],np.uint8)
        for j in range(i,min(i+7,hi)): g=src(j)[850:1050,170:550].astype(int); m|=((g[...,2]>150)&(g[...,1]>110)&(g[...,0]<140)).astype(np.uint8)   # si guarda avanti: mentre nasce il vecchio numero e' ancora scuro
        if m.any(): m=cv2.dilate(m,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(35,35))); s=cv2.GaussianBlur(cv2.inpaint(z,m,9,cv2.INPAINT_TELEA),(0,0),6); w=cv2.GaussianBlur(m.astype(np.float32),(0,0),3)[...,None]; a[850:1050,170:550]=(z*(1-w)+s*w).astype(np.uint8)
    if len(PUL)>40: PUL.pop(next(iter(PUL)))
    PUL[k]=a.copy(); return a
DIS=cv2.DISOpticalFlow_create(cv2.DISOPTICAL_FLOW_PRESET_FAST); G=np.dstack(np.meshgrid(np.arange(720),np.arange(1280))).astype(np.float32)
def tra(A,B,u):   # fotogramma intermedio, cosi' il rallentato non scatta
    if u<.04: return A
    if u>.96: return B
    a,b=[cv2.resize(cv2.cvtColor(q,cv2.COLOR_BGR2GRAY),(360,640),interpolation=cv2.INTER_AREA) for q in (A,B)]; f=cv2.resize(DIS.calc(a,b,None),(720,1280))*2; r=cv2.resize(DIS.calc(b,a,None),(720,1280))*2
    x=cv2.remap(A,G-f*u,None,cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE); y=cv2.remap(B,G-r*(1-u),None,cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE); e=cv2.GaussianBlur(np.abs(x.astype(np.float32)-y).max(2),(0,0),3); w=np.clip((e-14)/16,0,1)[...,None]; return (cv2.addWeighted(x,1-u,y,u,0)*(1-w)+(A if u<.5 else B)*w).astype(np.uint8)   # dove il movimento non torna (una scritta che nasce) vale il fotogramma piu' vicino
def testo(a,s,al,k,cy=235,c=74.7):
    fn=lambda c:ImageFont.truetype('jost900.ttf',c); parti=[(p,i%2) for i,p in enumerate(s.split('*')) if p]; L=sum(fn(c).getlength(p) for p,_ in parti)
    if L>600: c*=600/L; L=600
    c*=k; L*=k; f=fn(c); T=Image.new('RGBA',(720,160),(0,0,0,0)); d=ImageDraw.Draw(T)
    for giro in (0,1):
        x=360-L/2
        for p,e in parti: d.text((x,80+c*.35),p,font=f,anchor='ls',fill=(10,5,24,255) if giro==0 else ((49,227,250,255) if e else (255,255,255,255)),stroke_width=round(c*.12) if giro==0 else 0,stroke_fill=(10,5,24,255)); x+=f.getlength(p)
    T=np.array(T).astype(float); w=T[...,3:]/255*al; y=cy-80; z=a[y:y+160].astype(float); a[y:y+160]=(z*(1-w)+T[...,2::-1]*w).astype(np.uint8); return a
SCR=[(H3,'ECCO I',FA),(H3+.70,'*TRE ERRORI*',FA),(H3+1.58,'CHE NON FANNO',FA),(H3+2.38,'*CRESCERE*',FA),(H3+2.80,'LE TUE *GAMBE*',FA),(L1,'IL *TERZO*',R1-.05),(L1+.80,'LO *SBAGLIANO*',R1-.05),(L1+1.68,'*TUTTI*',R1-.05),
(S3+.029,'SE PIEGHI',S4),(P3+.70,'IL *GINOCCHIO*',S4),(P3+1.50,'IL *MUSCOLO GEMELLO*',S4),(P3+2.54,'DEL *POLPACCIO*',S4),(P3+3.26,'*SI ACCORCIA*',S4),(S4+.029,'IN PIEDI',FB),(P4+5.10,'CRESCE',FB),(P4+5.58,'IL *12 PER CENTO*',FB),(P4+6.54,'*IN PIÙ*',FB)]
def scritte(a,t):
    i=max((j for j,q in enumerate(SCR) if q[0]<=t+.03),default=-1)
    if i<0: return a
    q,s,fine=SCR[i]; pronta=s in ('SE PIEGHI','IN PIEDI'); al=(1 if pronta else E3((t-q)/.22))*min(1,max(0,(fine-.02-t)/.12))
    return testo(a,s,al,1 if pronta else .95+.05*E3((t-q)/.22)) if al>0 else a   # queste due entrano con la scena
def numero(a,t):
    u=t-TN
    if u<0: return a
    k=1.25-.25*E3(u/.16); fn=ImageFont.truetype('jost900.ttf',180*k); T=Image.new('RGBA',(720,340),(0,0,0,0)); ImageDraw.Draw(T).text((360,170),'+12%',font=fn,anchor='mm',fill=(255,198,75,255),stroke_width=round(10*k),stroke_fill=(10,5,24,255)); T=np.array(T.rotate(1.7,resample=Image.BICUBIC)).astype(float); w=T[...,3:]/255*min(1,u/.07); z=a[790:1130].astype(float); a[790:1130]=(z*(1-w)+T[...,2::-1]*w).astype(np.uint8); return a
# --- la Home, piu' lenta, con le gambe che si accendono
HO=None
def prepara():
    global HO,GM,LG
    C=cv2.imread('home-ric.png'); v=(C.max(2)==0).astype(np.uint8); v=cv2.dilate(v,np.ones((5,5))); alto=int(205*HK); C[:alto]=np.where(v[:alto,:,None]>0,np.array([24,9,17],np.uint8),C[:alto]); v[:int(190*HK)]=0; basso=int(1400*HK); C[basso:]=np.where(C[basso:].max(2,keepdims=True)==0,np.array([34,18,10],np.uint8),C[basso:]); v[basso:]=0
    p=cv2.resize(C,None,fx=.25,fy=.25,interpolation=cv2.INTER_AREA); q=cv2.resize(v,(p.shape[1],p.shape[0]),interpolation=cv2.INTER_NEAREST); p=cv2.resize(cv2.GaussianBlur(cv2.inpaint(p,q,5,cv2.INPAINT_TELEA),(0,0),2),(C.shape[1],C.shape[0]),interpolation=cv2.INTER_CUBIC); w=cv2.GaussianBlur(v.astype(np.float32),(0,0),3)[...,None].clip(0,1); w=np.maximum(w,v[...,None]); HO=(C*(1-w)+p*w).astype(np.float32); GM=cv2.imread('gambe-m.png',0).astype(np.float32)/255
    L=src(845)[125:180,520:650].astype(np.float32); LG=np.clip(L-np.median(L.reshape(-1,3),0)-4,0,255)
TL=H3+2.36; T0=4.40
def casa(t):
    if HO is None: prepara()
    x=(t-T0)/(FA-T0); e=es((x-.08)/.92)*.92+.08*x; k=1.385+(2.28-1.385)*e; px=min(780-540/k,390+182*e); py=720+38*e; s=k*2/3; C=HO.copy(); y0,y1=590,872
    if t>TL-.05:
        u=(t-TL)/.72; yy=(np.arange(HO.shape[0])/HK)[:,None]; fr=y1-(y1-y0+30)*u; acc=np.clip((yy-fr)/34,0,1); onda=np.exp(-((yy-fr-12)/20)**2)*(u<1.15); puls=.86+.14*np.sin((t-TL)*8.5) if u>1 else 1
        m=GM*acc; al=(m*.94*puls)[...,None]; lum=(C.mean(2,keepdims=True)/115).clip(.75,1.25); ros=np.array([150,46,255],np.float32)*lum; C=C*(1-al)+ros.clip(0,255)*al; bag=(cv2.GaussianBlur(cv2.resize(m,None,fx=.25,fy=.25),(0,0),7*HK/4*1.6)); bag=cv2.resize(bag,(m.shape[1],m.shape[0]))[...,None]; C=C+bag*np.array([150,30,235],np.float32)*(.62*puls)+(GM*onda)[...,None]*np.array([190,190,255],np.float32)*.75
    a=cv2.warpAffine(C.clip(0,255),np.float32([[s/HK,0,360-px*s],[0,s/HK,640-py*s]]),(720,1280),flags=cv2.INTER_AREA if s<HK*.8 else cv2.INTER_LINEAR,borderValue=(22,7,11)); al=(np.clip((520-np.arange(1280)*1.5)/370,0,1)*.92)[:,None,None]; a=a*(1-al)+np.array([16,3,8])*al; a[125:180,520:650]=np.maximum(a[125:180,520:650],LG); return a.clip(0,255).astype(np.uint8)
STC=[101,113,287,458,534,613,643,719,797,850,905,1073,1175,1241,1319]   # primo fotogramma di ogni scena dell'originale
EX0,EX1=39.671,47.92; SQ=[(37.94,'TRE:'),(38.39,'IL *QUADRICIPITE*')]; ST=[(48.05,'IL *TRUCCO?*'),(48.82,'MUSCOLO *ALLUNGATO*'),(50.02,'MUSCOLO CHE *CRESCE*')]; TRF=47.92+(1175/30-35.746); SE_=[(39.76,'ALLA *LEG EXTENSION*'),(40.98,'INCLINA LO *SCHIENALE*'),(42.98,'IL RETTO FEMORALE'),(44.18,'*SI ALLUNGA*'),(44.92,'E CRESCE *DI PIÙ*')]
def ext(n,t):   # le tre scene rifatte in 3D: quadricipite, leg extension, trucco
    SE,fine=(SQ,EX0) if t<EX0 else (SE_,EX1) if t<EX1 else (ST,TRF)
    a=cv2.imread(f'../tre/ext/{n:04d}.jpg'); i=max((j for j,q in enumerate(SE) if q[0]<=t+.03),default=-1)
    if i<0: return a
    e=E3((t-SE[i][0])/.22); al=e*min(1,max(0,(fine-.06-t)/.14)); return testo(a,SE[i][1],al,.95+.05*e) if al>0 else a
def orig_t(t):   # tempo dell'originale per i pezzi 'o', con la velocita' ammorbidita attorno a ogni cambio
    for i,a in enumerate(P):
        if a[4]=='o' and a[0]-1e-9<=t<a[1]: break
    f=lambda x,q:q[2]+(x-q[0])/(q[1]-q[0])*(q[3]-q[2]); h=.32
    for q,w in ((P[i],P[i+1] if i+1<len(P) else None),(P[i-1],P[i])):
        if w and q[4]==w[4]=='o' and abs(q[3]-w[2])<1e-6 and not any(q[3]-.05<c/F<q[3]+.05 for c in STC):
            g=q[1]; hh=min(h,(g-q[0])/2,(w[1]-g)/2)
            if abs(t-g)<hh: v0=(q[3]-q[2])/(q[1]-q[0]); v1=(w[3]-w[2])/(w[1]-w[0]); x=t-(g-hh); return q[3]-v0*hh+v0*x+(v1-v0)*x*x/(4*hh)
    return f(t,P[i])
def quadro(n):
    t=n/F
    if FB<=t<TRF: return ext(n,t)
    if t<3.735: return src(n)
    for a in P:
        if a[0]-1e-9<=t<a[1]: break
    n0,n1,o0,o1,g=a; o=o0+(t-n0)/(n1-n0)*(o1-o0)
    if g=='home':
        if t>=T0: b=casa(t)
        else:
            b=pulisci(n,113,176)
            if t>4.30: b=cv2.addWeighted(b,1-(t-4.30)/.10,casa(T0),(t-4.30)/.10,0)
        return scritte(b,t)
    if g=='o':
        f=orig_t(t)*F; k=[0]+STC; c=max(q for q in k if q<=max(f+1e-6,o0*F+1.01)); d=min(q for q in k if q>c); f=max(c,min(f,d-1))
        if abs(orig_t(min(t+.01,FINE-.001))-orig_t(t)-.01)<.0004: return src(min(int(f+.5001),d-1))   # a velocita' vera si usano i fotogrammi veri
        i=int(f); return tra(src(i),src(min(i+1,d-1)),f-i)
    if g=='faccia':   # l'ingresso resta veloce, poi rallenta
        u=t-n0; q=.365; o=26.535+(u/.38*q if u<.38 else q+(u-.38)/(n1-n0-.38)*(1.755-q)); lo,hi,num=797,850,False
    else: lo,hi=((643,719) if g=='p3' else (719,797)); num=g=='p4'
    f=o*F; i=max(lo,min(int(f),hi-1)); j=min(i+1,hi-1); b=tra(pulisci(i,lo,hi,num and i>=746),pulisci(j,lo,hi,num and j>=746),f-int(f)).copy(); b=scritte(b,t); return numero(b,t) if g=='p4' else b
if __name__=='__main__':
    os.makedirs('out8',exist_ok=True)
    if sys.argv[1]=='foto': cv2.imwrite('c.png',np.vstack([np.hstack([cv2.resize(quadro(round(float(t)*F)),(255,453),interpolation=cv2.INTER_AREA) for t in r.split(',')]) for r in sys.argv[2:]]))
    else:
        for n in range(int(sys.argv[2]),int(sys.argv[3]),2): cv2.imwrite(f'out8/{n//2:04d}.jpg',quadro(n),[1,93])
