# Reel corsa «ginocchia»: film.py da a passo scala uscita   (disegno in 1080x1920, scala .5 = anteprima)
import sys,json,math,subprocess,cv2,numpy as np
cv2.setNumThreads(1)
from PIL import Image,ImageDraw,ImageFont
J=json.load(open('tempi.json')); T,W,F=J['T'],J['W'],J['FINE']; g=lambda k:T[k][0]; w=lambda k,i:W[k][i]
DA,A,PS,K,OUT=int(sys.argv[1]),int(sys.argv[2]),int(sys.argv[3]),float(sys.argv[4]),sys.argv[5]; WW,HH=int(1080*K),int(1920*K)
R='/tmp/claude-0/s/063697067104/scratchpad/ramo/docs/lavoro/video-corsa/reference/'
V=(70,255,60); RO=(70,60,255); BI=(255,255,255); GI=(40,235,215); INK=(38,34,34); RT=(40,35,215); VT=(30,150,25); V=(60,190,40)   # BGR
cl=lambda x,a=0,b=1:max(a,min(b,x)); ez=lambda x:1-(1-cl(x))**3; mo=lambda x:cl(x)**2*(3-2*cl(x)); el=lambda x:0 if x<=0 else 1+math.exp(-7*x)*-math.cos(11*x) if x<1.2 else 1
I={n:cv2.imread(R+f) for n,f in (('due','runner-2-scarpe-accese.webp'),('vie','runner-3-due-strade.webp'),('oro','runner-4-orologio.webp'))}
SP={n:cv2.imread('a/'+n+'.png',-1) for n in ['ginocchio','scarpa','gara']+[q+str(i) for q in ('lungo','corto') for i in range(1,7)]}; FO=cv2.imread('fondo.png'); LG=cv2.imread('logo-c.png',-1); LG=LG if LG.shape[2]==4 else np.dstack([LG,np.full(LG.shape[:2],255,np.uint8)])
yy,xx=np.mgrid[0:HH,0:WW].astype(np.float32)/K
def met(f,rgb,al): f[:]=np.clip(f*(1-al[...,None])+rgb*al[...,None],0,255)
def spr(f,s,ax,ay,x,y,sc,rot=0,al=1,sy=1,tin=None):    # il punto (ax,ay) del ritaglio va in (x,y)
    s=SP[s] if isinstance(s,str) else s; c,n=math.cos(math.radians(rot)),math.sin(math.radians(rot)); M=np.array([[c*sc,-n*sc*sy,0],[n*sc,c*sc*sy,0]],np.float32)*K; M[0,2]=x*K-M[0,0]*ax-M[0,1]*ay; M[1,2]=y*K-M[1,0]*ax-M[1,1]*ay
    if sc*K<.6: k=.5; s=cv2.resize(s,None,fx=k,fy=k,interpolation=cv2.INTER_AREA); M[:,:2]/=k
    p=s.astype(np.float32); p[...,:3]*=p[...,3:]/255; z=cv2.warpAffine(p,M,(WW,HH),flags=cv2.INTER_LINEAR); a=z[...,3]/255; r=z[...,:3]
    if tin is not None: r=r*(1-tin[1])+np.array(tin[0])*tin[1]*a[...,None]
    f[:]=f*(1-a*al)[...,None]+r*al
def foto(n,cx,cy,lar): 
    im=I[n]; s=1080/lar*K; M=np.array([[s,0,WW/2-cx*s],[0,s,HH/2-cy*s]],np.float32); return cv2.warpAffine(im,M,(WW,HH),flags=cv2.INTER_LINEAR if s>.6 else cv2.INTER_AREA,borderMode=cv2.BORDER_REFLECT).astype(np.float32)
def fin_(x0,y0,x1,y1): return slice(int(cl(math.floor(y0*K),0,HH)),int(cl(math.ceil(y1*K)+1,0,HH))),slice(int(cl(math.floor(x0*K),0,WW)),int(cl(math.ceil(x1*K)+1,0,WW)))
def alone(f,x,y,r,c,a):   # bagliore: tinge verso il colore, su fondo chiaro la somma sbianca
    q=fin_(x-3.7*r,y-3.7*r,x+3.7*r,y+3.7*r); met(f[q],np.array(c,np.float32),np.clip(np.exp(-((xx[q]-x)**2+(yy[q]-y)**2)/(2*r*r))*a*.6,0,.85))
def scuro(f,a): f[:]=f*(1-a)+NEU*a
def linea(f,pts,c,sp,a=1,neon=True):
    if a<=0: return
    p=np.array(pts,np.float64); g_=sp*7+6; q0=fin_(p[:,0].min()-g_,p[:,1].min()-g_,p[:,0].max()+g_,p[:,1].max()+g_); fz=f[q0]
    if fz.size==0: return
    off=np.array([q0[1].start,q0[0].start]); m=np.zeros(fz.shape[:2],np.uint8); cv2.polylines(m,[np.round((p*K-off)*16).astype(np.int32)],False,255,max(1,round(sp*K)),cv2.LINE_AA,4); q=m.astype(np.float32)/255
    if neon: met(fz,np.array(c),cv2.GaussianBlur(q,(0,0),sp*K*1.3)*a*.35)
    met(fz,np.array(c),q*a)
def cerchio(f,x,y,r,c,sp,a=1): linea(f,[(x+r*math.cos(i*math.pi/30),y+r*math.sin(i*math.pi/30)) for i in range(61)],c,sp,a)
FT={}
def font(n):
    n=max(6,round(n*K))
    if n not in FT: FT[n]=ImageFont.truetype('jost900.ttf',n)
    return FT[n]
NOTTE=False
def testo(f,parti,x,y,n,a=1,sc=1,bordo=9,anc='m'):   # parti: [(testo,colore)]
    parti=[(t,tuple(int(v) for v in c)) for t,c in parti]; parti=[(t,c if not bordo or NOTTE else INK if min(c)>150 else RT if c[2]>200 and c[1]<150 else VT if c[1]>140 and c[2]<150 else c) for t,c in parti]; n*=sc; fo=font(n); lar=sum(fo.getlength(t) for t,_ in parti); h=int(n*K*1.7)+20; m=int(lar)+60; im=Image.new('RGBA',(m,h),(12,8,20,0) if NOTTE else (240,240,240,0)); d=ImageDraw.Draw(im); q=30
    for t,c in parti: d.text((q,h/2),t,font=fo,fill=(c[2],c[1],c[0],255),anchor='lm',stroke_width=round(bordo*K*sc),stroke_fill=(12,8,20,255) if NOTTE else (240,240,240,255)); q+=fo.getlength(t)
    q=30
    for t,c in parti: d.text((q,h/2),t,font=fo,fill=(c[2],c[1],c[0],255),anchor='lm'); q+=fo.getlength(t)
    z=np.asarray(im).astype(np.float32); X=int(x*K-(m/2 if anc=='m' else 30)); Y=int(y*K-h/2); x0,y0,x1,y1=max(0,X),max(0,Y),min(WW,X+m),min(HH,Y+h)
    if x1<=x0 or y1<=y0: return
    z=z[y0-Y:y1-Y,x0-X:x1-X]; al=z[...,3:]/255*a; f[y0:y1,x0:x1]=f[y0:y1,x0:x1]*(1-al)+z[...,2::-1]*al
def pill(f,x,y,lx,ly,c,a=1,bordo=None):
    r=ly/2; dx=np.maximum(np.abs(xx-x)-(lx/2-r),0); d=np.sqrt(dx**2+(yy-y)**2)-r; met(f,np.array(c),np.clip(.5-d*K,0,1)*a)
    if bordo: met(f,np.array(bordo),np.clip(1-np.abs(d+3)*K/2,0,1)*a)
def segno(f,x,y,r,ok,t):
    if t<=0: return
    s=el(t)*r; c=V if ok else RO
    if ok: linea(f,[(x-s*.8,y),(x-s*.2,y+s*.6),(x+s*.9,y-s*.7)],c,r*.24)
    else: linea(f,[(x-s*.7,y-s*.7),(x+s*.7,y+s*.7)],c,r*.24); linea(f,[(x+s*.7,y-s*.7),(x-s*.7,y+s*.7)],c,r*.24)
def notte(c,t,vel=1):
    f=np.zeros((HH,WW,3),np.float32); d=((xx-540)**2+((yy-1050)*.8)**2)**.5/1150; f+=(np.array([70,28,34])*(1-np.clip(d,0,1))[...,None]+np.array([22,10,12])); alone(f,540,1120,420,c,.35)
    r=np.random.default_rng(5)
    for i in range(26):
        y=r.uniform(480,1900); l=r.uniform(120,420); x=(r.uniform(0,1600)-t*r.uniform(900,2200)*vel)%1700-300; cv2.line(f,(int(x*K),int(y*K)),(int((x+l)*K),int(y*K)),tuple(float(v) for v in f[min(HH-1,int(y*K)),WW//2]*1.9+14),max(1,int(3*K)),cv2.LINE_AA)
    return f
from burattino import corri,gamba,posa,strada
from quadri import quadro,luce,scintille,neve
TERRA=1560; FOM=cv2.blur(FO,(61,1)); ANG=np.arctan2(yy-1050,xx-540); RAG=np.sqrt((xx-540)**2+(yy-1050)**2)
MAG=(170,30,255); VIO=(255,45,120); ARA=(20,140,255); GIA=(30,225,255); CIA=(255,215,30); BLU=(255,90,20); TEA=(170,215,20); VES=(60,190,20)
NEU=(np.array([226,226,228],np.float32)-34*np.clip(np.sqrt((xx-540)**2+((yy-900)*.62)**2)/1000,0,1)[...,None]**1.7).astype(np.float32)
def raggi(t,*a,**k): return NEU.copy()
def porto(sx,*a,**k):   # studio neutro: a terra solo righe chiare che scorrono, per il senso della corsa
    f=NEU.copy(); y=np.clip((yy-(TERRA-40))/400,0,1); p=1+y*1.6; u=((xx-540)/p+sx/1.6)%300; m=np.clip(1-np.abs(u-4)*p*.3,0,1)*np.clip((yy-TERRA+40)/60,0,1)*.20; met(f,np.array([120,120,122]),m); return f
def omb(f,x,y,l=230):
    q=fin_(x-3*l,y-60,x+3*l,y+72); met(f[q],np.zeros(3),np.exp(-(((xx[q]-x)/l)**2+((yy[q]-y-6)/20)**2))*.55)
def polvere(f,u,m,x,terra,sc,c=(160,160,164)):   # sbuffo a ogni appoggio
    e=(u*2)%1; dx=gamba(0,m)['tac'][0]*sc-e*330*sc; r=np.random.default_rng(int(u*2))
    for i in range(7): an=r.uniform(.2,2.9); v=r.uniform(40,150)*sc; X=x+dx+math.cos(an)*v*e**.5; Y=terra-math.sin(an)*v*e**.5*.7; q=fin_(X-30,Y-30,X+30,Y+30); met(f[q],np.array(c),np.clip((13*(1+e)-np.sqrt((xx[q]-X)**2+(yy[q]-Y)**2))*K+.5,0,1)*.75*(1-e))
def scia(f,t,y0=560,y1=1500):
    r=np.random.default_rng(8)
    for i in range(16):
        y=r.uniform(y0,y1); l=r.uniform(140,460); x=(r.uniform(0,1700)-t*r.uniform(1900,3400))%1900-480; cv2.line(f,(int(x*K),int(y*K)),(int((x+l)*K),int(y*K)),(178,178,180),max(1,int(r.uniform(2,5)*K)),cv2.LINE_AA)
def dolore(f,X,Y,b,s=1):
    alone(f,X,Y,95*s,RO,1.1+.8*b); cerchio(f,X,Y,(70+12*b)*s,BI,9*s,.9); b>.03 and cerchio(f,X,Y,(80+330*(1-b))*s,RO,12*s,b*1.2)
    for i in range(8): an=i*math.pi/4+.3; r0,r1=(105+20*b)*s,(150+75*b)*s; linea(f,[(X+math.cos(an)*r0,Y+math.sin(an)*r0),(X+math.cos(an+.07)*(r0+r1)/2,Y+math.sin(an+.07)*(r0+r1)/2),(X+math.cos(an)*r1,Y+math.sin(an)*r1)],RO,10*s,.4+.6*b)
def confronto(t,a2,a3,b1):
    v1=w('a2',3); v2=w('a2',8); v3=w('a2',9); g3=a3+.12; v4=w('a3',6); q=t-a2; fin=v4+.75
    def fu(t):
        if t<v1: r_=v1-t; return 1-1.35*r_*r_/(r_+.16)
        if t<g3: return 1+.055*(t-v1)/(g3-v1)
        if t<g3+.95: return 1.055+.945*mo((t-g3)/.95)
        if t<fin: return 2+.05*(t-g3-.95)/(fin-g3-.95)
        return 2.05+1.35*(t-fin)
    u=fu(t); du=max(0,fu(t+1/60)-fu(t-1/60))
    fase=0 if t<g3 else 1; L=.98; TE=1330; s0=strada(u,1)*L; s1=strada(u,0)*L; f=porto(s0*1.0,False); sh=int((TERRA-TE)*K); f=np.vstack([f[sh:],np.repeat(f[-1:],sh,0)]); f2=porto(s1,False); f2=np.vstack([f2[sh:],np.repeat(f2[-1:],sh,0)]); me=WW//2
    punti=[]
    for h,x,m in ((f,255,1),(f2,800,0)): omb(h,x+(gamba(u%1,m)['ca'][0] if (u%1)<.35 else 0)*L,TE,150); punti.append(corri(h,u,m,x,TE,L,K,du=du))
    f[:,me:]=f2[:,me:]; f=f.copy(); e=mo((t-g3)/.4); scuro_=lambda a,b,k:f[:,a:b].__setitem__(slice(None),f[:,a:b]*(1-k)+NEU[:,a:b]*k)
    if t<fin: scuro_(me,WW,.62*(1-e)*ez(q/.5)); scuro_(0,me,.62*e)
    f[:,me-max(1,int(5*K)):me+max(1,int(5*K))]=150
    for x,lab,c,ok in ((270,'SBAGLIATA',RO,False),(810,'CORRETTA',(60,205,40),True)): s=el(q-.05-.12*ok); s>0 and (pill(f,x,572,430*s,92*s,c,1,BI),testo(f,[(lab,BI)],x,569,58,sc=max(.1,s),bordo=0))
    for n,(x,c,ta,tb) in enumerate(((255,RO,v1,v2),(800,V,v4-.75,v4-.1))):
        if t<ta-.25 or (n==0 and g3+.05<t<g3+.95) or t>fin+.05: 
            if not(n==0 and t>fin): pass
        attivo=(ta-.25<=t<g3) if n==0 else (g3+.95<=t<fin)
        if attivo:
            P=punti[n]; al=ez((t-ta+.25)/.3); y0=P['anca'][1]
            for j in range(int((TE+40-y0)/26*al)+1): linea(f,[(x,y0+j*26),(x,y0+j*26+13)],INK,7,1,False)
            l=ez((t-ta)/.3); xf=(P['tac'][0]+P['pun'][0])/2
            if l>0: xb=x+(xf-x)*l; linea(f,[(x,TE+58),(xb,TE+58)],c,15); s=1 if xf>x else -1; linea(f,[(xb-24*s,TE+34),(xb,TE+58),(xb-24*s,TE+82)],c,15)
            z=t-tb
            if z>0: dolore(f,*P['gin'],math.exp(-(z%.7)*4),.62) if n==0 else (alone(f,*P['gin'],60,V,.9),cerchio(f,*P['gin'],52,V,9))
            if n==0 and t>v3-.05: r=ez((t-v3+.05)/.25); X,Y=P['tac']; linea(f,[(X+190,Y-150),(X+190-130*r,Y-60)],INK,16); linea(f,[(X+190-130*r+44,Y-52),(X+190-130*r,Y-60),(X+190-130*r+10,Y-104)],INK,16)
    A=lambda ta:el(t-ta) if t>ta else 0
    for x,ta,txt,c in ((270,v1,'PIEDE LONTANO',RO),(270,v2,'GINOCCHIO RIGIDO',RO),(810,v4-.75,'PIEDE SOTTO',V),(810,v4-.1,'GINOCCHIO MORBIDO',V)):
        s=A(ta); s>0 and testo(f,[(txt,c)],x,1455 if 'PIEDE' in txt else 1520,46 if len(txt)<16 else 42,sc=max(.1,s))
    if t>fin-.1: segno(f,810,1610,46,True,t-fin+.1); segno(f,270,1610,40,False,t-fin+.1)
    return f
def scena(t):
    a1,a2,a3,b1,b2,m1,c1,c2,f1=[g(k)-.12 for k in ('a1','a2','a3','b1','b2','m1','c1','c2','f1')]; s1=g('s1')-.12; fine=T['f1'][1]
    if t<s1:       # apertura sul tramonto: si vede lui, si piomba sulle ginocchia, si risale al volto
        def ch(t,ks):
            for (a,*p),(b,*r) in zip(ks,ks[1:]):
                if t<=b: e=mo((t-a)/(b-a)); return [x+(y-x)*e for x,y in zip(p,r)]
            return ks[-1][1:]
        g0=w('h1',4); cx,cy,la=ch(t,[(-.45,610,930,1110),(g0,632,1070,600),(2.45,632,1050,540),(3.15,668,560,600),(4.2,672,520,560)]); b=max(math.exp(-((t-c)%9)*5) if t>=c else 0 for c in (g0,g0+.22,g0+.78,g0+1.0,g0+1.56,g0+1.78)); d=mo((t-g0+.25)/.35)*(1-mo((t-2.55)/.5)); ur=math.exp(-max(0,t-g0)*8)*(t>=g0)
        f,to=quadro('intro',WW,HH,cx+9*ur*math.sin(t*75),cy,la*(1-.018*b*d),px=-9*math.sin(t*.9),py=-6*mo(t/3),resp=math.sin(t*3.2)); gr=f.mean(2,keepdims=True); f=f*(1-.62*d)+(gr*np.array([.62,.42,.50]))*.62*d; f*=1-.30*d
        for x,y in ((410,1400),(785,1345)): luce(f,*to(x,y),95/la*WW,(30,255,60),(.30+.22*math.sin(t*9+x))*(1-d))
        scintille(f,to,t,[(410,1400),(785,1345)],(60,255,90),44,1-.8*d); k=WW/la
        for x,y in ((492,1075),(768,1050)):
            X,Y=to(x,y); luce(f,X,Y,62*k*(1+.25*b),(20,25,255),(.55+1.1*b)*d); luce(f,X,Y,20*k,(120,150,255),(.5+.9*b)*d)
            for h in range(2): e=(1-b) if h==0 else ((t*1.3)%1); d>.1 and linea(f,[((X+math.cos(o*math.pi/24)*(34+150*e)*k)/K,(Y+math.sin(o*math.pi/24)*(34+150*e)*k)/K) for o in range(49)],(70,70,255),7,(1-e)*d)
        f*=(1-(.35+.25*d)*np.clip((np.sqrt((xx-540)**2+((yy-960)*.62)**2)-420)/520,0,1)**1.4)[...,None]; ur>.05 and f.__iadd__(np.array([20,20,150])*ur*.5); return f
    if t<a1:       # tre errori
        q=t-s1; u=.2+1.3*q; f=porto(strada(u,1)*1.42); scia(f,t); omb(f,540,TERRA-10); polvere(f,u,1,540,TERRA-10,1.42); corri(f,u,1,540,TERRA-10,1.42,K,du=.044)
        for i in range(3):
            e=t-w('s1',3+i)
            if e>0: x=250+290*i; s=el(e); alone(f,x,1700,110,RO,.5); pill(f,x,1700,176*s,176*s,RO,1,BI); testo(f,[(str(i+1),BI)],x,1694,118,sc=max(.1,s),bordo=0)
        return f
    if t<a2:       # passo lungo, al rallentatore verso la fine
        q=t-a1; u=.55+1.15*q-.16*q*q; f=porto(strada(u,1)*1.5,True,(RO,.16)); scia(f,t); omb(f,520,TERRA); polvere(f,u,1,520,TERRA,1.5); corri(f,u,1,520,TERRA,1.5,K,du=.044); return f
    if t<b1: return confronto(t,a2,a3,b1)
    if t<b2:       # la scarpa da gara pesta tutti i giorni
        q=t-b1; f=raggi(t,MAG,VIO,ARA,.8); v=w('b1',5); n=(t-v)/.13; h=0; im=9
        if 0<=n<7: h=abs(math.sin((n%1)*math.pi))*120; im=(n%1)*.13
        elif n>=7: im=t-v-.91
        else: h=30*abs(math.sin(q*5))
        y=1180-h; sq=1-.07*math.exp(-im*22) if n>=0 else 1; met(f,np.array([188,188,190]),np.clip((yy-1190)*K,0,1)*.85); n>=0 and cerchio(f,400,1190,60+im*1500,(150,150,152),8,cl(1-im*5)); spr(f,'gara',840,930,540+(1-ez(q/.35))*-1000,y,.76,rot=-5*h/120,sy=sq)
        for i in range(7):
            e=t-v-i*.13; x=150+130*i; on=e>0; pill(f,x,1500,110,110,RO if on else (120,116,116),1,BI); testo(f,[('LMMGVSD'[i],BI)],x,1497,62,sc=1+.35*math.exp(-e*9) if on else 1,bordo=0)
        testo(f,[('OGNI GIORNO',BI)],540,1385,58,a=cl((q-.3)*4)); return f
    if t<m1:       # confronto: gara e lenti
        q=t-b2; e=ez(q/.35); f=raggi(t,TEA,VES,(120,255,235),.5); spr(f,'gara',840,650,540+60*e,1130-440*e,.76-.32*e,rot=-7*(1-e)+2*math.sin(q*4)); testo(f,[('GARA',BI)],150,690,60,a=e); segno(f,935,690,58,False,q-.25)
        k=t-w('b2',2); bb=abs(math.sin(max(0,k-.3)*5.2))*math.exp(-max(0,k-.3)*.55)*130; u=ez(k/.35); sch=1-.11*(1-min(1,bb/40)) if k>.3 else 1
        if u>0: met(f,np.array([188,188,190]),np.clip((yy-1500)*K,0,1)*.75); omb(f,560,1500,330-bb); spr(f,'scarpa',900,1165,560+(1-u)*1100,1500-bb,.53,sy=sch); testo(f,[('LENTI',BI)],540,1600,80,a=u); segno(f,935,1010,74,True,t-w('b2',6)+.05)
        return f
    if t<c1:       # mandalo
        q=t-m1; u=.1+1.25*q; f=porto(strada(u,0)*1.35); scia(f,t); omb(f,430,TERRA); polvere(f,u,0,430,TERRA,1.35); corri(f,u,0,430,TERRA,1.35,K,du=.044); s=el(q-.05); v=mo((q-1.0)/.8); X,Y=760+v*520,900-v*420+24*math.sin(q*5); h=190*max(.05,s)
        alone(f,X,Y,150,V,.5); [linea(f,[(X-h-60-150*i,Y+50+34*i),(X-h-130-150*i,Y+66+36*i)],INK,8,.8-.2*i) for i in range(3)]; pp=np.array([(-1,.05),(1,-.9),(.25,1),(-.12,.28),(-1,.05)])*h+(X,Y); mm=np.zeros((HH,WW),np.uint8); cv2.fillPoly(mm,[np.round(pp*K).astype(np.int32)],255,cv2.LINE_AA); met(f,np.array([60,190,35],np.float32),mm/255.); linea(f,pp,BI,13); linea(f,[pp[3],pp[1]],BI,11); return f
    if t<c2:       # i chilometri salgono di colpo
        q=t-c1; u=.3+1.3*q-.18*q*q; z=mo((t-w('c1',1))/1.1); m=z; f=porto(strada(u,m)*1.42,True,((110,20,40),.45),.12); scia(f,t); omb(f,520,TERRA); polvere(f,u,m,520,TERRA,1.42); P=corri(f,u,m,520,TERRA,1.42,K,du=.044); z>.5 and dolore(f,*P['gin' if (u%1)<.45 else 'gin2'],math.exp(-((u*2)%1)*3),.55)
        km=10+z*11; b=1+.12*z*abs(math.sin(q*12)); testo(f,[(f'{km:.0f}',BI if z<.4 else RO),(' KM',BI)],770,560,120,sc=b); return f
    if t<f1:       # dieci per cento
        q=t-c2; u_=.1+1.2*q; f=porto(strada(u_,0)*1.35,True,((120,30,30),.55),.35); base=1500; h1=520*ez(q/.4); e=ez((t-w('c2',3))/.4); X1,X2=330,750
        for X,h,c in ((X1,h1,(150,146,146)),(X2,h1*1.0*e,(150,146,146))): h>4 and met(f,np.array(c),((np.abs(xx-X)<130)&(yy<base)&(yy>base-h))*.92)
        if e>0: met(f,np.array(V),((np.abs(xx-X2)<130)&(yy<base-h1*e)&(yy>base-h1*e-90*e))*1.); alone(f,X2,base-565,130,V,.5*e); s=el(t-w('c2',3)); testo(f,[('+10%',V)],X2,base-740,150,sc=max(.1,s))
        linea(f,[(130,base),(950,base)],INK,6,1,False); testo(f,[('10 KM',(255,255,255))],X1,base-h1/2,74,bordo=0,a=cl(q*3)); e>.5 and testo(f,[('11 KM',(255,255,255))],X2,base-h1/2,74,bordo=0)
        testo(f,[('LA PIÙ LUNGA',BI)],X1,base+48,42); testo(f,[('DEL MESE',BI)],X1,base+98,42); testo(f,[('LA PROSSIMA,',V)],X2,base+48,42,a=e); testo(f,[('AL MASSIMO',V)],X2,base+98,42,a=e); testo(f,[('Frandsen 2025, 5.205 runner',(255,255,255))],540,base+165,30,bordo=4); return f
    q=t-f1; e=t-fine+.55; z=mo(q/3.4)     # chiusura: dal volto alla strada verde che si accende
    f,to=quadro('fine',WW,HH,390+175*z,790+190*z,560+530*z,px=-46*(1-z)+14,py=20*z,resp=math.sin(t*2.6)); k=WW/(560+530*z); vi=[(235,1745),(420,1640),(560,1560),(720,1420),(875,1265),(862,1120),(850,1000),(880,900),(840,820),(902,745),(830,690),(815,660)]
    L=np.r_[0,np.cumsum(np.hypot(*np.diff(np.array(vi),axis=0).T))]; acc=mo((t-w('f1',0)-.2)/2.0); f*=.80
    for o in np.linspace(0,1,46):
        x,y=np.interp(o*L[-1],L,[p[0] for p in vi]),np.interp(o*L[-1],L,[p[1] for p in vi]); pe=(1-o*.82); on=cl((acc*1.1-o)*8); onda=math.exp(-(((o-(t*.75)%1.15)/.07)**2)); luce(f,*to(x,y),58*pe*k,(40,255,70),(.10+.42*onda)*on)
    for x,y,p in ((620,760,1),(560,860,2),(600,680,3)): luce(f,*to(x,y),80*k,(30,20,255),.22*max(0,math.sin(t*7+p*2)*math.sin(t*11.3+p))*(1-.6*acc))
    scintille(f,to,t,[(235,1690),(470,1540),(870,1270)],(70,255,100),42); neve(f,t,K); f*=(1-.42*np.clip((np.sqrt((xx-540)**2+((yy-960)*.62)**2)-430)/520,0,1)**1.4)[...,None]
    if e>0:
        f*=1-.50*ez(e/.3); s=el(e); k=620/LG.shape[1]; spr(f,LG,LG.shape[1]/2,LG.shape[0]/2,540,800,k*max(.05,s)); b=1+.03*math.sin(e*8); alone(f,540,1180,240,V,.4); pill(f,540,1180,860*s*b,170*s*b,(60,215,40),1,BI); testo(f,[('COMMENTA BETA',BI)],540,1174,78,sc=max(.1,s*b),bordo=0)
    return f
C=dict(h1='*GINOCCHIA KO*@8',h2='ECCO *PERCHÉ*@2',s1='SPESSO C’ENTRA@2|*UNO* DI QUESTI@3|*TRE ERRORI*@2',a1='IL *PASSO*@3|*TROPPO LUNGO*@2',a2='IL PIEDE *CADE*@3|*LONTANO* DAL CORPO@3|E IL *GINOCCHIO*@3|*FRENA*@1',a3='*ACCORCIA* IL PASSO@3|E APPOGGIA@2|PIÙ *SOTTO DI TE*@4',b1='LE *SCARPE DA GARA*@5|*TUTTI I GIORNI*@3',b2='PER I *LENTI*@3|USANE UN PAIO@3|*AMMORTIZZATO*@1',m1='*MANDALO*@1|A CHI CORRE *SEMPRE*@4|*CON QUELLE*@2',c1='*TROPPI CHILOMETRI*@3|*DI COLPO*@2',c2='AL *MASSIMO*@2|IL *10% IN PIÙ*@6|DELLA CORSA@2|*PIÙ LUNGA* DEL MESE@4',f1='*MYONO* TI AVVISA@3|QUANDO È IL CASO@4|DI ANDARE *PIÙ PIANO*@4')
CA=[]
for k,s in C.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA[0][0]=-1; NUM=dict(a='1',b='2',c='3')
def frame(t):
    global NOTTE; NOTTE=t<g('s1')-.12 or t>=g('f1')-.12
    f=scena(t); fine=T['f1'][1]; j=max(i for i,c in enumerate(CA) if c[0]-.06<=t); c0,s,k=CA[j]
    if t<fine-.55:
        ac=RO if k in('h1','a1','a2','b1','c1','s1') else V; ac=(95,85,255) if ac==RO else ac; parti=[(p,ac if i%2 else BI) for i,p in enumerate(s.split('*')) if p]; n=104; L=sum(font(n).getlength(p) for p,_ in parti)/K; ap=k in('h1','h2'); n=min(n,n*(800 if ap else 940)/L); e=t-c0+.06; cx_,cy_=(485,1500) if ap else (540,345)
        testo(f,parti,cx_,cy_,n,a=cl(e*12+.2),sc=1 if j==0 else .86+.14*ez(e*7),bordo=11)
        if j==0: testo(f,[('DOPO LA CORSA?',BI)],cx_,cy_+105,74,bordo=10)
        if k[0] in NUM and k not in('a2','a3'): pill(f,108,475,92,92,RO,1,BI); testo(f,[(NUM[k[0]],BI)],108,472,62,bordo=0)
        spr(f,LG,LG.shape[1],LG.shape[0]/2,990,240,150/LG.shape[1])
    return np.clip(f,0,255).astype(np.uint8)
if __name__=='__main__':
    if OUT.endswith('.png'): cv2.imwrite(OUT,np.hstack([np.vstack([frame(float(t)) for t in c.split(',')]) for c in sys.argv[6].split('/')])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r',str(30//PS),'-i','-','-c:v','libx264','-preset','veryfast','-crf','12',OUT],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(frame(n/30).tobytes())
    p.stdin.close(); p.wait()
