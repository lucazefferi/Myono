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
from gemini import corri,gamba,strada
from quadri import quadro,luce,scintille,neve
from sfondo import scorre
from tramonto import porto_vivo
from gemini import fotogramma,HX,SG,SUO
from pollice import scena_pollice
TERRA=1560; FOM=cv2.blur(FO,(61,1)); ANG=np.arctan2(yy-1050,xx-540); RAG=np.sqrt((xx-540)**2+(yy-1050)**2)
MAG=(170,30,255); VIO=(255,45,120); ARA=(20,140,255); GIA=(30,225,255); CIA=(255,215,30); BLU=(255,90,20); TEA=(170,215,20); VES=(60,190,20)
NEU=(np.array([238,238,239],np.float32)-26*np.clip(np.sqrt((xx-540)**2+((yy-900)*.62)**2)/1000,0,1)[...,None]**1.7).astype(np.float32)
def raggi(t,*a,**k): return NEU.copy()
def porto(sx,*a,**k):   # studio neutro: a terra solo righe chiare che scorrono, per il senso della corsa
    f=NEU.copy(); y=np.clip((yy-(TERRA-40))/400,0,1); p=1+y*1.6; u=((xx-540)/p+sx/1.6)%300; m=np.clip(1-np.abs(u-4)*p*.3,0,1)*np.clip((yy-TERRA+40)/60,0,1)*.20; met(f,np.array([120,120,122]),m); return f
def omb(f,x,y,l=230,forza=False):
    if not forza: return      # la clip ha gia' la sua ombra
    q=fin_(x-3*l,y-60,x+3*l,y+72); met(f[q],np.zeros(3),np.exp(-(((xx[q]-x)/l)**2+((yy[q]-y-6)/20)**2))*.55*forza)
def polvere(*a): pass
def scia(f,t,y0=560,y1=1500):
    r=np.random.default_rng(8)
    for i in range(16):
        y=r.uniform(y0,y1); l=r.uniform(140,460); x=(r.uniform(0,1700)-t*r.uniform(1900,3400))%1900-480; cv2.line(f,(int(x*K),int(y*K)),(int((x+l)*K),int(y*K)),(178,178,180),max(1,int(r.uniform(2,5)*K)),cv2.LINE_AA)
def dolore(f,X,Y,b,s=1):         # il ginocchio diventa rosso pieno, dentro la gamba, e a ogni colpo un anello netto esplode da li' (Davide)
    if s<=.02: return
    q=fin_(X-400*s,Y-400*s,X+400*s,Y+400*s); d=np.sqrt((xx[q]-X)**2+((yy[q]-Y)*.90)**2)/s; a=min(1,s*2.5); r=f[q]; p=cl(-math.log(max(b,1e-9))/2.8)
    gam=np.clip((120-r.max(2))/50,0,1); luce=r.mean(2)/60.
    met(r,np.array([60,45,255],np.float32),np.exp(-(d/105)**2)*(1-gam)*(.38+.34*b)*a)
    g=np.clip((92-d)/26,0,1); g=g*g*(3-2*g)*gam*a; c=np.exp(-(d/40)**2)*(.35+.65*b)
    r[:]=np.clip(r*(1-g[...,None])+(np.dstack([22+20*luce+95*c,14+16*luce+130*c,232+30*luce+10*c]))*g[...,None],0,255)
    if p<1:                      # l'anello: parte spesso e veloce, si assottiglia allargandosi
        R=60+300*(1-(1-p)**3); L=3+27*(1-p)**1.6; dd=np.sqrt((xx[q]-X)**2+(yy[q]-Y)**2)/s; an=np.clip((L/2-np.abs(dd-R))*s*K+.5,0,1); met(r,np.array([45,30,250],np.float32),an*(1-p**3)*a)
GR=(205,203,203)
def barra(f,x,y,l,v,c,h=40):     # misuratore orizzontale che parte da x
    pill(f,x+l/2,y,l,h,GR); v=max(v*l,h); pill(f,x+v/2,y,v,h,c)
def zona(f,x,te,sc,a,c=V):       # la fascia a terra sotto il corpo: qui deve cadere il piede
    if a<=0: return
    r=78*sc; m=(np.abs(xx-x)<r)*np.clip((te+16-yy)/420,0,1)*(yy>te-430*sc)*(yy<te+16); met(f,np.array(c),(1-np.clip((te+16-yy)/(430*sc),0,1))*(np.abs(xx-x)<r)*(yy<te+16)*.34*a); pill(f,x,te+18,2*r*a,18,c)
def gambainfo(f,P,x,te,sc,c,a):  # stinco: quanto e' inclinato rispetto alla verticale
    if a<=0: return
    (kx,ky),(cx,cy)=P['gin'],P['cav']; kx-=8*sc; ex,ey=kx+(cx-kx)*a,ky+(cy-ky)*a; linea(f,[(kx,ky),(ex,ey)],BI,20*sc,1,False); linea(f,[(kx,ky),(ex,ey)],c,12*sc,1,False)
    for X,Y in ((kx,ky),(ex,ey)): pill(f,X,Y,34*sc,34*sc,BI); pill(f,X,Y,22*sc,22*sc,c)
def quota(f,x0,x1,y,c,a,sp=13):  # distanza fra corpo e piede
    if a<=0: return
    x1=x0+(x1-x0)*a; linea(f,[(x0,y),(x1,y)],c,sp,1,False); linea(f,[(x0,y-24),(x0,y+24)],c,sp,1,False); linea(f,[(x1,y-24),(x1,y+24)],c,sp,1,False)
def tratt(f,x,y0,y1): [linea(f,[(x,y),(x,min(y+14,y1))],INK,7,1,False) for y in np.arange(y0,y1,27)]
CAD=30/26
FER=1/26                         # a corsa ferma: un disegno originale esatto, immobile
def rampa(x,a=.1): x=cl(x); return x*x/(2*a*(1-a)) if x<a else 1-(1-x)**2/(2*a*(1-a)) if x>1-a else (x-a/2)/(1-a)
def fase1(t):                    # corre, arriva all'appoggio sulla parola, resta li' quasi fermo; poi un altro giro corretto
    a2=g('a2')-.12; a3=g('a3')-.12; v1=w('a2',3)
    if t<v1: r_=v1-t; return 1-CAD*r_*r_/(r_+.03)
    if t<a3: return 1.
    if t<a3+.95: return 1+(1+FER)*rampa((t-a3)/.95)
    return 2+FER
def verde():      # quando finisce il passo giusto: fermo quanto quello rosso (Davide)
    a3=g('a3')-.12; return a3+.9+(a3+.05-(w('a2',3)-.05))
def errore1(t):                  # una figura grande: dove cade il piede, e cosa fa lo stinco
    a2=g('a2')-.12; a3=g('a3')-.12; v1=w('a2',3); v2=w('a2',8); v3=w('a2',9); u=fase1(t); du=max(0,fase1(t+1/60)-fase1(t-1/60)); z=mo((t-a2)/.45); sc=1.62-.14*z; x=520-75*z; te=1560-150*z; m=1-mo((t-a3-.1)/.7); ok=t>a3+.9
    f=porto(strada(u,m)*sc); scorre(f,strada(u,m)*sc,te,1-mo((t-v1+.42)/.28) if t<a3 else mo((t-a3-.04)/.16)*(1-mo((t-a3-.62)/.22)),K); s0=sc*1.1; av=ez((t-v1+.35)/.35); fermo=(v1-.05<t<a3+.05) or ok; c=V if ok else RO
    P=corri(f,u,m,x,te,sc,K,du=du)
    if av>0: tratt(f,x,P['anca'][1]+10,P['anca'][1]+10+(te-P['anca'][1])*av)
    t1=v1 if not ok else a3+.95; t2=v2 if not ok else a3+1.05
    if fermo:
        xf=(P['tac'][0]+P['pun'][0])/2; quota(f,x,xf,te+72,c,ez((t-t1)/.3)); s=el(t-t1); s>0 and testo(f,[('LONTANO' if not ok else 'SOTTO AL BARICENTRO',c)],max(x+60,(x+xf)/2),te+138,66,sc=max(.1,s))
        gambainfo(f,P,x,te,sc,c,ez((t-t2)/.3))
        if not ok and t>v2: dolore(f,P['gin'][0]-8,P['gin'][1],math.exp(-((t-v2)%.7)*4),.62); s=el(t-v2); testo(f,[('GINOCCHIO',RO)],862,P['gin'][1]-44,44,sc=max(.1,s)); testo(f,[('QUASI DRITTO',RO)],862,P['gin'][1]+8,44,sc=max(.1,s))
    if t>v3-.08 and not (t>a3+.05 and not ok):   # misuratore della frenata
        e=ez((t-v3+.08)/.3); v=.92*e if not ok else .92-.60*mo((t-a3-.95)/.4); testo(f,[('FRENATA',INK)],210,te+230,50,a=e); barra(f,360,te+232,560,v,RO if v>.6 else (0,150,240) if v>.42 else V,44)
    return f
def parte(): return g('x1')-.12-.40          # quando le due figure ferme ricominciano a correre
def lerp(a,b,h): return a+(b-a)*h
def confronto(t):                # la figura corretta si fa da parte, entra quella sbagliata; poi la camera torna su quella sbagliata che corre: nessuno stacco
    q=t-verde(); k=max(0,t-parte()); h=mo(q/.45); j=mo(k/.65); u=k*CAD; ao=1-mo(k/.25); dv=540*h+560*j; F_=[]
    for m in (1,0):
        if (m and dv<=1) or (not m and dv>=1079): F_.append(None); continue
        c,lab=(RO,'SBAGLIATA') if m else (V,'CORRETTA')
        if m: x=250-540*(1-h)+180*j; TE=1310+250*j; L=1.02*(1.52/1.02)**j; sh=TERRA-TE; e=ez((q-.25)/.3)
        else: x=lerp(445,790,h)+560*j; TE=lerp(1410,1310,h); L=1.48*(1.02/1.48)**h; sh=250*h; e=1.
        f=porto(strada(u,m)*L); scorre(f,strada(u,m)*L,TERRA,mo(k/.14),K,y0=640-210*j+sh); n=int(sh*K); f=np.vstack([f[n:],np.repeat(f[-1:],n,0)]) if n else f; P=corri(f,u+(0 if m else FER),m,x,TE,L,K,du=.001 if k==0 else 1); X=x+20
        if ao>0:
            b=f; f=f.copy(); tratt(f,x,P['anca'][1]+10,TE); quota(f,x,(P['tac'][0]+P['pun'][0])/2,TE+(62 if m else lerp(72,62,h)),c,e); gambainfo(f,P,x,TE,L,c,e)
            if m: testo(f,[('PIEDE LONTANO',c)],X,TE+130,50,a=cl(e)); testo(f,[('FRENATA',INK)],X,TE+212,42,a=cl(e)); barra(f,X-190,TE+262,380,.92*e,c,40)
            else:
                h<.5 and testo(f,[('SOTTO AL BARICENTRO',c)],max(x+60,x),TE+138,66,a=1-2*h); h>.5 and testo(f,[('PIEDE SOTTO',c)],X,TE+130,50,a=2*h-1)
                testo(f,[('FRENATA',INK)],(210+345*h if h<.5 else 810-345*(1-h))+560*j,TE+(230 if h<.5 else 212),50 if h<.5 else 42,a=max(0,abs(1-2*h)*1.6-.6)); barra(f,lerp(360,620,h)+560*j,TE+lerp(232,262,h),lerp(560,380,h),.32,c,lerp(44,40,h))
            z=el(q-.3); z>0 and (pill(f,X,572,440*z,94*z,RO if m else (60,205,40),1,BI),testo(f,[(lab,BI)],X,569,58,sc=max(.1,z),bordo=0)); segno(f,X,TE+350,40,not m,q-.5); f=b*(1-ao)+f*ao
        F_.append(f)
    d=int(np.clip(dv*K,0,WW)); f=F_[0] if F_[0] is not None else F_[1]; f=np.array(f,np.float32)
    if F_[0] is not None and F_[1] is not None: f[:,d:]=F_[1][:,d:]; l=max(1,int(4*K)); f[:,max(0,d-l):d+l]=160
    return f
def u0(): return (g('b1')-.12-parte())*CAD   # la fase della corsa con cui comincia il punto 2: la stessa che arriva da «Mandalo»
def off2(): return strada(u0(),1)*1.52
def cad2(t):                     # fase della corsa nel punto 2: lenta e lunga, poi fitta e corta
    b1=g('b1')-.12; k=w('b3',3); return u0()+(t-b1)*28/26 if t<k else u0()+(k-b1)*28/26+(t-k)*31.5/26   # +12,5% vero, come il contatore: 160 -> 180
def barre2(f,t):                # punto 2: +12,5% e i tre misuratori che cambiano sulle parole
    b1,b3=g('b1')-.12,g('b3')-.12; k1=w('b3',3); k3=w('b3',9); k4=w('b3',12); ra=lambda a:mo((t-a)/.18); cc=ra(k1); cc>0 and testo(f,[('+12,5%',VT)],835,815,76,sc=max(.1,cc))
    # lunghezze illustrative, scelte perche' la differenza si veda (Davide): il dato vero e' quello scritto, -14%
    righe=((b1+.12,k1,.42,.86,'FREQUENZA','BASSA','PIÙ ALTA'),(w('b2',2),k3,.97,.58,'TEMPO A TERRA','LUNGO','PIÙ BREVE'),(w('b2',8),k4,.97,.52,'CARICO SUL GINOCCHIO','ALTO','PIÙ BASSO'))
    for i,(ta,tb,v0,v1,lab,p0,p1) in enumerate(righe):
        y=1218+148*i; e=ra(ta); z=ra(tb)
        if e<=0: continue
        v=(v0+(v1-v0)*z)*e; c=V if z>.5 else RO; fo=font(44); lw=fo.getlength(lab)/K; testo(f,[(lab,INK)],90+lw/2,y,44,a=e); r=p1 if z>.5 else p0; rw=font(50).getlength(r)/K; pu=1+.22*math.exp(-max(0,t-tb)*6)*(t>tb); testo(f,[(r,c)],975-rw/2,y,50,a=e,sc=pu); barra(f,85,y+62,890,v0*e,(185,180,250),44) if z>0 and v1<v0 else None; l_=890*v; (z>0 and v1<v0) or barra(f,85,y+62,890,v,c,44); z>0 and v1<v0 and pill(f,85+l_/2,y+62,l_,44,c)
    e=ra(b3); e>0 and testo(f,[('STESSA VELOCITÀ',INK)],835,895,38,a=e)
    testo(f,[('Lenhart 2014, 30 runner: +10% di passi, -14% di carico sulla rotula',INK)],540,1650,27,bordo=4,a=ra(k4))
def errore2(t,solo=False):                  # stessa velocita': impronte a terra, e tre misuratori che cambiano sulle parole
    b1,b2,b3=[g(k)-.12 for k in ('b1','b2','b3')]; k1=w('b3',3); k2=w('b3',6); k3=w('b3',9); k4=w('b3',12); ra=lambda a:mo((t-a)/.18); m=1-mo((t-k1)/.3); u=cad2(t); sc=.98; te=1085; X=365
    f=porto(0); vel=560; pos=(t-b1)*vel    # la velocita' e' la stessa prima e dopo
    scorre(f,pos+off2(),te,1,K,False)
    met(f,np.array([176,176,178]),np.clip(1-np.abs(yy-te-9)/3,0,1)*.9)
    U=u0(); n0=int(U*2)-3                          # un'impronta ogni appoggio: mezzo giro
    for h in range(n0,n0+90):
        uh=h*.5; tk=b1+(uh-U)*26/28; kf=cad2(k1)
        if uh>kf: tk=k1+(uh-kf)*26/31.5
        d=X+70*(.75+.25*m)-(t-tk)*vel
        if -60<d<1140 and tk<t+.02: c=RO if tk<k1 else V; pill(f,d,te+34,78,20,c); pill(f,d-26,te+34,30,26,c)
        if -60<d<1500 and tk>=t+.02 and tk<t+1.6: pill(f,d,te+34,78,20,GR); pill(f,d-26,te+34,30,26,GR)
    solo or corri(f,u,m,X,te,sc,K)
    batt=(u*2)%1; b=math.exp(-batt*5); c=RO if m>.5 else V; b4=g('b4')-.12; k5=w('b4',7); num=160+20*ra(k1); s=1+.05*b
    pill(f,835,640,340*s,250*s,BI,1,c); testo(f,[(f'{num:.0f}',INK)],835,610,130,sc=s,bordo=0); testo(f,[('PASSI AL MINUTO',INK)],835,708,28,bordo=0)
    vb=mo((t-b4+.24)/.24)        # le tre barre sfumano, poi si disegna il contagiri
    if vb<1: g_=f.copy(); barre2(g_,t); f=g_*(1-vb)+f*vb if vb>0 else g_
    if t>=b4:                    # contagiri: si sale fino ai 180
        f0=f.copy(); va=mo((t-b4)/.22); e=ra(b4); cx,cy,R=540,1590,325; an=lambda v:math.pi*(1-(v-140)/60); pt=lambda v,r:(cx+r*math.cos(an(v)),cy-r*math.sin(an(v)))
        linea(f,[pt(v,R) for v in np.linspace(140,140+60*e,60)],GR,62,1,False)
        if e>.95: linea(f,[pt(v,R) for v in np.linspace(180,200,24)],V,62,1,False)
        for v in (140,160,180,200): gr=v==180; testo(f,[(str(v),VT if gr else INK)],*pt(v,R+(92 if gr else 74)),66 if gr else 40,a=e,sc=1+.3*math.exp(-max(0,t-k5)*5)*(gr and t>k5))
        v=140+40*mo((t-b4-.12)/.45)+1.2*math.sin(t*9)*(.3+.7*math.exp(-max(0,t-k5)*3)); c=V if v>178 or t>b4+.6 else RO
        linea(f,[(cx,cy),pt(v,R-52)],INK,20,1,False); pill(f,cx,cy,76,76,INK); pill(f,cx,cy,34,34,c); return f0*(1-va)+f*va if va<1 else f
    return f
def arrivo(t,tc):                # fase della corsa che arriva all'appoggio nell'istante tc e li' quasi si ferma
    r=tc-t; return -(r-.05)*CAD if r>.10 else -CAD*r*r/.20 if r>0 else 0.
def ginoc(): z=fotogramma(0,1,.001); return (z[2]-HX)*SG,(z[3]-SUO)*SG
def tutta():                     # una corsa sola, dai tre errori al punto 1: parte dalla fase dell'apertura e arriva a quella del punto 1, a ritmo costante
    s1=g('s1')-.12; a2=g('a2')-.12; tc=w('h1',5)-.02; tr=w('h1',8)+.10; ua=arrivo(tr,tc)+(s1-tr)*CAD; ub=fase1(a2); d=ub-ua; c=(d-math.floor(d))+round((a2-s1)*CAD-(d-math.floor(d))); return s1,a2,ua,ub,c/(a2-s1)
def corsa(t):
    s1,a2,ua,ub,ri=tutta(); u=ub-(a2-t)*ri; f=porto(strada(u,1)*1.62); scorre(f,strada(u,1)*1.62,TERRA,1,K); corri(f,u,1,520,TERRA,1.62,K,du=.044); return f
def apertura(t):                 # corre su bianco come il resto, il piede cade troppo avanti, la camera va sul ginocchio che si accende
    tc=w('h1',5)-.02; tr=w('h1',8)+.10; q=t-tc; u=arrivo(t,tc) if t<tr else arrivo(tr,tc)+(t-tr)*CAD*mo((t-tr)/.25+.35); d=mo((q+.10)/.22); z=mo((q-.02)/.40)*(1-mo((t-tr)/.45)); sc=1.74+.70*z; te=1405; gx,gy=ginoc(); x=490*(1-z)+(560-gx*sc)*z; te=te*(1-z)+(872-gy*sc)*z; s1,a2,ua,ub,ri=tutta(); gl=mo((t-s1+.30)/.30); sc+=(1.62-1.74)*gl; x+=30*gl; te+=(TERRA-1405)*gl; sb=strada(u,1)*1.74+strada(ub-(a2-s1)*ri,1)*1.62-strada(ua,1)*1.74   # alla fine la camera e' gia' quella della corsa dopo: nessuno stacco
    mv=1-mo((q+.2)/.22)+mo((t-tr)/.3); ur=math.exp(-max(0,q)*9)*(q>=0); x+=10*ur*math.sin(t*80); f=porto(sb); scorre(f,sb,1405+(TERRA-1405)*gl,cl(mv),K)
    gl<1 and omb(f,x+60*(q>-.1),te,200,1-gl); P=corri(f,u,1,x,te,sc,K,du=.001 if tc<t<tr else .044); b=math.exp(-((q%.62)*4.5)) if q>=0 else 0
    if q>-.02: s0=1+.75*z; e=ez(q/.16); xf=(P['tac'][0]+P['pun'][0])/2; dolore(f,P['gin'][0]-8,P['gin'][1],b,.72*s0*e*(1-gl)) if gl<.97 else 0
    if ur>.03: f[:]=f*(1-.30*ur)+np.array([90,80,255],np.float32)*.30*ur
    return f
def mandalo(t):                  # l'amico che corre cosi': il passo lungo, senza fermarsi, e l'aeroplanino che parte
    x1=g('x1')-.12; q=t-x1; u=(t-parte())*CAD; b1=g('b1')-.12; a=b1-.60; b=b1+.32
    if t<parte()+.65: f=np.ascontiguousarray(confronto(t),dtype=np.float32)
    elif t<a: f=porto(strada(u,1)*1.52); scorre(f,strada(u,1)*1.52,TERRA,1,K); corri(f,u,1,430,TERRA,1.52,K,du=.044)
    else:                        # la camera si allontana: stesso runner, stesso passo, e arrivano gli strumenti del punto 2
        c=mo((t-a)/(b-a)); te=TERRA+(1085-TERRA)*c; u=u if t<b1 else cad2(t); f=porto(strada(u,1)*1.52); scorre(f,strada(u,1)*1.52,te,1,K); f2=porto(0); scorre(f2,(t-b1)*560+off2(),te,1,K,False); f=f*(1-c)+f2*c; v=mo((t-b1)/.32)
        if v>0: f=f*(1-v)+errore2(t,True)*v
        f=np.ascontiguousarray(f,dtype=np.float32); corri(f,u,1,430-65*c,te,1.52*(.98/1.52)**c,K,du=.044)
    if q<=0: return f
    s=el(q-.05); v=mo((q-.75)/.8); X,Y=790+v*520,860-v*420+24*math.sin(q*5); h=175*max(.05,s)
    if v>=1: return f
    alone(f,X,Y,150,V,.5); [linea(f,[(X-h-60-150*i,Y+50+34*i),(X-h-130-150*i,Y+66+36*i)],INK,8,.8-.2*i) for i in range(3) if X-h-130-150*i>640]; pp=np.array([(-1,.05),(1,-.9),(.25,1),(-.12,.28),(-1,.05)])*h+(X,Y); mm=np.zeros((HH,WW),np.uint8); cv2.fillPoly(mm,[np.round(pp*K).astype(np.int32)],255,cv2.LINE_AA); met(f,np.array([60,190,35],np.float32),mm/255.); linea(f,pp,BI,13); linea(f,[pp[3],pp[1]],BI,11); return f
def fase3(t): c1=g('c1')-.12; q=t-c1; return (cad2(t) if q<0 else cad2(c1)+q*30/26),mo((t-w('c1',1))/1.1)
def porto3(t): u,z=fase3(t); f=porto(strada(u,z)*1.34,True,((110,20,40),.45),.12); scia(f,t); return f
def runner3(f,t):                # i chilometri salgono di colpo; alla fine il runner corre fuori a destra e lascia il posto al grafico
    c2=g('c2')-.12; q=t-(g('c1')-.12); u,z=fase3(t); e=cl((t-c2+.22)/.62); v3=mo((t-g('c1')-.02)/.3); X=520+1150*e**2.2
    if X-HX*1.34*SG>1040: return f
    P=corri(f,u,z,X,TERRA,1.34,K,du=.044); z>.5 and dolore(f,*P['gin' if (u%1)<.45 else 'gin2'],math.exp(-((u*2)%1)*3),.55*(1-e))
    km=10+z*11; b=1+.12*z*abs(math.sin(q*12)); a=v3*(1-mo((t-c2+.16)/.2)); a>.01 and testo(f,[(f'{km:.0f}',BI if z<.4 else RO),(' KM',BI)],770,535,112,a=a,sc=b); return f
def zoom3(): return T['b4'][1]-.34,g('c1')+.62        # dal punto 2 al punto 3: quando comincia e quando finisce lo zoom
def ponte3(t):                   # la camera si avvicina piano allo stesso runner, che non smette di correre; gli strumenti del punto 2 sfumano (Davide: niente stacco)
    a,b=zoom3(); c=mo((t-a)/(b-a)); c1=g('c1')-.12; te=1085+(TERRA-1085)*c; X=365+155*c; sc=.98*(1.34/.98)**c; b1=g('b1')-.12; u,z=fase3(t)
    f=porto(0); scorre(f,(t-b1)*560+off2(),te,1,K,False); f=f*(1-c)+porto3(t)*c; v=mo((t-a)/.34)
    if v<1 and t<c1: f=errore2(t,True)*(1-v)+f*v
    f=np.ascontiguousarray(f,dtype=np.float32); corri(f,u,z,X,te,sc,K,du=.044)
    k=mo((t-g('c1')-.02)/.3); k>.01 and testo(f,[('10',BI),(' KM',BI)],770,535,112,a=k); return f
def scena(t,graf=False):
    if zoom3()[0]<=t<zoom3()[1]: return ponte3(t)
    a1,a2,a3,b1,b2,c1,c2,f1=[g(k)-.12 for k in ('a1','a2','a3','b1','b2','c1','c2','f1')]; s1=g('s1')-.12; fine=T['f1'][1]
    if t<s1: return apertura(t)
    if t<a1:       # tre errori
        f=corsa(t)
        for i in range(3):
            e=t-w('s1',3+i)
            if e>0: x=250+290*i; s=el(e); alone(f,x,1700,110,RO,.5); pill(f,x,1700,176*s,176*s,RO,1,BI); testo(f,[(str(i+1),BI)],x,1694,118,sc=max(.1,s),bordo=0)
        return f
    if t<a2:       # passo lungo
        f=corsa(t); s=1-mo((t-a1)/.22)
        if s>0: [alone(f,250+290*i,1700,110,RO,.5*s) or pill(f,250+290*i,1700,176*s,176*s,RO,1,BI) or testo(f,[(str(i+1),BI)],250+290*i,1694,118,sc=max(.1,s),bordo=0) for i in range(3)]
        return f
    if t<verde(): return errore1(t)
    if t<g('x1')-.12: return confronto(t)
    if t<b1+.32: return mandalo(t)
    if t<c1: return errore2(t)
    if t<c2:       # i chilometri salgono di colpo
        return runner3(porto3(t),t)
    if t<f1 or graf:       # dieci per cento
        q=t-c2; u_=.1+q*30/26; f=porto(strada(u_,0)*1.35,True,((120,30,30),.55),.35); v=mo(q/.45); f=porto3(t)*(1-v)+f*v if v<1 else f; fondo=f.copy(); ag=mo((t-f1+.16)/.30); ae=mo((q-.10)/.3); base=1500; h1=520*ez((q-.18)/.45); e=ez((t-w('c2',3))/.4); X1,X2=330,750
        for X,h,c in ((X1,h1,(150,146,146)),(X2,h1*1.0*e,(150,146,146))): h>4 and met(f,np.array(c),((np.abs(xx-X)<130)&(yy<base)&(yy>base-h))*.92)
        if e>0: met(f,np.array(V),((np.abs(xx-X2)<130)&(yy<base-h1*e)&(yy>base-h1*e-90*e))*1.); alone(f,X2,base-565,130,V,.5*e); s=el(t-w('c2',3)); testo(f,[('+10%',V)],X2,base-740,150,sc=max(.1,s))
        linea(f,[(540-410*ae,base),(540+410*ae,base)],INK,6,ae,False); testo(f,[('10 KM',(255,255,255))],X1,base-h1/2,74,bordo=0,a=mo((q-.35)/.25)); e>.5 and testo(f,[('11 KM',(255,255,255))],X2,base-h1/2,74,bordo=0)
        testo(f,[('LA PIÙ LUNGA',BI)],X1,base+48,42,a=ae); testo(f,[('DEL MESE',BI)],X1,base+98,42,a=ae); testo(f,[('LA PROSSIMA,',V)],X2,base+48,42,a=e); testo(f,[('AL MASSIMO',V)],X2,base+98,42,a=e); testo(f,[('Frandsen 2025, 5.205 runner',(255,255,255))],540,base+165,30,bordo=4,a=ae); return runner3(f,t) if q<.42 else f*(1-ag)+fondo*ag if ag>0 else f
    tp=f1          # chiusura: solo il runner a mezzo busto
    f=scena_pollice(t-tp,fine-.30-tp,WW,HH,t); e=t-fine-.08
    if e>0: s=el(e); k=520/LG.shape[1]; spr(f,LG,LG.shape[1]/2,LG.shape[0]/2,540,1270,k*max(.05,s)); b=1+.03*math.sin(e*8); alone(f,540,1450,240,V,.4); pill(f,540,1450,860*s*b,170*s*b,(60,215,40),1,BI); testo(f,[('COMMENTA BETA',BI)],540,1444,78,sc=max(.1,s*b),bordo=0); a=mo((t-w('f2',2)+.05)/.2); testo(f,[('PER AVERE L’APP',BI)],540,1592,50,a=a,bordo=8)
    return f
C=dict(h1='TI SPIEGO *PERCHÉ*@3|TI FANNO *MALE*@3|LE *GINOCCHIA*@2|DOPO LA *CORSA*@3',s1='SPESSO È PER@3|QUESTI *TRE ERRORI*@3',a1='L’*OVERSTRIDING*@2|CIOÈ IL *PASSO*@3|*TROPPO LUNGO*@2',x1='*MANDALO*@1|AL TUO *AMICO*@3|CHE CORRE *COSÌ*@3',a2='IL PIEDE *CADE*@3|*LONTANO* DAL CORPO@3|E IL *GINOCCHIO*@3|*FRENA*@1',a3='*ACCORCIA* IL PASSO@3|E APPOGGIA@2|SOTTO AL *BARICENTRO*@3|COSÌ *FRENI MENO*@3|E IL *GINOCCHIO*@3|*LAVORA MEGLIO*@2',b1='*POCHI PASSI*@3|*AL MINUTO*@2',b2='IL PIEDE RESTA@3|*PIÙ TEMPO* A TERRA@4|E IL *GINOCCHIO*@3|SI *CARICA* DI PIÙ@4',b3='ALLA STESSA *VELOCITÀ*@3|*AUMENTA* LA FREQUENZA@3|PASSI *PIÙ CORTI*@3|CONTATTO *PIÙ BREVE*@3|*MENO CARICO*@2',b4='CERCA DI *MANTENERE*@3|UNA *CADENZA*@2|DI *ALMENO 180*@3|*PASSI* AL MINUTO@3',c1='*TROPPI CHILOMETRI*@3|*DI COLPO*@2',c2='AL *MASSIMO*@2|IL *10% IN PIÙ*@6|DELLA CORSA@2|*PIÙ LUNGA* DEL MESE@4',f1='*MYONO* TI AVVISA@3|QUANDO STAI ESAGERANDO@3')
CA=[]
for k,s in C.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA.sort(key=lambda c:c[0]); CA[0][0]=-1; NUM=dict(a='1',b='2',c='3')
CIANO,CIAF,MAGE=(254,205,57),(236,214,170),(159,0,255)
def barrette(f,t):               # i tre punti, come le barrette dell'esecuzione nell'app: quella attuale piu' larga e si riempie di ciano, le passate ciano, quelle che mancano magenta (Davide)
    P=[g(k)-.12 for k in('a1','b1','c1','f1')]
    if not P[0]<=t<P[3]: return
    L,A,G,Hb,Y=165,290,22,24,240; a=mo((t-P[0])/.25); n=max(i for i in range(3) if t>=P[i]); q=mo((t-P[n])/.32) if n else 1.; l=[L]*3; l[n]=L+(A-L)*q
    if n: l[n-1]=A-(A-L)*q
    x=90                        # in riga con il logo, che finisce a 990: margini uguali
    for i in range(3):
        c=CIANO if i<n else MAGE if i>n else tuple(MAGE[j]*(1-q)+CIAF[j]*q for j in range(3)); pill(f,x+l[i]/2,Y,l[i],Hb,c,a)
        if i==n: v=max(Hb,l[i]*cl((t-P[n])/(P[n+1]-P[n]-.1))); pill(f,x+v/2,Y,v,Hb,CIANO,a*q)
        x+=l[i]+G
def frame(t):
    global NOTTE; NOTTE=t>=g('f1')-.12
    f=scena(t); fine=T['f1'][1]; w_=(t-g('f1')+.12)/.45
    if 0<=w_<1:
        NOTTE=False; gr_=scena(t,True); NOTTE=True; w_=cl((w_-.12)/.88); f=np.ascontiguousarray(gr_*(1-mo(w_))+f*mo(w_),dtype=np.float32)
    j=max(i for i,c in enumerate(CA) if c[0]-.06<=t); c0,s,k=CA[j]
    if t<fine-.28:
        ac=RO if k in('h1','x1','a1','a2','b1','b2','c1','s1') else V; ac=(95,85,255) if ac==RO else ac; parti=[(p,ac if i%2 else BI) for i,p in enumerate(s.split('*')) if p]; n=104; L=sum(font(n).getlength(p) for p,_ in parti)/K; ap=k in('h1','f1'); n=min(n,n*(800 if ap else 940)/L); e=t-c0+.06; cx_,cy_=(485,1500) if ap else (540,345)
        if k!='f1' and t>=g('f1')-.12: return np.clip(f,0,255).astype(np.uint8)
        testo(f,parti,cx_,cy_,n,a=cl(e*12+.2)*(1-mo((t-g('s1')+.34)/.16) if k=='h1' else 1),sc=1 if j==0 else .86+.14*ez(e*7),bordo=11)
        barrette(f,t)
        spr(f,LG,LG.shape[1],LG.shape[0]/2,990,240,150/LG.shape[1])
    return np.clip(f,0,255).astype(np.uint8)
if __name__=='__main__':
    if OUT.endswith('.png'): cv2.imwrite(OUT,np.hstack([np.vstack([frame(float(t)) for t in c.split(',')]) for c in sys.argv[6].split('/')])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r',str(30//PS),'-i','-','-c:v','libx264','-preset','veryfast','-crf','12',OUT],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(frame(n/30).tobytes())
    p.stdin.close(); p.wait()
