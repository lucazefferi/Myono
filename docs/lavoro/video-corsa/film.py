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
from pollice import scena_pollice
TERRA=1560; FOM=cv2.blur(FO,(61,1)); ANG=np.arctan2(yy-1050,xx-540); RAG=np.sqrt((xx-540)**2+(yy-1050)**2)
MAG=(170,30,255); VIO=(255,45,120); ARA=(20,140,255); GIA=(30,225,255); CIA=(255,215,30); BLU=(255,90,20); TEA=(170,215,20); VES=(60,190,20)
NEU=(np.array([238,238,239],np.float32)-26*np.clip(np.sqrt((xx-540)**2+((yy-900)*.62)**2)/1000,0,1)[...,None]**1.7).astype(np.float32)
def raggi(t,*a,**k): return NEU.copy()
def porto(sx,*a,**k):   # studio neutro: a terra solo righe chiare che scorrono, per il senso della corsa
    f=NEU.copy(); y=np.clip((yy-(TERRA-40))/400,0,1); p=1+y*1.6; u=((xx-540)/p+sx/1.6)%300; m=np.clip(1-np.abs(u-4)*p*.3,0,1)*np.clip((yy-TERRA+40)/60,0,1)*.20; met(f,np.array([120,120,122]),m); return f
def omb(f,x,y,l=230,forza=False):
    if not forza: return      # la clip ha gia' la sua ombra
    q=fin_(x-3*l,y-60,x+3*l,y+72); met(f[q],np.zeros(3),np.exp(-(((xx[q]-x)/l)**2+((yy[q]-y-6)/20)**2))*.55)
def polvere(*a): pass
def scia(f,t,y0=560,y1=1500):
    r=np.random.default_rng(8)
    for i in range(16):
        y=r.uniform(y0,y1); l=r.uniform(140,460); x=(r.uniform(0,1700)-t*r.uniform(1900,3400))%1900-480; cv2.line(f,(int(x*K),int(y*K)),(int((x+l)*K),int(y*K)),(178,178,180),max(1,int(r.uniform(2,5)*K)),cv2.LINE_AA)
def dolore(f,X,Y,b,s=1):
    alone(f,X,Y,95*s,RO,1.1+.8*b); cerchio(f,X,Y,(70+12*b)*s,BI,9*s,.9); b>.03 and cerchio(f,X,Y,(80+330*(1-b))*s,RO,12*s,b*1.2)
    for i in range(8): an=i*math.pi/4+.3; r0,r1=(105+20*b)*s,(150+75*b)*s; linea(f,[(X+math.cos(an)*r0,Y+math.sin(an)*r0),(X+math.cos(an+.07)*(r0+r1)/2,Y+math.sin(an+.07)*(r0+r1)/2),(X+math.cos(an)*r1,Y+math.sin(an)*r1)],RO,10*s,.4+.6*b)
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
def fase1(t):                    # corre, arriva all'appoggio sulla parola, resta li' quasi fermo; poi un altro giro corretto
    a2=g('a2')-.12; a3=g('a3')-.12; v1=w('a2',3)
    if t<v1: r_=v1-t; return 1-CAD*r_*r_/(r_+.10)
    if t<a3: return 1+.02*(t-v1)/(a3-v1)
    if t<a3+.95: return 1.02+1.035*mo((t-a3)/.95)
    return 2.055+.02*(t-a3-.95)
def errore1(t):                  # una figura grande: dove cade il piede, e cosa fa lo stinco
    a2=g('a2')-.12; a3=g('a3')-.12; v1=w('a2',3); v2=w('a2',8); v3=w('a2',9); u=fase1(t); du=max(0,fase1(t+1/60)-fase1(t-1/60)); z=mo((t-a2)/.45); sc=1.5-.17*z; x=520-75*z; te=1560-150*z; m=1-mo((t-a3-.1)/.7); ok=t>a3+.9
    f=porto(strada(u,m)*sc); scia(f,t) if t<v1-.3 or a3+.1<t<a3+.8 else None; s0=sc*1.1; av=ez((t-v1+.35)/.35); fermo=(v1-.05<t<a3+.05) or ok; c=V if ok else RO
    zona(f,x,te,s0,av); P=corri(f,u,m,x,te,sc,K,du=du)
    if av>0: tratt(f,x,P['anca'][1]+10,P['anca'][1]+10+(te-P['anca'][1])*av)
    t1=v1 if not ok else a3+.95; t2=v2 if not ok else a3+1.05
    if fermo:
        xf=(P['tac'][0]+P['pun'][0])/2; quota(f,x,xf,te+72,c,ez((t-t1)/.3)); s=el(t-t1); s>0 and testo(f,[('LONTANO' if not ok else 'SOTTO DI TE',c)],max(x+60,(x+xf)/2),te+138,66,sc=max(.1,s))
        gambainfo(f,P,x,te,sc,c,ez((t-t2)/.3))
        if not ok and t>v2: dolore(f,P['gin'][0]-8,P['gin'][1],math.exp(-((t-v2)%.7)*4),.62); s=el(t-v2); testo(f,[('GINOCCHIO',RO)],862,P['gin'][1]-44,44,sc=max(.1,s)); testo(f,[('QUASI DRITTO',RO)],862,P['gin'][1]+8,44,sc=max(.1,s))
    if t>v3-.08 and not (t>a3+.05 and not ok):   # misuratore della frenata
        e=ez((t-v3+.08)/.3); v=.92*e if not ok else .92-.60*mo((t-a3-.9)/.4); testo(f,[('FRENATA',INK)],210,te+230,50,a=e); barra(f,360,te+232,560,v,RO if v>.6 else (0,150,240) if v>.42 else V,44)
    return f
def confronto(t):                # le due figure ferme all'appoggio, stesso istante; poi ripartono
    t0=w('a3',4)-.06; fin=g('b1')-.12-.62; q=t-t0; e=ez(q/.3); L=.92; TE=1300; k=max(0,t-fin); u=.02+.012*min(q,2)+k*CAD; me=WW//2; F_=[]
    for x,m,c,lab in ((250,1,RO,'SBAGLIATA'),(790,0,V,'CORRETTA')):
        f=porto(strada(u,m)*L); sh=int((TERRA-TE)*K); f=np.vstack([f[sh:],np.repeat(f[-1:],sh,0)]); zona(f,x,TE,L*1.1,1); P=corri(f,u+(0 if m or k>0 else .05),m,x,TE,L,K,du=.001 if k==0 else 1); X=x+20
        if k==0: tratt(f,x,P['anca'][1]+10,TE); xf=(P['tac'][0]+P['pun'][0])/2; quota(f,x,xf,TE+62,c,e); gambainfo(f,P,x,TE,L,c,e)
        testo(f,[('PIEDE LONTANO' if m else 'PIEDE SOTTO',c)],X,TE+130,50); s=el(q-.05); pill(f,X,572,440*s,94*s,RO if m else (60,205,40),1,BI); testo(f,[(lab,BI)],X,569,58,sc=max(.1,s),bordo=0); testo(f,[('FRENATA',INK)],X,TE+212,42); barra(f,X-190,TE+262,380,(.92 if m else .32)*e,c,40); segno(f,X,TE+350,40,not m,q-.25); F_.append(f)
    f=F_[0]; f[:,me:]=F_[1][:,me:]; f=f.copy(); f[:,me-max(1,int(4*K)):me+max(1,int(4*K))]=160; return f
def cad2(t):                     # fase della corsa nel punto 2: lenta e lunga, poi fitta e corta
    b1=g('b1')-.12; k=w('b3',3); return .12+(t-b1)*24/26 if t<k else .12+(k-b1)*24/26+(t-k)*31/26
def errore2(t):                  # stessa velocita': impronte a terra, e tre misuratori che cambiano sulle parole
    b1,b2,b3=[g(k)-.12 for k in ('b1','b2','b3')]; k1=w('b3',3); k2=w('b3',6); k3=w('b3',9); k4=w('b3',12); m=1-mo((t-k1)/.7); u=cad2(t); sc=.82; te=1010; X=400
    f=porto(0); vel=560; pos=(t-b1)*vel    # la velocita' e' la stessa prima e dopo
    met(f,np.array([176,176,178]),np.clip(1-np.abs(yy-te-9)/3,0,1)*.9)
    n0=0                          # un'impronta ogni appoggio: mezzo giro
    for h in range(0,80):
        uh=h*.5; tk=b1+(uh-.12)*26/24; kf=cad2(k1)
        if uh>kf: tk=k1+(uh-kf)*26/31
        d=X+70*(.75+.25*m)-(t-tk)*vel
        if -60<d<1140 and tk<t+.02: c=RO if tk<k1 else V; pill(f,d,te+34,78,20,c); pill(f,d-26,te+34,30,26,c)
        if -60<d<1500 and tk>=t+.02 and tk<t+1.6: pill(f,d,te+34,78,20,GR); pill(f,d-26,te+34,30,26,GR)
    corri(f,u,m,X,te,sc,K)
    batt=(u*2)%1; b=math.exp(-batt*5); c=RO if m>.5 else V; b4=g('b4')-.12; k5=w('b4',7); num=160+16*mo((t-k1)/.8)+4*mo((t-k5+.35)/.4); s=1+.05*b
    pill(f,835,640,340*s,250*s,BI,1,c); testo(f,[(f'{num:.0f}',INK)],835,610,130,sc=s,bordo=0); testo(f,[('PASSI AL MINUTO',INK)],835,708,28,bordo=0)
    cc=mo((t-k1)/.35); cc>0 and t<b4 and testo(f,[('+10%',VT)],835,815,80,sc=max(.1,el(t-k1)))
    if t>=b4:                    # contagiri: si sale fino ai 180
        q=t-b4; e=ez(q/.4); cx,cy,R=540,1560,340; an=lambda v:math.pi*(1-(v-140)/60); pt=lambda v,r:(cx+r*math.cos(an(v)),cy-r*math.sin(an(v)))
        linea(f,[pt(v,R) for v in np.linspace(140,140+60*e,60)],GR,62,1,False)
        if e>.95: linea(f,[pt(v,R) for v in np.linspace(180,200,24)],V,62,1,False)
        for v in (140,160,180,200): gr=v==180; testo(f,[(str(v),VT if gr else INK)],*pt(v,R+(92 if gr else 74)),66 if gr else 40,a=e,sc=1+.3*math.exp(-max(0,t-k5)*5)*(gr and t>k5))
        v=140+20*mo(q/.45)+16*mo((q-.35)/.5)+4*mo((t-k5+.35)/.4)+1.2*math.sin(t*9)*(.3+.7*math.exp(-max(0,t-k5)*3)); c=V if t>k5-.05 else RO
        linea(f,[(cx,cy),pt(v,R-52)],INK,20,1,False); pill(f,cx,cy,76,76,INK); pill(f,cx,cy,34,34,c); return f
    righe=((b1+.35,k1,.78,.858,'FREQUENZA','BASSA','PIÙ ALTA'),(w('b2',3),k3,.92,.80,'TEMPO A TERRA','LUNGO','PIÙ BREVE'),(w('b2',9),k4,.92,.791,'CARICO SUL GINOCCHIO','ALTO','-14%'))
    for i,(ta,tb,v0,v1,lab,p0,p1) in enumerate(righe):
        y=1165+165*i; e=ez((t-ta)/.35); z=mo((t-tb)/.5)
        if e<=0: continue
        v=(v0+(v1-v0)*z)*e; c=V if z>.5 else RO; fo=font(44); lw=fo.getlength(lab)/K; testo(f,[(lab,INK)],90+lw/2,y,44,a=e); r=p1 if z>.5 else p0; rw=font(50).getlength(r)/K; pu=1+.22*math.exp(-max(0,t-tb)*6)*(t>tb); testo(f,[(r,c)],975-rw/2,y,50,a=e,sc=pu); barra(f,85,y+62,890,v0*e,(185,180,250),44) if z>0 and v1<v0 else None; l_=890*v; (z>0 and v1<v0) or barra(f,85,y+62,890,v,c,44); z>0 and v1<v0 and pill(f,85+l_/2,y+62,l_,44,c)
    e=mo((t-b3)/.4); e>0 and t<b4 and testo(f,[('STESSA VELOCITÀ',INK)],835,895,38,a=e)
    testo(f,[('Lenhart 2014, 30 runner: carico di picco sulla rotula',INK)],540,1655,27,bordo=4,a=mo((t-k4)/.3)); return f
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
        q=t-s1; u=.2+q*30/26; f=porto(strada(u,1)*1.42); scia(f,t); omb(f,540,TERRA-10); polvere(f,u,1,540,TERRA-10,1.42); corri(f,u,1,540,TERRA-10,1.42,K,du=.044)
        for i in range(3):
            e=t-w('s1',3+i)
            if e>0: x=250+290*i; s=el(e); alone(f,x,1700,110,RO,.5); pill(f,x,1700,176*s,176*s,RO,1,BI); testo(f,[(str(i+1),BI)],x,1694,118,sc=max(.1,s),bordo=0)
        return f
    if t<a2:       # passo lungo
        u=fase1(a2)+(t-a2)*CAD; f=porto(strada(u,1)*1.5); scia(f,t); corri(f,u,1,520,TERRA,1.5,K); return f
    if t<w('a3',4)-.06: return errore1(t)
    if t<b1: return confronto(t)
    if t<m1: return errore2(t)
    if t<c1:       # mandalo
        q=t-m1; u=.1+q*30/26; f=porto(strada(u,0)*1.35); scia(f,t); omb(f,430,TERRA); polvere(f,u,0,430,TERRA,1.35); corri(f,u,0,430,TERRA,1.35,K,du=.044); s=el(q-.05); v=mo((q-1.0)/.8); X,Y=760+v*520,900-v*420+24*math.sin(q*5); h=190*max(.05,s)
        alone(f,X,Y,150,V,.5); [linea(f,[(X-h-60-150*i,Y+50+34*i),(X-h-130-150*i,Y+66+36*i)],INK,8,.8-.2*i) for i in range(3) if X-h-130-150*i>620]; pp=np.array([(-1,.05),(1,-.9),(.25,1),(-.12,.28),(-1,.05)])*h+(X,Y); mm=np.zeros((HH,WW),np.uint8); cv2.fillPoly(mm,[np.round(pp*K).astype(np.int32)],255,cv2.LINE_AA); met(f,np.array([60,190,35],np.float32),mm/255.); linea(f,pp,BI,13); linea(f,[pp[3],pp[1]],BI,11); return f
    if t<c2:       # i chilometri salgono di colpo
        q=t-c1; u=.3+q*30/26; z=mo((t-w('c1',1))/1.1); m=z; f=porto(strada(u,m)*1.34,True,((110,20,40),.45),.12); scia(f,t); omb(f,520,TERRA); polvere(f,u,m,520,TERRA,1.34); P=corri(f,u,m,520,TERRA,1.34,K,du=.044); z>.5 and dolore(f,*P['gin' if (u%1)<.45 else 'gin2'],math.exp(-((u*2)%1)*3),.55)
        km=10+z*11; b=1+.12*z*abs(math.sin(q*12)); testo(f,[(f'{km:.0f}',BI if z<.4 else RO),(' KM',BI)],770,535,112,sc=b); return f
    if t<f1:       # dieci per cento
        q=t-c2; u_=.1+q*30/26; f=porto(strada(u_,0)*1.35,True,((120,30,30),.55),.35); base=1500; h1=520*ez(q/.4); e=ez((t-w('c2',3))/.4); X1,X2=330,750
        for X,h,c in ((X1,h1,(150,146,146)),(X2,h1*1.0*e,(150,146,146))): h>4 and met(f,np.array(c),((np.abs(xx-X)<130)&(yy<base)&(yy>base-h))*.92)
        if e>0: met(f,np.array(V),((np.abs(xx-X2)<130)&(yy<base-h1*e)&(yy>base-h1*e-90*e))*1.); alone(f,X2,base-565,130,V,.5*e); s=el(t-w('c2',3)); testo(f,[('+10%',V)],X2,base-740,150,sc=max(.1,s))
        linea(f,[(130,base),(950,base)],INK,6,1,False); testo(f,[('10 KM',(255,255,255))],X1,base-h1/2,74,bordo=0,a=cl(q*3)); e>.5 and testo(f,[('11 KM',(255,255,255))],X2,base-h1/2,74,bordo=0)
        testo(f,[('LA PIÙ LUNGA',BI)],X1,base+48,42); testo(f,[('DEL MESE',BI)],X1,base+98,42); testo(f,[('LA PROSSIMA,',V)],X2,base+48,42,a=e); testo(f,[('AL MASSIMO',V)],X2,base+98,42,a=e); testo(f,[('Frandsen 2025, 5.205 runner',(255,255,255))],540,base+165,30,bordo=4); return f
    tp=w('f1',3)-.08
    if t>=tp:
        f=scena_pollice(t-tp,fine-.30-tp,WW,HH,t); e=t-fine-.08
        if e>0: s=el(e); k=520/LG.shape[1]; spr(f,LG,LG.shape[1]/2,LG.shape[0]/2,540,1270,k*max(.05,s)); b=1+.03*math.sin(e*8); alone(f,540,1450,240,V,.4); pill(f,540,1450,860*s*b,170*s*b,(60,215,40),1,BI); testo(f,[('COMMENTA BETA',BI)],540,1444,78,sc=max(.1,s*b),bordo=0)
        return f
    q=t-f1; e=-1; z=mo(q/2.2)     # chiusura: dal volto alla strada verde che si accende
    f,to=quadro('fine',WW,HH,390+175*z,790+190*z,560+530*z,px=-46*(1-z)+14,py=20*z,resp=math.sin(t*2.6)); k=WW/(560+530*z); vi=[(235,1745),(420,1640),(560,1560),(720,1420),(875,1265),(862,1120),(850,1000),(880,900),(840,820),(902,745),(830,690),(815,660)]
    L=np.r_[0,np.cumsum(np.hypot(*np.diff(np.array(vi),axis=0).T))]; acc=mo((t-f1)/1.0); f*=.80
    for o in np.linspace(0,1,46):
        x,y=np.interp(o*L[-1],L,[p[0] for p in vi]),np.interp(o*L[-1],L,[p[1] for p in vi]); pe=(1-o*.82); on=cl((acc*1.1-o)*8); onda=math.exp(-(((o-(t*.75)%1.15)/.07)**2)); luce(f,*to(x,y),58*pe*k,(40,255,70),(.10+.42*onda)*on)
    for x,y,p in ((620,760,1),(560,860,2),(600,680,3)): luce(f,*to(x,y),80*k,(30,20,255),.22*max(0,math.sin(t*7+p*2)*math.sin(t*11.3+p))*(1-.6*acc))
    scintille(f,to,t,[(235,1690),(470,1540),(870,1270)],(70,255,100),42); neve(f,t,K); f*=(1-.42*np.clip((np.sqrt((xx-540)**2+((yy-960)*.62)**2)-430)/520,0,1)**1.4)[...,None]
    if e>0:
        f*=1-.50*ez(e/.3); s=el(e); k=620/LG.shape[1]; spr(f,LG,LG.shape[1]/2,LG.shape[0]/2,540,800,k*max(.05,s)); b=1+.03*math.sin(e*8); alone(f,540,1180,240,V,.4); pill(f,540,1180,860*s*b,170*s*b,(60,215,40),1,BI); testo(f,[('COMMENTA BETA',BI)],540,1174,78,sc=max(.1,s*b),bordo=0)
    return f
C=dict(h1='*GINOCCHIA KO*@8',h2='ECCO *PERCHÉ*@2',s1='SPESSO C’ENTRA@2|*UNO* DI QUESTI@3|*TRE ERRORI*@2',a1='IL *PASSO*@3|*TROPPO LUNGO*@2',a2='IL PIEDE *CADE*@3|*LONTANO* DAL CORPO@3|E IL *GINOCCHIO*@3|*FRENA*@1',a3='*ACCORCIA* IL PASSO@3|E APPOGGIA@2|PIÙ *SOTTO DI TE*@4',b1='*POCHI PASSI*@3|*AL MINUTO*@2',b2='IL PIEDE RESTA@3|*PIÙ TEMPO* A TERRA@4|E IL *GINOCCHIO*@3|SI *CARICA* DI PIÙ@4',b3='ALLA STESSA *VELOCITÀ*@3|*AUMENTA* LA FREQUENZA@3|PASSI *PIÙ CORTI*@3|CONTATTO *PIÙ BREVE*@3|*MENO CARICO*@2',b4='CERCA DI *MANTENERE*@3|UNA *CADENZA*@2|DI *ALMENO 180*@3|*PASSI* AL MINUTO@3',m1='*MANDALO*@1|A CHI CORRE@3|A *PASSI LUNGHI*@3',c1='*TROPPI CHILOMETRI*@3|*DI COLPO*@2',c2='AL *MASSIMO*@2|IL *10% IN PIÙ*@6|DELLA CORSA@2|*PIÙ LUNGA* DEL MESE@4',f1='*MYONO* TI AVVISA@3|QUANDO È IL CASO@4|DI ANDARE *PIÙ PIANO*@4')
CA=[]
for k,s in C.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA[0][0]=-1; NUM=dict(a='1',b='2',c='3')
def frame(t):
    global NOTTE; NOTTE=t<g('s1')-.12 or t>=g('f1')-.12
    f=scena(t); fine=T['f1'][1]; j=max(i for i,c in enumerate(CA) if c[0]-.06<=t); c0,s,k=CA[j]
    if t<fine-.28:
        ac=RO if k in('h1','a1','a2','b1','b2','c1','s1') else V; ac=(95,85,255) if ac==RO else ac; parti=[(p,ac if i%2 else BI) for i,p in enumerate(s.split('*')) if p]; n=104; L=sum(font(n).getlength(p) for p,_ in parti)/K; ap=k in('h1','h2') or(k=='f1' and t>=w('f1',3)-.08); n=min(n,n*(800 if ap else 940)/L); e=t-c0+.06; cx_,cy_=(485,1500) if ap else (540,345)
        testo(f,parti,cx_,cy_,n,a=cl(e*12+.2),sc=1 if j==0 else .86+.14*ez(e*7),bordo=11)
        if j==0: testo(f,[('DOPO LA CORSA?',BI)],cx_,cy_+105,74,bordo=10)
        if k[0] in NUM and k!='a3': pill(f,108,475,92,92,RO,1,BI); testo(f,[(NUM[k[0]],BI)],108,472,62,bordo=0)
        spr(f,LG,LG.shape[1],LG.shape[0]/2,990,240,150/LG.shape[1])
    return np.clip(f,0,255).astype(np.uint8)
if __name__=='__main__':
    if OUT.endswith('.png'): cv2.imwrite(OUT,np.hstack([np.vstack([frame(float(t)) for t in c.split(',')]) for c in sys.argv[6].split('/')])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r',str(30//PS),'-i','-','-c:v','libx264','-preset','veryfast','-crf','12',OUT],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(frame(n/30).tobytes())
    p.stdin.close(); p.wait()
