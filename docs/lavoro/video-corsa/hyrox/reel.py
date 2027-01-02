# reel Hyrox «Minuti, non secondi»: slitta, vogatore, affondi, corsa e le barre dei distacchi: hyrox/reel.py da a passo scala uscita [secondi,...]   (dalla cartella corsa)
import sys,os,json,math,subprocess; AR=sys.argv[:]; DA,A,PS,SC_,U=int(AR[1]),int(AR[2]),int(AR[3]),AR[4],AR[5]; sys.argv=['film.py','0','0','1',SC_,'x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import numpy as np,cv2,film as F
from film import *
DA,A,PS,U=int(AR[1]),int(AR[2]),int(AR[3]),AR[5]
def carica(nome,fine):       # le due animazioni, prese dai loro file: qui si monta soltanto
    s=open(f'hyrox/{nome}.py').read(); s=s[:s.index(fine)].replace("F.logo(f,175,250,190); ","").replace("F.logo(f,990,240,190,destra=True); ",""); v=sys.argv; sys.argv=[nome,SC_,'0','1','x']; d={'__name__':nome}; exec(s,d); sys.argv=v; return d
WB=carica('wall','if A==0')
J=json.load(open('hyrox/tempi.json')); T,W,FI=J['T'],J['W'],J['FINE']; w=lambda k,i:W[k][i]; PK=(190,70,255); CI=(254,205,57); G=WB['G']
TA=[T[k][0]-.28 for k in 'bcdefg']; DU=.34      # i passaggi: una riga bianca che scorre, mai uno stacco secco. Corsa quando si parla di corsa, l'esercizio quando arriva la stazione (Davide)
NC=3; COLPO=[G[i][0]+G[i][4][2] for i in (2,5,8,11)]      # quando la palla tocca il bersaglio, nel tempo dell'animazione
IN=dict(c=COLPO[NC]-w('c',13)-.1)
import film2 as C; RU=np.load('hyrox/runner.npz'); RZ=RU['z'].astype(np.float32); RP=RU['p']; RZ[...,:3][RZ[...,3]<10]=255; sys.path.insert(0,'hyrox'); import testa as TT; import arena; RZ=np.stack([TT.scarpe(z) for z in RZ]); C.G_.fotogramma=lambda u,m,vel=1:(lambda i:(RZ[i],)+tuple(float(v) for v in RP[i]))(round((u%1)*26)%26)      # il runner vestito come l'uomo degli esercizi (runner.py)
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
RI=[('a','SLITTA',89,19),('b','VOGATORE',38,14),('c','WALL BALL',204,11),('d','AFFONDI',136,2),('e','CORSA',612,5)]
def barre(f,k,t):
    for n,(q,nome,s,i) in enumerate(RI):
        if q>k or t<w(q,i)-.1: continue
        u=t-w(q,i)+.1; h=mo(u/(.35 if s<100 else .8)); y=478+n*68; L=450*s/612*h; c=CI if n<2 else PK; l=font(42).getlength(nome)/K; testo(f,[(nome,BI)],90+l/2,y,42,a=mo(u/.15),bordo=7)
        pill(f,372+L/2,y,max(6,L),32,c,1); z='38 SEC' if s<60 else mmss(s*h); l=font(46).getlength(z)/K; testo(f,[(z,c)],372+L+22+l/2,y,46,a=mo(u/.15),bordo=7)
SL=np.load('hyrox/spinge_t.npy')
GA,GB=(int(v) for v in np.load('hyrox/spinge_giro.npy')); VS=SL[-1,1]/(len(SL)-1)      # la clip dura 5 secondi: da GB torna a GA, due pose uguali (giro_slitta.py)
def slitta(t):      # la spinta (spinge.py): il pavimento scorre quanto il piede appoggiato
    i=max(0,int(t*60)); p=i*VS; i=i if i<GB else GA+(i-GA)%(GB-GA); f=C.fondo(p*1.04*.3/(C.VEL*.22),540,1540,1.25,(165,25,215)).astype(np.float32)
    for j in range(-1,8): pill(f,(j*190-p*1.04)%(190*8)-120,1602,92,14,(150,60,170),.8)
    omb(f,560,1538,430,True); spr(f,cv2.imread(f'hyrox/q/{int(SL[i,0]):03d}.png',-1).astype(np.float32),602,633,540,1542,1.04); return f
def scena(k,t):
    if k=='a': f=slitta(t)      # si apre con la slitta, la piu' dinamica (Davide)
    elif k=='c': f=WB['scena'](max(0,t+IN[k])).astype(np.float32)
    elif k=='b': f=vogatore(t-T['b'][0]+.28)
    elif k=='d': f=affondi(t-T['d'][0]+.28)
    else: f=corsa(t,.9,1330 if k=='g' else 1540,.86 if k=='g' else 1.05)
    if k in 'abcdef': barre(f,k,t)
    if k=='g':
        e=t-w('g',6)+.1
        if e>0:
            s=el(e); b=1+.02*math.sin(t*6); logo(f,540,1462,400,max(.05,s)); alone(f,540,1580,190,RO,.35); pill(f,540,1580,740*s*b,150*s*b,RO,1,BI); testo(f,[('BETA GRATUITA',BI)],540,1575,70,sc=max(.1,s*b),bordo=0); testo(f,[('LINK IN BIO',BI)],540,1698,60,a=mo((t-w('g',11)+.05)/.2),bordo=8)
    if k in 'abcdef':
        for y,z in ((1650,"Distacco medio tra chi chiude entro l'ora e gli altri. Slitta: solo spinta"),(1684,'67.370 gare Pro uomini. Sports 2026, 14, 552')): l=font(25).getlength(z)/K; testo(f,[(z,BI)],72+l/2,y,25,bordo=4,a=mo((t-w('a',19)+.1)/.3))
    return f
CAP=dict(a="STAI *ROVINANDO*@2|IL TUO *HYROX*@3|E TI SPIEGO *PERCHÉ*@4|TI AMMAZZI@2|SULLA *SLITTA*@2|COME *TUTTI*@2|MA LA *SPINTA* VALE@4|*UN MINUTO E MEZZO*@4",b="TI AMMAZZI@2|SUL *VOGATORE*@2|MA TRA CHI CHIUDE@4|*SOTTO L'ORA*@2|E GLI ALTRI@3|BALLANO@1|*38 SECONDI*@2",c='I *MINUTI VERI*@3|STANNO DOVE@2|IL PESO SEMBRA@3|*LEGGERO*@1|*WALL BALL*@2|PIÙ DI *TRE*@3',d='GLI *AFFONDI*@2|PIÙ DI *DUE*@3',e='E LA *CORSA*@3|A *PESO ZERO*@3|*DIECI MINUTI*@1',f='È LÌ CHE SI@4|*GUADAGNA*@1|*DAVVERO*@1',g='*MANDALO*@1|AL TUO COMPAGNO@3|DI *HYROX*@2|@8')
CA=[]
for k,s in CAP.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA[0][0]=-1
def quadro(t):
    arena.ORA[0]=t      # il pubblico si muove anche quando il pavimento sta fermo
    n=sum(t>=q for q in TA); K_='abcdefg'; f=scena(K_[n],t)
    if n and n!=5 and t<TA[n-1]+DU:      # la quinta e' corsa su corsa: continua
        h=mo((t-TA[n-1])/DU); p=scena(K_[n-1],t); d=int(WW*(1-h)); f=np.hstack([p[:,:d],f[:,d:]]); f=np.ascontiguousarray(f); l=max(1,int(5*K)); f[:,max(0,d-l):d+l]=255
    c0,s,k=next((c for c in reversed(CA) if c[0]-.06<=t),CA[0]); e=t-c0+.06
    if s: pa=[(p,(CI if s.startswith(('*MANDALO','*38','*UN MINUTO')) or 'SLITTA' in s or 'VOGATORE' in s or 'SPINTA' in s else PK) if i%2 else BI) for i,p in enumerate(s.split('*')) if p]; L=sum(font(104).getlength(p) for p,_ in pa)/K; m=min(104,104*930/L); testo(f,pa,540,345,m,a=cl(e*12+.2),sc=.86+.14*ez(e*7),bordo=11)
    if t<w('g',6)-.1: logo(f,175,236,190)
    return np.clip(f,0,255).astype(np.uint8)
if __name__=='__main__':
    if A==0: json.dump(dict(tagli=TA[:4]+TA[5:],colpi=[c-IN['c'] for c in COLPO if TA[1]+.2<c-IN['c']<TA[2]]),open('hyrox/colpi.json','w')); print(open('hyrox/colpi.json').read(),IN,COLPO,FI); sys.exit()
    if U.endswith('.png'): q=[quadro(float(t)) for t in AR[6].split(',')]; m=(len(q)+1)//2; q+=[q[-1]*0]*(2*m-len(q)); cv2.imwrite(U,np.vstack([np.hstack(q[:m]),np.hstack(q[m:])])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r','30','-i','-','-c:v','libx264','-preset','veryfast','-crf','12',U],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(quadro(n/30).tobytes())
    p.stdin.close(); p.wait()
