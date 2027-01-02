# reel Hyrox «Minuti, non secondi»: slitta, vogatore, affondi, corsa e le barre dei distacchi: hyrox/reel.py da a passo scala uscita [secondi,...]   (dalla cartella corsa)
import sys,os,json,math,subprocess; AR=sys.argv[:]; DA,A,PS,SC_,U=int(AR[1]),int(AR[2]),int(AR[3]),AR[4],AR[5]; sys.argv=['film.py','0','0','1',SC_,'x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import numpy as np,cv2,film as F
from film import *
DA,A,PS,U=int(AR[1]),int(AR[2]),int(AR[3]),AR[5]
def carica(nome,fine):       # le due animazioni, prese dai loro file: qui si monta soltanto
    s=open(f'hyrox/{nome}.py').read(); s=s[:s.index(fine)].replace("F.logo(f,175,250,190); ","").replace("F.logo(f,990,240,190,destra=True); ",""); v=sys.argv; sys.argv=[nome,SC_,'0','1','x']; d={'__name__':nome}; exec(s,d); sys.argv=v; return d
WB=carica('wall','if A==0')
J=json.load(open('hyrox/tempi.json')); T,W,FI=J['T'],J['W'],J['FINE']; w=lambda k,i:W[k][i]; PK=(190,70,255); CI=(254,205,57); G=WB['G']
TA=[T[k][0]-.28 for k in 'bcdefghi']; DU=.34      # i passaggi: una riga bianca che scorre, mai uno stacco secco. Corsa quando si parla di corsa, l'esercizio quando arriva la stazione (Davide)
COLPO=[G[i][0]+G[i][4][2] for i in (2,5,8,11)]      # quando la palla tocca il bersaglio, nel tempo dell'animazione
IN=dict(d=COLPO[1]-w('d',4)-.1)
import film2 as C; RU=np.load('hyrox/runner.npz'); RZ=RU['z'].astype(np.float32); RP=RU['p']; RZ[...,:3][RZ[...,3]<10]=255; sys.path.insert(0,'hyrox'); import testa as TT; import arena; RZ=np.stack([TT.scarpe(z) for z in RZ]); BUIO=[0.]; COTTE=[0.]
def gambe(z):      # le gambe «gia' cotte»: la sola pelle sotto i pantaloncini si arroventa
    b=z[...,:3]; m=((b[...,2]-b[...,0]>28)&(z[...,3]>10)).astype(np.float32)*np.clip((np.arange(z.shape[0])[:,None]/z.shape[0]-.58)/.12,0,1).astype(np.float32); m=cv2.GaussianBlur(m,(0,0),1.2)[...,None]*.62*COTTE[0]; z=z.copy(); z[...,:3]=b*(1-m)+np.array((40,45,240),np.float32)*(.45+.55*b[...,2:3]/255)*m; return z
C.G_.fotogramma=lambda u,m,vel=1:(lambda i:(gambe(RZ[i]) if COTTE[0]>0 else np.dstack([np.where(RZ[i][...,3:]>10,RZ[i][...,:3]*(1-BUIO[0])+18*BUIO[0],255),RZ[i][...,3]]),)+tuple(float(v) for v in RP[i]))(round((u%1)*26)%26)      # il runner vestito come l'uomo degli esercizi (runner.py)
def corsa(t,vel,te,sc):
    f=C.fondo(t*vel,500,te,sc*1.2,(165,25,215)).astype(np.float32); s=t*560*vel
    for j in range(-1,8): pill(f,(j*190-s)%(190*8)-120,te+62,92,14,(150,60,170),.8)
    omb(f,500,te,200,True); corri(f,t*1.42*vel,1,500,te,sc,K,du=.044); return f
def affondi(t,te=1540,s=1.28):      # un disegno per fotogramma, e il pavimento va indietro quanto il piede appoggiato: 7,33 punti a disegno (muse2.py)
    i=min(188,max(0,round(t*30)+8)); p=i*7.33*s; f=C.fondo(p*.3/(C.VEL*.22),500,te,1.25,(165,25,215)).astype(np.float32)
    for j in range(-1,8): pill(f,(j*190-p)%(190*8)-120,te+62,92,14,(150,60,170),.8)
    omb(f,500,te,250,True); spr(f,cv2.imread(f'hyrox/k_a2/{i:03d}.png',-1).astype(np.float32),615,677,500,te+4,s); return f
mmss=lambda s:f'{int(s)//60}:{int(s)%60:02d}'
# il vogatore (muse2.py): 30 fotogrammi al secondo, cosi' come sono
def vogatore(t):
    f=C.fondo(0,430,1540,1.25,(165,25,215)).astype(np.float32); omb(f,540,1538,430,True); spr(f,cv2.imread(f'hyrox/k_m2/{min(237,max(0,round(t*30))):03d}.png',-1).astype(np.float32),641,677,540,1542,.9); return f
# i distacchi medi fra chi chiude in 60 minuti o meno e tutti gli altri (Sports 2026, 14, 552): in ciano dove ci si ammazza e si guadagna poco, in magenta dove si guadagna davvero (Davide). La slitta e' la sola spinta: la tirata vale 2:57
RI=[('a','SLITTA',89,21),('b','VOGATORE',38,1),('c','AFFONDI',136,2),('d','WALL BALL',204,2),('g','CORSA',612,2)]      # slitta, vogatore, affondi: i nomi li ha scelti Davide
def barre(f,k,t,A_=1):      # la tabella c'e' dall'inizio, vuota: si riempie una riga alla volta e l'ultima non dice chi e' (Davide, dal video dei «5 modi»)
    for n,(q,nome,s,i) in enumerate(RI):
        y=478+n*68; c=CI if n<2 else PK; u=t-w(q,i)+.1; vu=u<0; acc=n==4 and k in 'ef'; a=((.8+.2*math.sin(t*9)) if acc else .55) if vu else 1
        if n==4 and t<w('g',0)-.05: nome='???'
        l=font(42).getlength(nome)/K; testo(f,[(nome,BI)],90+l/2,y,42,a=a*A_,bordo=7)
        if vu: testo(f,[('?',PK if acc else BI)],386,y,44,a=a*A_,bordo=7); continue
        h=mo(u/(.35 if s<100 else .8)); L=450*s/612*h; pill(f,372+L/2,y,max(6,L),32,c,A_); z='38 SEC' if s<60 else mmss(s*h); l=font(46).getlength(z)/K; testo(f,[(z,c)],372+L+22+l/2,y,46,a=mo(u/.15)*A_,bordo=7)
SL=np.load('hyrox/spinge_t.npy')
GA,GB=(int(v) for v in np.load('hyrox/spinge_giro.npy')); VS=SL[-1,1]/(len(SL)-1)      # la clip dura 5 secondi: da GB torna a GA, due pose uguali (giro_slitta.py)
def slitta(t):      # la spinta (spinge.py): il pavimento scorre quanto il piede appoggiato
    i=math.floor(t*60+1e-6); p=i*VS; i=GA+i%(GB-GA); f=C.fondo(p*1.04*.3/(C.VEL*.22),540,1540,1.25,(165,25,215)).astype(np.float32)
    for j in range(-1,8): pill(f,(j*190-p*1.04)%(190*8)-120,1602,92,14,(150,60,170),.8)
    omb(f,560,1538,430,True); spr(f,cv2.imread(f'hyrox/q/{int(SL[i,0]):03d}.png',-1).astype(np.float32),602,633,540,1542,1.04); return f
# la lista finale (Davide): le prime cinque voci, che nove in tre secondi non si leggono; la classifica intera va nella descrizione. Numeri dalla Tabella 1 dello studio, dal distacco piu' grande al piu' piccolo
LI=[('CORSA',612),('WALL BALL',204),('SLITTA, TIRATA',177),('AFFONDI',136),('BURPEE',116),('SLITTA, SPINTA',89),('FARMERS CARRY',53),('VOGATORE',38),('SKIERG',28)]
def lista(f,t):
    e=t-T['i'][0]+.25; f*=1-.8*mo(e/.3); z="DIFFERENZA MEDIA PRO/AMATORE"; l=font(46).getlength(z)/K; testo(f,[(z,BI)],72+l/2,452,46,a=mo((e-.1)/.25),bordo=5)
    for n,(nome,s) in enumerate(LI[:5]):
        u=e-.15-n*.08; a=mo(u/.2); y=590+n*165; c=PK if n==0 else CI
        if u<=0: continue
        l=font(60).getlength(nome)/K; testo(f,[(nome,BI)],72+l/2,y,60,a=a,bordo=8); L=200*s/612*mo(u/.5); pill(f,600+max(46,L)/2,y,max(46,L),46,c,a); z=f'{s} SEC' if s<60 else mmss(s); l=font(66).getlength(z)/K; testo(f,[(z,c)],600+max(46,L)+22+l/2,y,66,a=a,bordo=9)
    for y,z in ((1492,"Pro: chi chiude entro l'ora. Amatore: tutti gli altri"),(1526,'67.370 gare di categoria Pro uomini, 2018-2026. Sports 2026, 14, 552')): l=font(25).getlength(z)/K; testo(f,[(z,BI)],72+l/2,y,25,bordo=4,a=mo((e-.5)/.3))
def scena(k,t):
    arena.ORA[0]=t; BUIO[0]=0 if k<'e' or k>'g' or (k=='g' and t>w('g',1)) else 1 if k<'g' else 1-mo((t-w('g',0))/.18); COTTE[0]=mo((t-w('h',9))/.5)*(.85+.15*math.sin(t*9)) if k in 'hi' else 0
    if k=='a': f=slitta(t)      # si apre con la slitta, la piu' dinamica (Davide)
    elif k=='i': arena.ORA[0]=t-FX; f=slitta(t-FX)      # si chiude come si apre, nella stessa posa: il video gira in ciclo (Davide)
    elif k=='d': f=WB['scena'](max(0,t+IN[k])).astype(np.float32)
    elif k=='b': f=vogatore(t-T['b'][0]+.28)
    elif k=='c': f=affondi(t-T['c'][0]+.28)
    else:      # dalla beta alla fine e' una corsa sola: l'inquadratura si stringe, senza stacchi
        m1=mo((t-T['f'][0]+.3)/.5); m2=mo((t-T['h'][0]+.25)/.6); f=corsa(t,.9,1330+210*m1,.84+.28*m1+.34*m2)
    if k=='i': lista(f,t)
    V_=1-mo((t-T['h'][0]+.25)/.3) if k in 'hi' else 1
    if V_>0: barre(f,k,t,V_)
    if k in 'ef':      # la beta sta prima del rilancio (Davide), con la tabella ancora aperta
        e=t-T['e'][0]+.12; u=1-mo((t-T['f'][0]+.3)/.25)
        if e>0 and u>.02:
            s=el(e)*u; b=1+.02*math.sin(t*6); logo(f,540,1462,400,max(.05,s)); alone(f,540,1580,190,RO,.35*u); pill(f,540,1580,740*s*b,150*s*b,RO,u,BI); testo(f,[('BETA GRATUITA',BI)],540,1575,70,sc=max(.1,s*b),bordo=0); testo(f,[('LINK IN BIO',BI)],540,1698,60,a=mo((t-w('e',5)+.05)/.2)*u,bordo=8)
    va=mo((t-w('a',21)+.1)/.3)*V_*(0 if k=='e' else mo((t-T['f'][0]-.1)/.3) if k=='f' else 1)
    if va>0:
        for y,z in ((1650,"Distacco medio tra chi chiude entro l'ora e gli altri. Slitta: solo spinta"),(1684,'67.370 gare Pro uomini. Sports 2026, 14, 552')): l=font(25).getlength(z)/K; testo(f,[(z,BI)],72+l/2,y,25,bordo=4,a=va)
    return f
CAP=dict(a="STAI *ROVINANDO*@2|IL TUO *HYROX*@3|E NON È COLPA@4|DELLA ^SLITTA^@2|CHI CHIUDE@2|*SOTTO L'ORA*@2|SULLA ^SLITTA^@2|STACCA *GLI ALTRI*@3|DI ^UN MINUTO E MEZZO^@5",b='^VOGATORE^@1|^38 SECONDI^@2',c='*AFFONDI*@1|PIÙ DI *DUE MINUTI*@4',d='*WALL BALL*@2|PIÙ DI *TRE*@3',e='@8',f='MA *IL DISTACCO*@3|*PIÙ GRANDE*@2',g='È LA *CORSA*@3|*DIECI MINUTI*@2',h='ALLENATI A *CORRERE*@3|*SUBITO DOPO*@2|LE *STAZIONI*@2|CON LE *GAMBE*@3|*GIÀ COTTE*@2',i='^MANDALO^@1|A CHI FA@3|SOLO ^SLITTA^@2')
CA=[]
for k,s in CAP.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA[0][0]=-1
def quadro(t):
    f=quadro_(t); h=(t-FX+.3)/.3
    if h>0: h=mo(h); f=cv2.addWeighted(f,1-h,quadro_(t-FX),h,0)      # sotto c'e' gia' la stessa immagine: cambiano solo lista e scritte
    return f
FX=int(FI*30)//8*8/30
def quadro_(t):
    arena.ORA[0]=t      # il pubblico si muove anche quando il pavimento sta fermo
    n=sum(t>=q for q in TA); K_='abcdefghi'; f=scena(K_[n],t)
    if (0<n<5 or n==8) and t<TA[n-1]+DU:      # dalla quinta in poi e' corsa su corsa: continua
        h=mo((t-TA[n-1])/DU); p=scena(K_[n-1],t); d=int(WW*(1-h)); f=np.hstack([p[:,:d],f[:,d:]]); f=np.ascontiguousarray(f); l=max(1,int(5*K)); f[:,max(0,d-l):d+l]=255
    c0,s,k=next((c for c in reversed(CA) if c[0]-.06<=t),CA[0]); e=t-c0+.06
    if s:      # *magenta*, ^ciano^
        pa=[]; col=BI; p=''
        for ch in s+'|':
            if ch in '*^|':
                if p: pa.append((p,col))
                p=''; col=BI if col is not BI else PK if ch=='*' else CI
            else: p+=ch
        L=sum(font(104).getlength(p) for p,_ in pa)/K; m=min(104,104*930/L); testo(f,pa,540,345,m,a=cl(e*12+.2),sc=.86+.14*ez(e*7),bordo=11)
    if not T['e'][0]-.12<t<T['f'][0]-.1: logo(f,175,236,190)
    return np.clip(f,0,255).astype(np.uint8)
if __name__=='__main__':
    if A==0: json.dump(dict(tagli=TA[:4]+[TA[7]],colpi=[c-IN['d'] for c in COLPO if TA[2]+.2<c-IN['d']<TA[3]]),open('hyrox/colpi.json','w')); print(open('hyrox/colpi.json').read(),IN,COLPO,FI); sys.exit()
    if U.endswith('.png'): q=[quadro(float(t)) for t in AR[6].split(',')]; m=(len(q)+1)//2; q+=[q[-1]*0]*(2*m-len(q)); cv2.imwrite(U,np.vstack([np.hstack(q[:m]),np.hstack(q[m:])])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r','30','-i','-','-c:v','libx264','-preset','veryfast','-crf','12',U],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(quadro(n/30).tobytes())
    p.stdin.close(); p.wait()
