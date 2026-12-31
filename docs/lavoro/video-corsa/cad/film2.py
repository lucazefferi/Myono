# reel «164 o 180?»: cad/film2.py da a passo scala uscita   (dalla cartella corsa; usa gli strumenti di film.py)
import sys,os; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import film as M,numpy as np,cv2,math,subprocess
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
M.NOTTE=True; PK=(190,70,255); CI=(254,205,57); lp_=lambda a,b,h:a+(b-a)*h; VEL=560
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
def scena1(t,who,G,dy=0,righe=0.,male=0.):
    c=CI if who else PK; P=dict(G); 
    for k in ('te','ny','py'): P[k]+=dy
    x,te,sc=P['x'],P['te'],P['sc']; f=fondo(t,x,te,sc,(200,140,20) if who else (165,25,215)); u=uB(t) if who else uA(t); b=math.exp(-((u*2)%1)*5)
    testo(f,[('180' if who else '164',BI)],P['nx'],P['ny'],P['nn'],sc=1+.045*b,bordo=0); testo(f,[('PASSI AL MINUTO',c)],P['px'],P['py'],P['pn'],bordo=7)
    impronte(f,t,who,x,te,sc,c); p=corri(f,u,0 if who else 1,x,te,sc,K,du=.044)
    if male>0: dolore(f,*p['gin' if (u%1)<.45 else 'gin2'],math.exp(-((u*2)%1)*3),.62*male*sc/1.32)
    if who and righe>.5 and (gz:=mo((t-w('b4',4))/.25))>0: X_,Y_=p['gin' if (u%1)<.45 else 'gin2']; alone(f,X_-6,Y_,42+10*b,CI,1.1*gz); cerchio(f,X_-6,Y_,50+8*b,CI,6,gz)      # il ginocchio che ringrazia
    if righe>.5:
        for i,(k,a_,b_,v0,v1) in enumerate(((w('b3',6),'PASSI LUNGHI','PASSI PIÙ CORTI',.92,.62),(w('b3',9),'CONTATTO LUNGO','CONTATTO PIÙ BREVE',.92,.55),(w('b4',0),'CARICO ALTO','MENO CARICO',.92,.50))):
            tk=k; e=ez((t-tk)/.3)
            if e<=0: continue
            y=P['py']+78+94*i; s=b_ if who else a_; n=min(38,38*400*K/font(38).getlength(s)); fo=font(n).getlength(s)/K; testo(f,[(s,BI)],520+fo/2,y,n,a=e,bordo=6); pill(f,710,y+44,380,28,(70,50,58),e); v=(v1 if who else v0)*380*e; pill(f,520+max(v,28)/2,y+44,max(v,28),28,c,e)
    return f
def mix(A,B,h): return {k:lp_(A[k],B[k],h) for k in A}
CAP=dict(h1='TI STAI *ROVINANDO*@3|LE *GINOCCHIA*@2',b1='CADENZA *TROPPO BASSA*@3',b2='IL PIEDE RESTA@3|*PIÙ TEMPO* A TERRA@4|E IL *GINOCCHIO*@3|SI *CARICA* DI PIÙ@4',b3='ALLA *STESSA VELOCITÀ*@3|*AUMENTA* LA CADENZA@3|PASSI *PIÙ CORTI*@3|CONTATTO *PIÙ BREVE*@3',b4='*MENO CARICO*@2|E LE *GINOCCHIA*@3|*RINGRAZIANO*@1',x1='*MANDALO*@1|A CHI HA *SEMPRE*@4|MALE ALLE *GINOCCHIA*@3')
CA2=[]
for k,s in CAP.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA2.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA2.sort(key=lambda c:c[0]); CA2[0][0]=-1      # il titolo si legge dal primo istante, anche senza audio
def frame2(t):
    h=mo((t-S1[0])/(S1[1]-S1[0]))-mo((t-S2[0])/(S2[1]-S2[0])); z=mo((t-S3[0])/(S3[1]-S3[0])); b2=w('b2',9)
    male=mo((t-b2)/.2)*(1-mo((t-S1[0]+.25)/.25))+mo((t-S2[1])/.25)+1-mo((t-T['h1'][1]-.05)/.3)      # si apre gia' sul ginocchio che fa male
    su_=scena1(t,0,mix(PIENO,MEZZO[0],h),0,h,male) if z<1 else None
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
            gi=k in('b3','b4'); parti=[(p,(CI if gi or k=='x1' and s.startswith('*M') else PK) if i%2 else BI) for i,p in enumerate(s.split('*')) if p]; n=104; L=sum(font(n).getlength(p) for p,_ in parti)/K; n=min(n,n*930/L); testo(f,parti,540,345,n,a=cl(e*12+.2)*(1-z),sc=.86+.14*ez(e*7),bordo=11)
        logo(f,990,240,190,destra=True,al=1-z)
    if h>.5: testo(f,[('Lenhart 2014: +10% di cadenza, -14% di carico sulla rotula',BI)],480,1672,27,bordo=4,a=mo((t-w('b4',0))/.2)*h**8)
    e=t-S3[1]+.12
    if e>0:
        s=el(e); b=1+.03*math.exp(-((uB(t)*2)%1)*5); logo(f,540,1462,400,max(.05,s)); alone(f,540,1580,190,RO,.35); pill(f,540,1580,740*s*b,150*s*b,RO,1,BI); testo(f,[('COMMENTA BETA',BI)],540,1575,70,sc=max(.1,s*b),bordo=0); testo(f,[('PER AVERE L’APP',BI)],540,1696,46,a=mo((t-w('f2',2)+.05)/.2),bordo=8)
    return np.clip(f,0,255).astype(np.uint8)
if __name__=='__main__':
    if OUT.endswith('.png'): cv2.imwrite(OUT,np.hstack([frame2(float(t)) for t in sys.argv[6].split(',')])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r','30','-i','-','-c:v','libx264','-preset','veryfast','-crf','12',OUT],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(frame2(n/30).tobytes())
    p.stdin.close(); p.wait()
