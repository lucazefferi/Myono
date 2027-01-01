# reel «164 o 180?»: cad/film2.py da a passo scala uscita   (dalla cartella corsa; usa gli strumenti di film.py)
import sys,os; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import film as M,json,numpy as np,cv2,math,subprocess
from film import *
from passi import *
import gemini as G_
ZS=(G_.yy>470)|((G_.yy>395)&(G_.xx<G_.HX-95))|((G_.yy>418)&(G_.xx<G_.HX-40)); EL=lambda n:cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(n,n))      # dove possono stare le scarpe: in basso, o alzate dietro
COL=os.environ.get('MAGLIA','fluo'); MAGLIA=dict(nera=lambda l:np.array([54,47,47],np.float32)*l**1.7+6,ciano=lambda l:np.clip(np.array([254,205,57],np.float32)*l**1.15,0,255),fluo=lambda l:np.clip(np.array([0,255,236],np.float32)*np.minimum(l*1.04,1)**np.array([1,.95,1.25],np.float32),0,255))[COL]
_fo=G_.fotogramma; _mc={}
def ciano(u,m,vel=1):           # maglietta di un altro colore (Davide, alla fine giallo fluo): il giallo del busto cambia colore, pieghe e ombre restano
    r=_fo(u,m,vel); k=id(r[0])
    if k in _mc and _mc[k][0] is r[0]: return _mc[k][1]
    z=r[0].copy(); H,S,V_=[c.astype(np.float32) for c in cv2.split(cv2.cvtColor(z[...,:3].astype(np.uint8),cv2.COLOR_BGR2HSV))]
    q=np.clip((H-21)/4,0,1)*np.clip((47-H)/5,0,1)*np.clip((S-70)/50,0,1)*np.clip((V_-25)/25,0,1)*(G_.yy>124)*(G_.yy<450)*~ZS; q=cv2.GaussianBlur(q.astype(np.float32),(0,0),.6)[...,None]; l=(V_/242.)[...,None]; z[...,:3]=z[...,:3]*(1-q)+MAGLIA(l)*q
    qs=np.clip((H-24)/6,0,1)*np.clip((108-H)/8,0,1)*np.clip((S-10)/22,0,1)*np.clip((V_-20)/25,0,1)*ZS; qs=cv2.GaussianBlur(qs.astype(np.float32),(0,0),.7)[...,None]; lum=(r[0][...,0]*.10+r[0][...,1]*.62+r[0][...,2]*.28)[...,None]/190; z[...,:3]=z[...,:3]*(1-qs)+np.clip(np.array([250,246,244],np.float32)*np.minimum(lum,1.02)**.75,0,255)*qs      # scarpe bianche (Davide): il verde diventa bianco, pieghe e ombre restano
    al=z[...,3]; mn=r[0][...,:3].min(2); b=((al>110)|(mn<np.where(G_.yy>520,175,205))).astype(np.uint8); b=np.where(G_.yy>520,cv2.morphologyEx(b,cv2.MORPH_CLOSE,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(11,11))),cv2.morphologyEx(b,cv2.MORPH_CLOSE,np.ones((5,5),np.uint8))).astype(np.uint8); sh=(qs[...,0]>.4).astype(np.uint8); ga=cv2.dilate(cv2.morphologyEx((V_<70).astype(np.uint8),cv2.MORPH_OPEN,EL(11)),EL(13))>0; sh=cv2.morphologyEx(sh|(b&cv2.dilate(sh,EL(27))&ZS&~ga),cv2.MORPH_CLOSE,EL(23)); b=(b|(sh&cv2.dilate((qs[...,0]>.4).astype(np.uint8),EL(27)))).astype(np.uint8); nn,lb,st,_=cv2.connectedComponentsWithStats(1-b); [b.__setitem__(lb==i,1) for i in range(1,nn) if st[i,4]<320 and st[i,1]>400 and ZS[lb==i].all()]; cs,_=cv2.findContours(b,cv2.RETR_EXTERNAL,cv2.CHAIN_APPROX_NONE); p=np.zeros_like(b); cv2.drawContours(p,[c for c in cs if cv2.contourArea(c)>400],-1,1,-1)     # barba, pelle chiara e suole: pieni, se no di notte lasciano passare lo sfondo
    den=cv2.morphologyEx(((mn<212)&(p>0)).astype(np.uint8),cv2.MORPH_OPEN,np.ones((2,2),np.uint8)); suo=(b>0)&ZS&~((mn>205)&(sh==0)); den=cv2.GaussianBlur(np.maximum(den,suo.astype(np.uint8)).astype(np.float32),(0,0),.7); z[...,3]=np.maximum(al,np.where(p>0,den*255,al))
    if len(_mc)>200: _mc.clear()
    _mc[k]=(r[0],(z,)+tuple(r[1:])); return _mc[k][1]
G_.fotogramma=ciano
M.NOTTE=True; ROSSO=(40,30,255); PK=(190,70,255); CI=(254,205,57); lp_=lambda a,b,h:a+(b-a)*h; VEL=560
r_=np.random.default_rng(4); TL=2600; TIL=np.zeros((int(700*K),int(TL*K)),np.float32); x=0
while x<TL-60:
    l=int(r_.uniform(110,230)); h=int(r_.uniform(200,560)); X0,X1,Y0=int(x*K),int(min(TL,x+l)*K),int((700-h)*K); TIL[Y0:,X0:X1]=.55
    for wx in range(x+22,min(TL,x+l)-34,44):
        for wy in range(700-h+30,640,58):
            if r_.random()<.32: TIL[int(wy*K):int((wy+24)*K),int(wx*K):int((wx+18)*K)]=1.
    x+=l+int(r_.uniform(0,50))
TIL=cv2.GaussianBlur(TIL,(0,0),3.2*K)
def fondo(t,x,te,sc,c):          # notte: una luce del colore giusto dietro il runner, i palazzi scuri e le scie
    d=np.sqrt(((xx-x)/1.0)**2+((yy-te+330*sc)/1.12)**2)/(560*sc+130); lu=np.exp(-(d**2)*1.05)[...,None]; f=np.array([34,16,20],np.float32)+np.array(c,np.float32)*lu*.80
    n=TIL.shape[0]; y1=int(te*K); y0=y1-n; a,b=max(0,y0),min(HH,y1)
    if b>a: s=int(t*VEL*.22*K)%TIL.shape[1]; idx=(np.arange(WW)+s)%TIL.shape[1]; z=TIL[a-y0:b-y0][:,idx][...,None]; p=f[a:b]; f[a:b]=p*(1-.30*np.minimum(z/.55,1))+np.clip(z-.55,0,1)*np.array([110,190,230],np.float32)*.55
    r=np.random.default_rng(8)
    for i in range(13):
        y=te-r.uniform(20,620)*sc; l=r.uniform(120,380); X=(r.uniform(0,1700)-t*r.uniform(1500,2600))%1900-480; Y=int(y*K)
        if 0<=Y<HH: q=f[Y,int(cl(x,0,1079)*K)]*.5+np.array([95,70,90]); cv2.line(f,(int(X*K),Y),(int((X+l)*K),Y),tuple(float(v) for v in q*.8),max(1,int(3*K)),cv2.LINE_AA)
    q=yy>te; f[q]=f[q]*.45; met(f,np.array(c)*.6+60,np.clip(1-np.abs(yy-te-9)/3,0,1)*.9); return f
def impronte(f,t,who,x,te,sc,c):
    U=uB if who else uA; inv=tB if who else tA; k=sc/.98; h0=math.floor(U(t)*2)
    for h in range(h0-6,h0+7):
        tk=inv(h*.5); d=x+(70*(.75+.25*(1-who))-(t-tk)*VEL)*k; cc=c if tk<t+.02 else (120,100,110)
        if -80<d<1160: pill(f,d,te+36*k**.5,78*k,20*k,cc); pill(f,d-26*k,te+36*k**.5,30*k,26*k,cc)
PIENO=dict(x=420,te=1560,sc=1.32,nx=540,ny=585,nn=400,px=808,py=815,pn=43)
FINE_=dict(x=430,te=1330,sc=1.02,nx=540,ny=455,nn=360,px=795,py=672,pn=43)
MEZZO=(dict(x=270,te=985,sc=.80,nx=720,ny=520,nn=150,px=720,py=622,pn=40),dict(x=270,te=1590,sc=.80,nx=720,ny=1130,nn=150,px=720,py=1232,pn=40))
# una gamba per tutto il giro (26 fotogrammi), a occhio dalla tavola di gambe.py: ginocchio e caviglia; l'altra gamba e' la stessa, mezzo giro dopo
GAM=np.array([(258,505,105,490),(272,515,130,478),(292,515,165,470),(318,500,188,480),(343,485,200,486),(358,468,214,490),(370,455,243,508),(383,452,275,522),(390,447,303,546),(376,448,328,582),(365,455,338,602),(354,468,335,612),(347,476,326,622),(341,482,313,632),(341,488,301,636),(338,490,295,636),(326,498,263,630),(308,502,208,626),(285,505,188,612),(252,500,178,606),(226,484,140,586),(218,478,120,574),(215,478,106,560),(214,482,88,532),(224,492,92,512),(238,498,97,500)],np.float32)
TES=np.array(json.load(open('cad/testa.json')),np.float32) if os.path.exists('cad/testa.json') else np.zeros((26,2),np.float32)      # cima della testa, fotogramma per fotogramma
GAM2=np.roll(GAM,-13,0); GAM2[19]=(374,447,272,520); GAM2[20]=(385,440,302,554); GAM2[21]=(386,437,324,575); GAM2[22]=(376,442,329,597); GAM2[21]=(384,438,314,576); GAM2[19]=(374,447,262,524)
for Z_,q_ in ((GAM2,{3:(335,492,285,632),4:(318,503,250,630),5:(292,510,213,628),6:(262,505,182,615),7:(236,497,157,610),8:(224,487,135,598),9:(217,483,105,564)}),(GAM,{16:(330,500,268,632),17:(306,509,230,630),18:(280,511,194,620),19:(255,507,172,611),20:(232,491,145,597),21:(221,484,124,582)})): [Z_.__setitem__(i_,v_) for i_,v_ in q_.items()]      # l'altra gamba, ritoccata dove il giro non e' identico
giro=lambda Z,u:(lambda p:Z[int(p)%26]*(1-p%1)+Z[(int(p)+1)%26]*(p%1))((u%1)*26)
def allunga(Z):                  # gli stessi punti sul passo lungo del 164: la figura del 180 e' quella accorciata da correggi(), qui si torna indietro
    R=Z.copy()
    for n in range(26):
        i=G_.A+(n+G_.C0-G_.A)%26; s=G_.RI*max(0,G_.M[i][0]-22-62)
        if s<1: continue
        for j in (0,2):
            X0_,y=Z[n,j],Z[n,j+1]; k=.30*G_.liscia(360,500,y)+.70*np.clip((y-488)/128,0,1)**1.15; d=s*k-9*(s/90)*np.exp(-((y-495)/50)**2); X=X0_
            for _ in range(8): X=X0_+d*G_.liscia(G_.HX-8,G_.HX+34,X)
            R[n,j]=X; R[n,j+1]=y-7*(s/90)*G_.liscia(380,640,y)*G_.liscia(G_.HX,G_.HX+40,X0_)
    return R
GL=[[allunga(GAM),allunga(GAM2)],[GAM,GAM2]]
def luci(f,t,u,x,te,sc,h,who,c):       # ginocchia, polpacci, caviglie e tendini d'Achille, tutte e due le gambe: magenta sul 164, ciano sul 180 (Davide)
    k=sc*G_.SG; fine=1-mo((t-w('b5',0)+.3)/.3)
    if t<w('b4',0)-.1 or fine<=0: return
    a=[mo((t-q)/.22)*fine*h for q in (w('b4',0),w('b4',3)+.15,w('b4',1),w('b4',3))]      # ginocchio, caviglia, polpaccio, tendine
    for du in (1,0):
        kx,ky,cx,cy=GL[who][du][int(np.floor((u%1)*26+.5))%26]      # il disegno scatta al fotogramma piu' vicino, e le luci con lui
        q=lambda X,Y:np.array((x+(X-G_.HX)*k,te+(Y-G_.SUO)*k)); g_,c_=q(kx,ky),q(cx,cy); d=c_-g_; L=np.hypot(*d); d=d/L; die=np.array((-d[1],d[0]))
        m=np.zeros((HH,WW),np.float32); el_=lambda p,l1,l2,al:al>0 and np.maximum(m,cv2.GaussianBlur(cv2.ellipse(np.zeros((HH,WW),np.float32),tuple(int(v*K) for v in p),(max(1,int(l1*K)),max(1,int(l2*K))),math.degrees(math.atan2(d[1],d[0])),0,360,1.,-1,cv2.LINE_AA),(0,0),2.2*K),out=m)*0 is None
        el_(g_+d*2,17*k,16*k,a[0]); m0=m.copy(); met(f,c,m*a[0]); m[:]=0
        el_(g_+d*L*.36+die*6*k,33*k,12*k,a[2]); met(f,c,m*a[2]); m[:]=0
        el_(c_-d*4*k,13*k,12*k,a[1]); met(f,c,m*a[1])
        if a[3]>0: p0,p1=g_+d*L*.62+die*6*k,c_+die*6*k+d*2; linea(f,[p0,p0+(p1-p0)*a[3]],c,13*k,a[3]); linea(f,[p0,p0+(p1-p0)*a[3]],BI,6*k,a[3],False)
        for p,al in ((g_,a[0]),(c_,a[1])): alone(f,p[0],p[1],34*k,c,.5*al); cerchio(f,p[0],p[1],(25+5*math.exp(-((u*2)%1)*5))*k,c,5*k,al)
def elle(f,X,Y,v,l,c,sp,al=1):     # una «L»: due frecce dallo stesso angolo, una in alto e una a destra (disegno di Davide)
    ov=f.copy(); h=sp*1.9; q=lambda *p:np.round(np.array(p)*K*16).astype(np.int32)
    for col,g in ((20,18,22),9),(c,0):
        col=tuple(float(z) for z in col); cv2.polylines(ov,[q((X,Y-v+h*.7),(X,Y),(X+l-h*.7,Y))],False,col,max(1,int((sp+g)*K)),cv2.LINE_AA,4)
        for p,d,n in (((X,Y-v),(0,-1),(1,0)),((X+l,Y),(1,0),(0,1))):
            p,d,n=[np.array(z,float) for z in (p,d,n)]; cv2.fillPoly(ov,[q(p+d*g,p-d*(h+g*.4)+n*(h*.8+g*.7),p-d*(h+g*.4)-n*(h*.8+g*.7))],col,cv2.LINE_AA,4)
    f[:]=f*(1-al)+ov*al
def frecce(f,t,u,who,P,c):        # rapporto verticale (Davide): quanto rimbalzi, e segue la testa, diviso quanto avanzi
    e=ez((t-w('b5',0)+.05)/.35)
    if e<=0: return
    y,_=giro(TES,u); b_,a_=TES[:,0].max(),TES[:,0].min(); su=float((b_-y)/max(1,b_-a_)); y0=P['py']+318; X=566; H_=172 if who else 238; L_=246 if who else 272; v=92+(H_-92)*su
    for yy_ in (y0-H_,): pill(f,X,yy_-5,92,6,(200,190,200),.6*e)
    elle(f,X,y0-10,(v-10)*e,(L_+50)*e,c,25,e)
    testo(f,[('RIMBALZO',BI)],X+62+118,y0-158,46,a=e,bordo=7); testo(f,[('PASSO',BI)],X+62+118,y0-92,46,a=e,bordo=7)
def rossa(f,t,u,x,te,sc,al):       # le gambe rosse dal ginocchio alla caviglia: il rosso scende, e a ogni appoggio pulsa (Davide)
    nero=np.clip((92-f.max(2))/28,0,1); base=f.copy(); k=sc*G_.SG; giu=ez((t-w('b2',15))/.45); b=math.exp(-((u*2)%1)*3)
    for du in (1,0):
        kx,ky,cx,cy=GL[0][du][int(np.floor((u%1)*26+.5))%26]; q=lambda X,Y:np.array((x+(X-G_.HX)*k,te+(Y-G_.SUO)*k)); g_,c_=q(kx,ky),q(cx,cy); d=c_-g_; L=np.hypot(*d); d=d/L; n=np.array((-d[1],d[0])); pr=[(z,a,h) for z,a,h in ((-.14,24,24),(.12,26,28),(.35,25,34),(.6,22,28),(.85,20,20),(1.06,19,19))]
        P_=[g_+d*L*z*giu-n*a*k*.9 for z,a,h in pr]+[g_+d*L*z*giu+n*h*k*.9 for z,a,h in pr[::-1]]; m=np.zeros((HH,WW),np.float32); cv2.fillPoly(m,[np.round(np.array(P_)*K*16).astype(np.int32)],1.,cv2.LINE_AA,4); al_=cv2.GaussianBlur(m,(0,0),15*k*K); met(f,ROSSO,al_*(1-nero)*(.30+.25*b)*al); g=cv2.GaussianBlur(m,(0,0),3*k*K)*nero*al; lu=base.mean(2)/42.; f[:]=f*(1-g[...,None])+np.clip(np.dstack([20+22*lu+45*b,10+18*lu+50*b,150+62*lu+35*b]),0,255)*g[...,None]
        for p,a in ((g_,1),(g_+d*L*giu,giu)): cerchio(f,p[0],p[1],(24+10*(1-b))*k,ROSSO,4.5*k,al*a*(.35+.65*b))
def scena1(t,who,G,dy=0,righe=0.,male=0.,stin=0.):
    c=CI if who else PK; P=dict(G); 
    for k in ('te','ny','py'): P[k]+=dy
    x,te,sc=P['x'],P['te'],P['sc']; f=fondo(t,x,te,sc,(200,140,20) if who else (165,25,215)); u=uB(t) if who else uA(t); b=math.exp(-((u*2)%1)*5)
    testo(f,[('180' if who else '164',BI)],P['nx'],P['ny'],P['nn'],sc=1+.045*b,bordo=0); pm=t-w('b3' if who else 'b2',5 if who else 2)+.04; pm>0 and testo(f,[('PASSI AL MINUTO',c)],P['px'],P['py'],P['pn'],a=mo(pm/.12),sc=max(.1,el(pm)),bordo=7)      # compare quando la voce dice «cadenza» (Davide)
    impronte(f,t,who,x,te,sc,c); p=corri(f,u,0 if who else 1,x,te,sc,K,du=.044)
    if stin>0: rossa(f,t,u,x,te,sc,stin)
    if male>0: dolore(f,*p['gin' if (u%1)<.45 else 'gin2'],math.exp(-((u*2)%1)*3),.62*male*sc/1.32)
    if righe>.5: luci(f,t,u,x,te,sc,righe,who,c)
    if righe>.5:
        for i,(k,a_,b_,v0,v1) in enumerate(((RIGHE,'PASSI LUNGHI','PASSI PIÙ CORTI',.92,.62),(RIGHE,'CONTATTO LUNGO','CONTATTO PIÙ BREVE',.92,.55),(RIGHE,'CARICO ALTO','MENO CARICO',.92,.50))):
            tk=k; e=ez((t-tk)/.45)*(1-mo((t-w('b5',0)+.3)/.3))
            if e<=0: continue
            y=P['py']+78+94*i; s=b_ if who else a_; n=min(38,38*400*K/font(38).getlength(s)); fo=font(n).getlength(s)/K; testo(f,[(s,BI)],520+fo/2,y,n,a=e,bordo=6); pill(f,710,y+44,380,28,(70,50,58),e); v=(v1 if who else v0)*380*e; pill(f,520+max(v,28)/2,y+44,max(v,28),28,c,e)
        frecce(f,t,u,who,P,c)
    return f
RIGHE=S1[1]+.02      # le tre righe compaiono e si riempiono insieme (Davide)
def mix(A,B,h): return {k:lp_(A[k],B[k],h) for k in A}
CAP=dict(h1='STAI CORRENDO *MALE*@3',b2='SE LA CADENZA@3|È *TROPPO BASSA*@3|IL PIEDE RESTA@3|*PIÙ TEMPO* A TERRA@4|E LE *ARTICOLAZIONI*@3|SI *SOVRACCARICANO*@2',b3='ALLA *STESSA VELOCITÀ*@3|*AUMENTA* LA CADENZA@3',b4='*GINOCCHIA*@1|*POLPACCI*@1|E *TENDINI*@2|*RINGRAZIANO*@1',b5='*DIMINUISCE* ANCHE@2|IL *RAPPORTO VERTICALE*@3|E LA CORSA@3|PUÒ DIVENTARE@2|*PIÙ EFFICIENTE*@2',x1='*MANDALO*@1|A CHI *SBAGLIA*@3|LA *CADENZA*@2')
CA2=[]
for k,s in CAP.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA2.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA2.sort(key=lambda c:c[0]); CA2[0][0]=-1      # il titolo si legge dal primo istante, anche senza audio
def frame2(t):
    h=mo((t-S1[0])/(S1[1]-S1[0]))-mo((t-S2[0])/(S2[1]-S2[0])); z=mo((t-S3[0])/(S3[1]-S3[0])); b2=w('b2',15)
    stin=mo((t-b2)/.2)*(1-mo((t-S1[0]+.25)/.25)); male=mo((t-S2[1])/.25)      # nell'apertura niente rosso (Davide)
    su_=scena1(t,0,mix(PIENO,MEZZO[0],h),0,h,male,stin) if z<1 else None
    if h>0 or z>0:
        yb=lp_(1920,1035,h) if z==0 else 1920*(1-z); G=MEZZO[1] if z==0 else FINE_; giu=scena1(t,1,G,yb-1035 if z==0 else yb,h if z==0 else 0)
        d=int(np.clip(yb*K,0,HH)); f=giu if su_ is None else np.vstack([su_[:d],giu[d:]]); f=np.ascontiguousarray(f); l=max(1,int(5*K))
        if 0<d<HH: f[max(0,d-l):d+l]=(255,255,255)
    else: f=su_
    q=t-w('x1',0)-.05
    if 0<q<1.6:                       # l'aeroplanino che parte
        s=el(q); v=mo((q-.65)/.75); X,Y=800+v*560,1050-v*460+24*math.sin(q*5); hh_=165*max(.05,s); alone(f,X,Y,150,CI,.5); pp=np.array([(-1,.05),(1,-.9),(.25,1),(-.12,.28),(-1,.05)])*hh_+(X,Y); mm=np.zeros((HH,WW),np.uint8); cv2.fillPoly(mm,[np.round(pp*K).astype(np.int32)],255,cv2.LINE_AA); met(f,np.array(CI,np.float32),mm/255.); linea(f,pp,BI,13); linea(f,[pp[3],pp[1]],BI,11)
    if z<1:
        c0,s,k=next((c for c in reversed(CA2) if c[0]-.06<=t),CA2[0]); e=t-c0+.06
        if t>=CA2[0][0]-.06:
            gi=k in('b3','b4','b5'); parti=[(p,(CI if gi or k=='x1' and s.startswith('*M') else PK) if i%2 else BI) for i,p in enumerate(s.split('*')) if p]; n=104; L=sum(font(n).getlength(p) for p,_ in parti)/K; n=min(n,n*930/L); testo(f,parti,540,345,n,a=cl(e*12+.2)*(1-z),sc=.86+.14*ez(e*7),bordo=11)
        logo(f,990,240,190,destra=True,al=1-z)
    if h>.5: testo(f,[('Lenhart 2014: +10% di cadenza, -14% di carico sulla rotula',BI)],480,1672,27,bordo=4,a=mo((t-RIGHE)/.2)*h**8)
    e=t-S3[1]+.12
    if e>0:
        s=el(e); b=1+.03*math.exp(-((uB(t)*2)%1)*5); logo(f,540,1462,400,max(.05,s)); alone(f,540,1580,190,RO,.35); pill(f,540,1580,740*s*b,150*s*b,RO,1,BI); testo(f,[('BETA GRATUITA',BI)],540,1575,70,sc=max(.1,s*b),bordo=0); testo(f,[('LINK IN BIO',BI)],540,1698,60,a=mo((t-w('f2',5)+.05)/.2),bordo=8)
    return np.clip(f,0,255).astype(np.uint8)
if __name__=='__main__':
    if OUT.endswith('.png'): cv2.imwrite(OUT,np.hstack([frame2(float(t)) for t in sys.argv[6].split(',')])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r','30','-i','-','-c:v','libx264','-preset','veryfast','-crf','12',OUT],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(frame2(n/30).tobytes())
    p.stdin.close(); p.wait()
