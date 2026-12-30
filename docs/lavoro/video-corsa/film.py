# Reel corsa «ginocchia»: film.py da a passo scala uscita   (disegno in 1080x1920, scala .5 = anteprima)
import sys,json,math,subprocess,cv2,numpy as np
from PIL import Image,ImageDraw,ImageFont
J=json.load(open('tempi.json')); T,W,F=J['T'],J['W'],J['FINE']; g=lambda k:T[k][0]; w=lambda k,i:W[k][i]
DA,A,PS,K,OUT=int(sys.argv[1]),int(sys.argv[2]),int(sys.argv[3]),float(sys.argv[4]),sys.argv[5]; WW,HH=int(1080*K),int(1920*K)
R='/tmp/claude-0/s/063697067104/scratchpad/ramo/docs/lavoro/video-corsa/reference/'
V=(70,255,60); RO=(70,60,255); BI=(255,255,255); GI=(40,235,215)      # BGR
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
def alone(f,x,y,r,c,a): f[:]=np.clip(f+np.exp(-((xx-x)**2+(yy-y)**2)/(2*r*r))[...,None]*np.array(c,np.float32)*a,0,255)
def scuro(f,a,y0=None,y1=None): f*=(1-a) if y0 is None else 1-a*np.clip((yy-y0)/(y1-y0),0,1)[...,None]
def linea(f,pts,c,sp,a=1,neon=True):
    if a<=0: return
    m=np.zeros((HH,WW),np.uint8); cv2.polylines(m,[np.round(np.array(pts)*K*16).astype(np.int32)],False,255,max(1,round(sp*K)),cv2.LINE_AA,4); q=m.astype(np.float32)/255
    if neon: met(f,np.array(c),cv2.GaussianBlur(q,(0,0),sp*K*1.6)*a*.8)
    met(f,np.array(c,np.float32)*(.45 if neon else 1)+(140 if neon else 0),q*a) if neon else met(f,np.array(c),q*a)
def cerchio(f,x,y,r,c,sp,a=1): linea(f,[(x+r*math.cos(i*math.pi/30),y+r*math.sin(i*math.pi/30)) for i in range(61)],c,sp,a)
FT={}
def font(n):
    n=max(6,round(n*K))
    if n not in FT: FT[n]=ImageFont.truetype('jost900.ttf',n)
    return FT[n]
def testo(f,parti,x,y,n,a=1,sc=1,bordo=9,anc='m'):   # parti: [(testo,colore)]
    parti=[(t,tuple(int(v) for v in c)) for t,c in parti]; n*=sc; fo=font(n); lar=sum(fo.getlength(t) for t,_ in parti); h=int(n*K*1.7)+20; m=int(lar)+60; im=Image.new('RGBA',(m,h),(12,8,20,0)); d=ImageDraw.Draw(im); q=30
    for t,c in parti: d.text((q,h/2),t,font=fo,fill=(c[2],c[1],c[0],255),anchor='lm',stroke_width=round(bordo*K*sc),stroke_fill=(12,8,20,255)); q+=fo.getlength(t)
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
TERRA=1560; CIC=[6,1,5,4,3]
def porto(sx):
    f=np.zeros((HH,WW,3),np.float32); s=1.19*K; L=FO.shape[1]/3*1.0; x0=(sx*.45)%(940*1.19); M=np.array([[s,0,-x0*K],[0,s,(TERRA-150)*K-1345*s]],np.float32); f[:]=cv2.warpAffine(FO,M,(WW,HH),flags=cv2.INTER_AREA if s<.7 else cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE)
    y=np.clip((yy-(TERRA-150))/510,0,1); st=(yy>=TERRA-150)[...,None]; col=np.array([78,88,120])*(1-y[...,None]*.55); p=1+y*2.2; u=((xx-540)/p+sx/1.6)%330; v=np.minimum(np.abs(u-3),9)/9; col=col*(.72+.28*np.clip(v,0,1))[...,None]
    for q in (0.0,.16,.42,.8): col=col*(1-.35*np.exp(-((y-q)/.006)**2))[...,None]
    f=np.where(st,col,f).astype(np.float32); return f
def runner(f,q,i,x=540,sc=1.5,al=1,ombra=True):
    if ombra: met(f,np.zeros(3),np.exp(-(((xx-x)/230)**2+((yy-TERRA-4)/22)**2))*.55*al)
    spr(f,f'{q}{i}',320,726,x,TERRA,sc,al=al)
P0=lambda cx,cy,x=540,sc=1.5:(x+(cx-320)*sc,TERRA+(cy-726)*sc)
def scena(t):
    a1,a2,a3,b1,b2,m1,c1,c2,f1=[g(k)-.12 for k in ('a1','a2','a3','b1','b2','m1','c1','c2','f1')]; s1=g('s1')-.12; fine=T['f1'][1]
    if t<1.0:      # il piede sbatte a terra
        f=notte(RO if t>.2 else V,t); u=cl(t/.22)**2; im=t-.22; tr=math.exp(-im*7)*26*math.sin(im*70) if im>0 else 0; y=1330-(1-u)*270+tr; met(f,np.array([26,16,20]),(yy>1330+tr)*.85); sch=1-.10*math.exp(-im*9)*math.cos(im*30) if im>0 else 1
        if im>0:
            for i in range(3): e=im-.05*i; e>0 and linea(f,[(540+math.cos(h/20*math.pi)*e*1500,1335-math.sin(h/20*math.pi)*e*620) for h in range(21)],RO,10,cl(1-e*1.7))
            alone(f,360,1330,230,RO,1.5*math.exp(-im*3))
            r=np.random.default_rng(2)
            for i in range(16): an=r.uniform(.15,2.95); v=r.uniform(500,1500); X=430+math.cos(an)*v*im; Y=1330-math.sin(an)*v*im+1500*im*im; linea(f,[(X,Y),(X+14*math.cos(an),Y-14*math.sin(an))],(120,150,255),9,cl(1-im*1.4))
        spr(f,'gara',840,930,560,y,.80*(1+.05*t),rot=-13*(1-ez(im*5)) if im>0 else -13,sy=sch); return f
    if t<s1:       # il ginocchio si accende
        q=t-1.0; f=notte(RO,t,.5); b=max(math.exp(-((q-c)%9)*4) if q>=c else 0 for c in (0,.75,1.5)); z=1.52+.05*q+.02*b; X,Y=690+8*b*math.sin(t*60),965; spr(f,'ginocchio',665,650,X,Y,z)
        m=np.zeros((HH,WW,3),np.float32); alone(m,X+15,Y-10,185+45*b,RO,.75+.55*b); f[:]=np.clip(f+m,0,255); cerchio(f,X+15,Y-10,150+430*(1-b),RO,9,b*1.1 if b<.97 else 0); cerchio(f,X+15,Y-10,120+8*b,RO,8,.8)
        for i in range(8): an=i*math.pi/4+.3; r0,r1=215+40*b,290+110*b; linea(f,[(X+15+math.cos(an)*r0,Y-10+math.sin(an)*r0),(X+15+math.cos(an+.06)*(r0+r1)/2,Y-10+math.sin(an+.06)*(r0+r1)/2),(X+15+math.cos(an)*r1,Y-10+math.sin(an)*r1)],RO,9,.35+.65*b)
        return f
    if t<a1:       # tre errori
        q=t-s1; f=foto('due',576,860-10*q,1180-45*q); scuro(f,.28)
        for i in range(3):
            e=t-w('s1',3+i)
            if e>0: x=250+290*i; s=el(e); alone(f,x,1610,110,RO,.6); pill(f,x,1610,180*s,180*s,RO,1,BI); testo(f,[(str(i+1),BI)],x,1604,120,sc=max(.1,s),bordo=0)
        return f
    if t<a2:       # corre con il passo lungo
        q=t-a1; i=int(q/.11); f=porto(q*1000); runner(f,'lungo',CIC[i%5]); alone(f,540,1900,500,RO,.35); return f
    if t<a3+1.45:  # fermo immagine: lontano, poi sotto
        q=t-a2; e=mo((t-a3-.25)/.3); f=porto((a2-a1)*1000); scuro(f,.30); z=1+.06*mo(q/2); hx,_=P0(320,395); c=np.array(RO)*(1-e)+np.array(V)*e; c=tuple(float(v) for v in c)
        if e<1: runner(f,'lungo',6,al=1)
        if e>0:
            if e<1: h=f.copy(); h=porto((a2-a1)*1000); scuro(h,.30); runner(h,'corto',6); f=f*(1-e)+h*e
            else: runner(f,'corto',6)
        for j in range(int(22*ez(q/.5))): yv=P0(320,400)[1]+j*24; yv<TERRA+10 and linea(f,[(hx,yv),(hx,yv+12)],BI,7,.95,False)
        fx=P0(505 if e<.5 else 395,0)[0]; py=TERRA+62; l=ez((t-w('a2',3)+.1)/.35)
        if l>0: xa=hx; xb=hx+(fx-hx)*l; linea(f,[(xa,py),(xb,py)],c,14); linea(f,[(xb-26,py-24),(xb,py),(xb-26,py+24)],c,14); testo(f,[('TROPPO AVANTI' if e<.5 else 'SOTTO DI TE',c)],hx+110 if e<.5 else hx+70,py+82,58,sc=1)
        kn=t-w('a2',8)
        if kn>0 and e<1: X,Y=P0(425,512); b=.6+.4*math.sin(kn*13); alone(f,X,Y,70,RO,1.6*(1-e)*b); cerchio(f,X,Y,78+10*b,RO,8,1-e)
        if e>.5: segno(f,860,1000,80,True,t-w('a3',6))
        return f
    if t<b1:       # corre con il passo corto
        q=t-a3-1.45; i=int(q/.08); f=porto((a2-a1)*1000+q*760); runner(f,'corto',CIC[i%5]); alone(f,540,1900,500,V,.35); segno(f,860,1000,80,True,2); return f
    if t<b2:       # la scarpa da gara, tutti i giorni
        q=t-b1; f=notte(RO,t); spr(f,'gara',840,650,540+(1-ez(q/.35))*-900,1010+14*math.sin(q*5),.74,rot=-7+2*math.sin(q*3))
        X,Y=540+(820-840)*.74,1010+(812-650)*.74; k=t-w('b1',1)
        for i in range(7):
            e=t-w('b1',5)-i*.13; x=150+130*i; on=e>0; pill(f,x,1480,108,108,RO if on else (60,45,50),.95,BI if on else None); testo(f,[('LMMGVSD'[i],BI)],x,1477,62,sc=1+.25*math.exp(-e*8) if on else 1,bordo=0)
        testo(f,[('OGNI GIORNO',BI)],540,1370,54,a=cl((q-.3)*4)); return f
    if t<m1:       # confronto: gara e lenti
        q=t-b2; e=ez(q/.35); f=notte(V,t); spr(f,'gara',840,650,540+60*e,1010-330*e,.74-.30*e,rot=-7*(1-e),al=1); testo(f,[('GARA',BI)],150,690,58,a=e); segno(f,930,690,55,False,q-.25)
        k=t-w('b2',2); y=1210-(1-ez(k/.3))*0; bb=abs(math.sin(max(0,k-.3)*5.2))*math.exp(-max(0,k-.3)*.9)*110; u=ez(k/.35); sch=1-.10*(1-min(1,bb/40)) if k>.3 else 1
        if u>0:
            alone(f,560,1430,330,V,.7*u); linea(f,[(140,1500),(960,1500)],V,8,u); spr(f,'scarpa',900,1165,560+(1-u)*1100,1500-bb,.52,sy=sch); testo(f,[('LENTI',V)],540,1590,72,a=u); segno(f,930,1000,70,True,t-w('b2',6)+.05)
        return f
    if t<c1:       # mandalo
        q=t-m1; f=foto('due',576,860+20*mo(q/2),1100-60*mo(q/2)); scuro(f,.35); s=el(q-.05); v=mo((q-.9)/.9); X,Y=540+v*700,1130-v*650+10*math.sin(q*6); h=230*max(.05,s)*(1-.4*v)
        alone(f,X,Y,170,V,.7); pp=np.array([(-1,.05),(1,-.9),(.25,1),(-.12,.28),(-1,.05)])*h+(X,Y); m=np.zeros((HH,WW),np.uint8); cv2.fillPoly(m,[np.round(pp*K).astype(np.int32)],255,cv2.LINE_AA); met(f,np.array(V,np.float32)*.55,m/255*.75); linea(f,pp,V,13); linea(f,[pp[3],pp[1]],V,11); return f
    if t<c2:       # le due strade
        q=t-c1; u=mo(q/1.9); f=foto('vie',576+60*u,1024-120*u,1152-330*u); alone(f,560,900,260,RO,.25+.25*math.sin(q*9)); return f
    if t<f1:       # dieci per cento
        q=t-c2; f=foto('vie',636,904,822); scuro(f,.72); base=1500; h1=520*ez(q/.4); e=ez((t-w('c2',3))/.4); X1,X2=330,750
        for X,h,c in ((X1,h1,(225,215,215)),(X2,h1*1.0*e,(225,215,215))): h>4 and met(f,np.array(c),((np.abs(xx-X)<130)&(yy<base)&(yy>base-h))*.92)
        if e>0: met(f,np.array(V),((np.abs(xx-X2)<130)&(yy<base-h1*e)&(yy>base-h1*e-90*e))*1.); alone(f,X2,base-565,130,V,.5*e); s=el(t-w('c2',3)); testo(f,[('+10%',V)],X2,base-740,150,sc=max(.1,s))
        linea(f,[(130,base),(950,base)],BI,6,1,False); testo(f,[('10 KM',(40,20,25))],X1,base-h1/2,74,bordo=0,a=cl(q*3)); e>.5 and testo(f,[('11 KM',(40,20,25))],X2,base-h1/2,74,bordo=0)
        testo(f,[('LA PIÙ LUNGA',BI)],X1,base+48,42); testo(f,[('DEL MESE',BI)],X1,base+98,42); testo(f,[('LA PROSSIMA,',V)],X2,base+48,42,a=e); testo(f,[('AL MASSIMO',V)],X2,base+98,42,a=e); testo(f,[('Frandsen 2025, 5.205 runner',(200,190,190))],540,base+165,30,bordo=4); return f
    q=t-f1; u=mo(q/3.2); f=foto('oro',576+40*(1-u),1000-90*(1-u),1152-260*(1-u)); e=t-fine+.55
    if e>0:
        scuro(f,.62*ez(e/.3)); s=el(e); k=620/LG.shape[1]; spr(f,LG,LG.shape[1]/2,LG.shape[0]/2,540,860,k*max(.05,s)); b=1+.03*math.sin(e*8); alone(f,540,1180,240,V,.4); pill(f,540,1180,860*s*b,170*s*b,(60,215,40),1,BI); testo(f,[('COMMENTA BETA',BI)],540,1174,78,sc=max(.1,s*b),bordo=5)
    return f
C=dict(h1='*GINOCCHIA KO*@8',h2='ECCO *PERCHÉ*@2',s1='SPESSO C’ENTRA@2|*UNO* DI QUESTI@3|*TRE ERRORI*@2',a1='IL *PASSO*@3|*TROPPO LUNGO*@2',a2='IL PIEDE *CADE*@3|*LONTANO* DAL CORPO@3|E IL *GINOCCHIO*@3|*FRENA*@1',a3='*ACCORCIA* IL PASSO@3|E APPOGGIA@2|PIÙ *SOTTO DI TE*@4',b1='LE *SCARPE DA GARA*@5|*TUTTI I GIORNI*@3',b2='PER I *LENTI*@3|USANE UN PAIO@3|*AMMORTIZZATO*@1',m1='*MANDALO*@1|A CHI CORRE *SEMPRE*@4|*CON QUELLE*@2',c1='*TROPPI CHILOMETRI*@3|*DI COLPO*@2',c2='AL *MASSIMO*@2|IL *10% IN PIÙ*@6|DELLA CORSA@2|*PIÙ LUNGA* DEL MESE@4',f1='*MYONO* TI AVVISA@3|QUANDO È IL CASO@4|DI ANDARE *PIÙ PIANO*@4')
CA=[]
for k,s in C.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA[0][0]=-1; NUM=dict(a='1',b='2',c='3')
def frame(t):
    f=scena(t); fine=T['f1'][1]; j=max(i for i,c in enumerate(CA) if c[0]-.06<=t); c0,s,k=CA[j]
    f*=1-.55*np.exp(-((yy-330)/190)**2)[...,None] if t<fine-.55 else 1
    if t<fine-.55:
        ac=RO if k in('h1','a1','a2','b1','c1','s1') else V; ac=(95,85,255) if ac==RO else ac; parti=[(p,ac if i%2 else BI) for i,p in enumerate(s.split('*')) if p]; n=104; L=sum(font(n).getlength(p) for p,_ in parti)/K; n=min(n,n*940/L); e=t-c0+.06
        testo(f,parti,540,345,n,a=cl(e*12+.2),sc=1 if j==0 else .86+.14*ez(e*7),bordo=11)
        if j==0: testo(f,[('DOPO LA CORSA?',BI)],540,455,82,bordo=10)
        if k[0] in NUM: pill(f,108,475,92,92,RO,1,BI); testo(f,[(NUM[k[0]],BI)],108,472,62,bordo=0)
        spr(f,LG,LG.shape[1],LG.shape[0]/2,990,240,150/LG.shape[1])
    return np.clip(f,0,255).astype(np.uint8)
if __name__=='__main__':
    if OUT.endswith('.png'): cv2.imwrite(OUT,np.hstack([np.vstack([frame(float(t)) for t in c.split(',')]) for c in sys.argv[6].split('/')])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r',str(30//PS),'-i','-','-c:v','libx264','-preset','veryfast','-crf','12',OUT],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(frame(n/30).tobytes())
    p.stdin.close(); p.wait()
