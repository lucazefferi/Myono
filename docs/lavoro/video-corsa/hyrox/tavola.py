# tavola delle sei scene del reel Hyrox, con il runner anime del reel sulla cadenza: hyrox/tavola.py uscita.png   (dalla cartella corsa)
import sys,os; U=sys.argv[1]; sys.argv=['film.py','0','0','1','.5','x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import cv2,numpy as np,film2 as C,film as F
K=F.K; PK,CI,BI=C.PK,C.CI,F.BI; VI,BL=(165,25,215),(200,140,20); GR=(120,100,110)
def T(f,s,x,y,n,c=PK,lar=930,b=11): p=[(q,c if i%2 else BI) for i,q in enumerate(s.split('*')) if q]; L=sum(F.font(n).getlength(q) for q,_ in p)/K; F.testo(f,p,x,y,min(n,n*lar/L),bordo=b)
def base(x,te,sc,c,t): f=C.fondo(t,x,te,sc,c); C.impronte(f,t,0 if c==VI else 1,x,te,sc,PK if c==VI else CI); return f
def run(f,u,x,te,sc,m=1): F.corri(f,u,m,x,te,sc,K,du=.03)
def logo(f): F.logo(f,990,240,190,destra=True)
def spezza(a,b): d=int(1035*K); f=np.ascontiguousarray(np.vstack([a[:d],b[d:]])); f[d-2:d+2]=255; return f
def linea(f,P,c): F.linea(f,P,(20,8,12),26); F.linea(f,P,c,14)
S=[]
# 1 apertura: il ritmo del primo chilometro
f=base(420,1560,1.32,VI,0); T(f,'3:43',540,585,370,b=0); run(f,.0,420,1560,1.32); T(f,'AL CHILOMETRO',800,815,43,b=7); T(f,'PARTI *TROPPO FORTE*',540,345,104); logo(f); S.append(f)
# 2 il contatore sale fino all'ottava corsa
f=base(420,1560,1.32,VI,.9); T(f,'4:25',540,585,370,b=0); run(f,.55,420,1560,1.32); T(f,'CORSA 8',830,815,50,b=7); F.pill(f,800,960,400,120,F.RO); T(f,'+42 SECONDI',800,957,50,lar=350,b=0); T(f,'ANCHE I *PRO* CALANO',540,345,104); T(f,'Gutiérrez-Hellín 2026: 24 uomini Pro in gara',480,1672,27,b=4); logo(f); S.append(f)
# 3 crollo contro ritmo costante
a=base(270,985,.8,VI,.2); run(a,.3,270,985,.8); T(a,'RITMO CHE CROLLA',745,560,46,lar=470,b=7); linea(a,[(540,670),(640,690),(740,730),(840,800),(940,900)],PK); T(a,'I MIGLIORI: *COSTANTI*',540,345,104,c=CI); logo(a)
b=base(270,1590,.8,BL,.2); run(b,.3,270,1590,.8,0); T(b,'RITMO COSTANTE',745,1165,46,lar=470,b=7); linea(b,[(540,1300),(640,1304),(740,1310),(840,1316),(940,1324)],CI); S.append(spezza(a,b))
# 4 la prova da fare sui propri tempi
a=base(270,985,.8,VI,.5); run(a,.62,270,985,.8); T(a,'CORSA 1',745,600,84,lar=440,b=8); T(a,'IL TUO TEMPO',745,700,42,b=6); T(a,'CONFRONTA *LE TUE*',540,345,104); logo(a)
b=base(270,1590,.8,BL,.5); run(b,.62,270,1590,.8,0); T(b,'CORSA 8',745,1205,84,lar=440,b=8); T(b,'QUANTO PERDI?',745,1305,42,c=CI,b=6); S.append(spezza(a,b))
# 5 stazione, un chilometro, di nuovo
f=base(420,1560,1.32,BL,.3); run(f,.2,420,1560,1.32,0); T(f,'ALLENA IL KM *DOPO*',540,345,104,c=CI)
for i,(s,c) in enumerate((('STAZIONE',GR),('1 KM',CI),('STAZIONE',GR),('1 KM',CI))): F.pill(f,800,760+150*i,390,112,c); T(f,s,800,757+150*i,54,lar=330,b=0)
T(f,'PRIMO KM PIÙ CONTROLLATO',540,505,62,b=8); logo(f); S.append(f)
# 6 chiusura
f=base(430,1330,1.02,BL,.6); T(f,'COSTANTE',540,480,230,lar=900,b=0); run(f,.4,430,1330,1.02,0); F.logo(f,540,1462,400); F.pill(f,540,1580,740,150,F.RO,1,BI); T(f,'BETA GRATUITA',540,1575,70,b=0); T(f,'LINK IN BIO',540,1698,60,b=8); S.append(f)
S=[np.clip(s,0,255).astype(np.uint8) for s in S]; v=np.full((960,12,3),20,np.uint8); R=[np.hstack([S[0+i],v,S[1+i],v,S[2+i]]) for i in (0,3)]; o=np.full((14,R[0].shape[1],3),20,np.uint8); cv2.imwrite(U,np.vstack([R[0],o,R[1]]))
