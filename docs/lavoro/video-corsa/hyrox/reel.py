# reel Hyrox «Parti troppo forte», solo wall ball e affondi: hyrox/reel.py da a passo scala uscita [secondi,...]   (dalla cartella corsa)
import sys,os,json,math,subprocess; AR=sys.argv[:]; DA,A,PS,SC_,U=int(AR[1]),int(AR[2]),int(AR[3]),AR[4],AR[5]; sys.argv=['film.py','0','0','1',SC_,'x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import numpy as np,cv2,film as F
from film import *
DA,A,PS,U=int(AR[1]),int(AR[2]),int(AR[3]),AR[5]
def carica(nome,fine):       # le due animazioni, prese dai loro file: qui si monta soltanto
    s=open(f'hyrox/{nome}.py').read(); s=s[:s.index(fine)].replace("F.logo(f,175,250,190); ","").replace("F.logo(f,990,240,190,destra=True); ",""); v=sys.argv; sys.argv=[nome,SC_,'0','1','x']; d={'__name__':nome}; exec(s,d); sys.argv=v; return d
WB=carica('wall','if A==0'); AF=carica('passi_sul_posto',"if U.endswith('.png'): cv2")
J=json.load(open('hyrox/tempi.json')); T,W,FI=J['T'],J['W'],J['FINE']; w=lambda k,i:W[k][i]; PK=(190,70,255); CI=(254,205,57); G=WB['G']
TA=[T[k][0]-.28 for k in 'cdefg']; DU=.34      # i passaggi: una riga bianca che scorre, mai uno stacco secco. Corsa quando si parla di corsa, l'esercizio quando arriva la stazione (Davide)
COLPO=[G[i][0]+G[i][4][2] for i in (2,5,8,11)]      # quando la palla tocca il bersaglio, nel tempo dell'animazione
IN=dict(e=COLPO[1]-w('e',4)-.1)
import film2 as C; RU=np.load('hyrox/runner.npz'); RZ=RU['z'].astype(np.float32); RP=RU['p']; RZ[...,:3][RZ[...,3]<10]=255; C.G_.fotogramma=lambda u,m,vel=1:(lambda i:(RZ[i],)+tuple(float(v) for v in RP[i]))(round((u%1)*26)%26)      # il runner vestito come l'uomo degli esercizi (runner.py)
def corsa(t,vel,te,sc):
    f=C.fondo(t*vel,500,te,sc*1.2,(165,25,215)).astype(np.float32); s=t*560*vel
    for j in range(-1,8): pill(f,(j*190-s)%(190*8)-120,te+62,92,14,(150,60,170),.8)
    omb(f,500,te,200,True); corri(f,t*1.42*vel,1,500,te,sc,K,du=.044); return f
def affondi(t,te,s): AF['TE'],AF['S']=te,s; return AF['scena'](t).astype(np.float32)
mmss=lambda s:f'{int(s)//60}:{int(s)%60:02d}'
def scena(k,t):
    if k=='e': f=WB['scena'](max(0,t+IN[k])).astype(np.float32)
    elif k=='c': f=affondi(t-T['c'][0]+.5,1540,1.34)
    else: f=corsa(t,.80 if k=='d' else .9 if k in 'fg' else 1.,1330 if k=='g' else 1540,.86 if k=='g' else 1.05)
    if k in 'bd':
        a_=w('b',3) if k=='b' else T['d'][0]-.6; e=mo((t-a_+.1)/.2)
        if e>0:
            b_=w('d',0); h=mo((t-b_)/1.1) if k=='d' else 0; testo(f,[('CORSA 8' if k=='d' else 'CORSA 1',PK if k=='d' else CI)],540,475,46,a=e,bordo=7); testo(f,[(mmss(223+42*h),BI)],540,592,180,sc=max(.1,el(t-a_+.1)),bordo=0); q=w('d',6)+.3
            testo(f,[('AL CHILOMETRO',BI)],540,712,42,a=e*(1-mo((t-q+.1)/.1)) if k=='d' else e,bordo=7)
            if k=='d' and t>q: s=el(t-q); pill(f,540,715,410*s,78*s,RO,1,BI); testo(f,[('+42 SECONDI',BI)],540,712,48,sc=max(.1,s),bordo=0)
    if k=='g':
        e=t-w('g',6)+.1
        if e>0:
            s=el(e); b=1+.02*math.sin(t*6); logo(f,540,1462,400,max(.05,s)); alone(f,540,1580,190,RO,.35); pill(f,540,1580,740*s*b,150*s*b,RO,1,BI); testo(f,[('BETA GRATUITA',BI)],540,1575,70,sc=max(.1,s*b),bordo=0); testo(f,[('LINK IN BIO',BI)],540,1698,60,a=mo((t-w('g',11)+.05)/.2),bordo=8)
    if k in FO and t>T[k][0]: testo(f,[(FO[k],BI)],480,1672,27,bordo=4,a=mo((t-T[k][0])/.3))
    return f
FO=dict(b='Gutiérrez-Hellín 2026: 24 atleti Pro, Madrid 2025',d='Gutiérrez-Hellín 2026: 24 atleti Pro, Madrid 2025')
CAP=dict(a="NELL'*HYROX*@1|PARTI *TROPPO FORTE*@3",b='I *PRO* CORRONO@3|IL *PRIMO* CHILOMETRO@7',c='POI LE *STAZIONI*@3|E IL *FIATO* SE NE VA@6',d="RIPARTONO *PIÙ LENTI*@3|*L'OTTAVO* È A 4:25@6",e='E MANCANO ANCORA@3|I *WALL BALL*@3',f='PARTI PIÙ *CONTROLLATO*@3|E *ALLENA* LA CORSA@4|*DOPO LA STAZIONE*@3',g='*MANDALO*@1|AL TUO COMPAGNO@3|DI *HYROX*@2|@8')
CA=[]
for k,s in CAP.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA[0][0]=-1
def quadro(t):
    n=sum(t>=q for q in TA); K_='bcdefg'; f=scena('a' if t<T['b'][0]-.1 else K_[n],t)
    if n and t<TA[n-1]+DU:
        h=mo((t-TA[n-1])/DU); p=scena(K_[n-1],t); d=int(WW*(1-h)); f=np.hstack([p[:,:d],f[:,d:]]); f=np.ascontiguousarray(f); l=max(1,int(5*K)); f[:,max(0,d-l):d+l]=255
    c0,s,k=next((c for c in reversed(CA) if c[0]-.06<=t),CA[0]); e=t-c0+.06
    if s: pa=[(p,(CI if k in 'f' or s.startswith('*M') else PK) if i%2 else BI) for i,p in enumerate(s.split('*')) if p]; L=sum(font(104).getlength(p) for p,_ in pa)/K; m=min(104,104*930/L); testo(f,pa,540,345,m,a=cl(e*12+.2),sc=.86+.14*ez(e*7),bordo=11)
    if t<w('g',6)-.1: logo(f,175,236,190)
    return np.clip(f,0,255).astype(np.uint8)
if __name__=='__main__':
    if A==0: json.dump(dict(tagli=TA,colpi=[w('e',4)+.1]),open('hyrox/colpi.json','w')); print(open('hyrox/colpi.json').read(),IN,COLPO,FI); sys.exit()
    if U.endswith('.png'): q=[quadro(float(t)) for t in AR[6].split(',')]; m=(len(q)+1)//2; q+=[q[-1]*0]*(2*m-len(q)); cv2.imwrite(U,np.vstack([np.hstack(q[:m]),np.hstack(q[m:])])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r','30','-i','-','-c:v','libx264','-preset','veryfast','-crf','12',U],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(quadro(n/30).tobytes())
    p.stdin.close(); p.wait()
