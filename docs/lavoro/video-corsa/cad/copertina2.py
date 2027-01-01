# copertina del reel sulla cadenza, sfondo viola con i palazzi come nel reel (Davide): cad/copertina2.py scala uscita.jpg   (dalla cartella corsa)
import sys,os; A=sys.argv; sys.argv=['film.py','0','0','1',A[1],'x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import cv2,numpy as np,film2 as C,film as F
TIT=('CADENZA *BASSA*?','STAI CORRENDO MALE'); LAR=905; MASSIMO=(112,96); Y=(393,500); TERRA=1665; X,SC=485,1.675
G=C.G_; vec=G.fotogramma
def liscia(u,m,vel=1): q=vec(u,m,vel); z=q[0].astype(np.float32); z[...,3]=np.clip((cv2.GaussianBlur(z[...,3],(0,0),1.5)-150)*1.7+110,0,255); return (z.astype(q[0].dtype),)+tuple(q[1:])      # contorni morbidi: la figura in copertina e' grande
G.fotogramma=liscia
F.NOTTE=True; f=C.fondo(0,X,TERRA,SC,(165,25,215)).copy(); C.impronte(f,0,0,X,TERRA,SC,C.PK); vuoto=f.copy(); P=F.corri(f,0,1,X,TERRA,SC,F.K,du=.001)
su=np.array([(1190,3290),(1234,3312),(1246,3323),(1295,3328),(1372,3328),(1440,3317),(1500,3301),(1545,3281),(1580,3256),(1606,3226),(1660,3226),(1660,3420),(1190,3420)],np.float32)/2; m=np.zeros(f.shape[:2],np.float32); cv2.fillPoly(m,[np.round(su*F.K*16).astype(np.int32)],1.,cv2.LINE_AA,4); m=cv2.GaussianBlur(m,(0,0),.8*F.K)[...,None]; om=vuoto.copy(); F.omb(om,705,TERRA-4,70,True); f[:]=f*(1-m)+om*m      # la suola che appoggia, senza dentini
sp=np.array([(1190,325),(1210,390),(1100,480),(985,485),(1018,435),(1068,383),(1120,345)],np.float32)/4+(660,1380); sp/=2; m=np.zeros(f.shape[:2],np.float32); cv2.fillPoly(m,[np.round(sp*F.K*16).astype(np.int32)],1.,cv2.LINE_AA,4); m=cv2.GaussianBlur(m,(0,0),1.1*F.K)[...,None]; f[:]=f*(1-m)+np.array([165,212,254],np.float32)*m      # un buco del ritaglio sulla spalla
k=SC*G.SG; K=F.K; HH,WW=f.shape[:2]; base=f.copy(); nero=np.clip((125-cv2.medianBlur(np.clip(f,0,255).astype(np.uint8),5).max(2).astype(np.float32))/40,0,1); nero*=np.clip(np.abs(f-vuoto).max(2)/14,0,1); nero=cv2.morphologyEx(nero,cv2.MORPH_CLOSE,np.ones((int(15*K),)*2,np.uint8))
for du in (1,0):                  # le gambe rosse dal ginocchio alla caviglia, come nel reel
    kx,ky,cx,cy=C.GL[0][du][0]; q=lambda a,b:np.array((X+(a-G.HX)*k,TERRA+(b-G.SUO)*k)); g,c=q(kx,ky),q(cx,cy); d=c-g; L=np.hypot(*d); d=d/L; n=np.array((-d[1],d[0])); pr=((-.14,24,24),(.12,26,28),(.35,25,34),(.6,22,28),(.85,20,20),(1.06,19,19)); m=np.zeros((HH,WW),np.float32)
    cv2.fillPoly(m,[np.round(np.array([g+d*L*z-n*a*k*.9 for z,a,h in pr]+[g+d*L*z+n*h*k*.9 for z,a,h in pr[::-1]])*K*16).astype(np.int32)],1.,cv2.LINE_AA,4)
    F.met(f,np.array([45,35,250],np.float32),cv2.GaussianBlur(m,(0,0),15*k*K)*(1-nero)*.34); v=(cv2.GaussianBlur(m,(0,0),3*k*K)*nero)[...,None]; lu=np.minimum(base.mean(2)/42.,2.2); f[:]=f*(1-v)+np.clip(np.dstack([22+20*lu,14+16*lu,196+34*lu]),0,255)*v
    for p in (g,c): F.cerchio(f,p[0],p[1],27*k,(40,30,250),5.5*k,1)

for riga,n,y in zip(TIT,MASSIMO,Y):
    parti=[(t,C.PK if i%2 else F.BI) for i,t in enumerate(riga.split('*')) if t]; n=min(n,n*LAR/(sum(F.font(n).getlength(t) for t,_ in parti)/F.K)); F.testo(f,parti,540,y,n,bordo=14)
F.logo(f,540,296,260); cv2.imwrite(A[2],np.clip(f,0,255).astype(np.uint8),[cv2.IMWRITE_JPEG_QUALITY,98,cv2.IMWRITE_JPEG_SAMPLING_FACTOR,cv2.IMWRITE_JPEG_SAMPLING_FACTOR_444])
