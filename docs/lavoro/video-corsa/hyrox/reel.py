# reel Hyrox «Parti troppo forte», solo wall ball e affondi: hyrox/reel.py da a passo scala uscita [secondi,...]   (dalla cartella corsa)
import sys,os,json,math,subprocess; AR=sys.argv[:]; DA,A,PS,SC_,U=int(AR[1]),int(AR[2]),int(AR[3]),AR[4],AR[5]; sys.argv=['film.py','0','0','1',SC_,'x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import numpy as np,cv2,film as F
from film import *
DA,A,PS,U=int(AR[1]),int(AR[2]),int(AR[3]),AR[5]
def carica(nome,fine):       # le due animazioni, prese dai loro file: qui si monta soltanto
    s=open(f'hyrox/{nome}.py').read(); s=s[:s.index(fine)].replace("F.logo(f,175,250,190); ","").replace("F.logo(f,990,240,190,destra=True); ",""); v=sys.argv; sys.argv=[nome,SC_,'0','1','x']; d={'__name__':nome}; exec(s,d); sys.argv=v; return d
WB=carica('wall','if A==0'); AF=carica('passi_sul_posto',"if U.endswith('.png'): cv2")
J=json.load(open('hyrox/tempi.json')); T,W,FI=J['T'],J['W'],J['FINE']; w=lambda k,i:W[k][i]; PK=(190,70,255); CI=(254,205,57); G=WB['G']
TA=[T[k][0]-.28 for k in 'bcdef']; DU=.34      # i cinque passaggi: una riga bianca che scorre, mai uno stacco secco
COLPO=[G[i][0]+G[i][4][2] for i in (2,5,8,11)]      # quando la palla tocca il bersaglio, nel tempo dell'animazione
IN=dict(a=COLPO[0]-T['a'][1]+.1,c=G[3][0]+.1-TA[1],e=G[6][0]+.1-TA[3])      # inizio dell'animazione in ogni scena; nella prima la palla arriva su «forte»
def affondi(t,te,s): AF['TE'],AF['S']=te,s; return AF['scena'](t).astype(np.float32)
mmss=lambda s:f'{int(s)//60}:{int(s)%60:02d}'
def scena(k,t):
    if k in 'ace': f=WB['scena'](max(0,t+IN[k])).astype(np.float32)
    else: f=affondi(t*1.0,1330 if k=='f' else 1540,1.06 if k=='f' else 1.34)
    if k=='b':
        a,b=w('b',5),w('b',11); e=mo((t-a+.1)/.2)
        if e>0:
            h=mo((t-b)/.9); c=PK if h>0 else BI; testo(f,[('CORSA 8' if t>b else 'CORSA 1',CI if t<=b else PK)],540,475,46,a=e,bordo=7); testo(f,[(mmss(223+42*h),BI)],540,592,180,sc=max(.1,el(t-a+.1)),bordo=0); testo(f,[('AL CHILOMETRO',BI)],540,712,42,a=e*(1-mo((t-w('b',13)+.15)/.1)),bordo=7)
            q=w('b',13)-.05
            if t>q: s=el(t-q); pill(f,540,715,410*s,78*s,RO,1,BI); testo(f,[('+42 SECONDI',BI)],540,712,48,sc=max(.1,s),bordo=0)
    if k=='d':
        for i,(s,a,l) in enumerate((('PRIMA CORSA',w('d',3),.62),('ULTIMA CORSA',w('d',6),.62))):
            e=ez((t-a)/.4); y=560+150*i
            if e<=0: continue
            testo(f,[(s,BI)],540,y-52,44,a=e,bordo=7); pill(f,540,y+14,760,40,(70,50,58),e); v=760*l*e; h=ez((t-w('d',9))/.6) if i else 0
            if h>0: x2=160+v+190*h; pill(f,(160+x2)/2,y+14,x2-160,40,PK,1)
            pill(f,160+v/2,y+14,max(40,v),40,CI,e)
    if k=='f':
        e=t-w('f',6)+.1
        if e>0:
            s=el(e); b=1+.02*math.sin(t*6); logo(f,540,1462,400,max(.05,s)); alone(f,540,1580,190,RO,.35); pill(f,540,1580,740*s*b,150*s*b,RO,1,BI); testo(f,[('BETA GRATUITA',BI)],540,1575,70,sc=max(.1,s*b),bordo=0); testo(f,[('LINK IN BIO',BI)],540,1698,60,a=mo((t-w('f',11)+.05)/.2),bordo=8)
    if k in FO and t>T[k][0]: testo(f,[(FO[k],BI)],480,1672,27,bordo=4,a=mo((t-T[k][0])/.3))
    return f
FO=dict(b='Gutiérrez-Hellín 2026: 24 atleti Pro, Madrid 2025',c='Applied Sciences 2026: i migliori 50 Pro, 2018-2024')
CAP=dict(a="NELL'*HYROX*@1|PARTI *TROPPO FORTE*@3",b='PERFINO I *PRO*@4|IL *PRIMO* CHILOMETRO@3|QUASI IN *SOGLIA*@3|E *ALL\'OTTAVO*@2|*PERDONO* 42 SECONDI@3',c='I *MIGLIORI* DI OGGI@4|SONO *PIÙ VELOCI*@3|E HANNO UN RITMO@4|*PIÙ COSTANTE*@2',d='CONFRONTA@1|LA TUA *PRIMA* CORSA@4|CON *L\'ULTIMA*@2|LÌ VEDI *QUANTO CEDI*@4',e='PARTI PIÙ *CONTROLLATO*@3|E *ALLENA*@2|IL CHILOMETRO@2|*DOPO LA STAZIONE*@3',f='*MANDALO*@1|AL TUO COMPAGNO@3|DI *HYROX*@2|@8')
CA=[]
for k,s in CAP.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA[0][0]=-1
def quadro(t):
    n=sum(t>=q for q in TA); K_='abcdef'; f=scena(K_[n],t)
    if n and t<TA[n-1]+DU:
        h=mo((t-TA[n-1])/DU); p=scena(K_[n-1],t); d=int(WW*(1-h)); f=np.hstack([p[:,:d],f[:,d:]]); f=np.ascontiguousarray(f); l=max(1,int(5*K)); f[:,max(0,d-l):d+l]=255
    c0,s,k=next((c for c in reversed(CA) if c[0]-.06<=t),CA[0]); e=t-c0+.06
    if s: pa=[(p,(CI if k in 'ce' or s.startswith('*M') else PK) if i%2 else BI) for i,p in enumerate(s.split('*')) if p]; L=sum(font(104).getlength(p) for p,_ in pa)/K; m=min(104,104*930/L); testo(f,pa,540,345,m,a=cl(e*12+.2),sc=.86+.14*ez(e*7),bordo=11)
    if t<w('f',6)-.1: logo(f,175,236,190)
    return np.clip(f,0,255).astype(np.uint8)
if __name__=='__main__':
    if A==0: json.dump(dict(tagli=TA,colpi=[round(c-IN[k],3) for k,(a,b) in dict(a=(0,TA[0]),c=(TA[1],TA[2]),e=(TA[3],TA[4])).items() for c in COLPO if a<c-IN[k]<b+.2]),open('hyrox/colpi.json','w')); print(open('hyrox/colpi.json').read(),'margine e',WB['FINE']-TA[4]-DU-IN['e'],'fot',int(FI*30)); sys.exit()
    if U.endswith('.png'): q=[quadro(float(t)) for t in AR[6].split(',')]; m=(len(q)+1)//2; q+=[q[-1]*0]*(2*m-len(q)); cv2.imwrite(U,np.vstack([np.hstack(q[:m]),np.hstack(q[m:])])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r','30','-i','-','-c:v','libx264','-preset','veryfast','-crf','12',U],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(quadro(n/30).tobytes())
    p.stdin.close(); p.wait()
