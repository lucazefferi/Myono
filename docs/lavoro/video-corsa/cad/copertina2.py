# copertina del reel sulla cadenza, sul modello di copertina.py: cad/copertina2.py scala uscita.jpg   (dalla cartella corsa)
import sys,os; A=sys.argv; sys.argv=['film.py','0','0','1',A[1],'x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import cv2,numpy as np,film2 as C,film as F
TIT=('CADENZA *BASSA*?','STAI CORRENDO MALE'); LAR=905; MASSIMO=(112,96); Y=(393,500); TERRA=1665; X,SC=485,1.675
G=C.G_; vec=G.fotogramma
def pulita(u,m,vel=1): r=vec(u,m,vel); o=C._fo(u,m,vel); z=r[0].copy(); z[...,3]=o[0][...,3]; return (z,)+tuple(r[1:])      # su fondo chiaro bastano i bordi originali: niente suole riempite
G.fotogramma=pulita; F.NOTTE=False; f=F.porto(0); F.scorre(f,300,TERRA,1,F.K); F.omb(f,575,TERRA,260,True); P=F.corri(f,0,1,X,TERRA,SC,F.K,du=.001)
k=SC*G.SG; K=F.K; HH,WW=f.shape[:2]; base=f.copy(); nero=np.clip((125-cv2.medianBlur(np.clip(f,0,255).astype(np.uint8),5).max(2).astype(np.float32))/40,0,1); nero=cv2.morphologyEx(nero,cv2.MORPH_CLOSE,np.ones((int(15*K),)*2,np.uint8))
for du in (1,0):                  # le gambe rosse dal ginocchio alla caviglia, come nel reel
    kx,ky,cx,cy=C.GL[0][du][0]; q=lambda a,b:np.array((X+(a-G.HX)*k,TERRA+(b-G.SUO)*k)); g,c=q(kx,ky),q(cx,cy); d=c-g; L=np.hypot(*d); d=d/L; n=np.array((-d[1],d[0])); pr=((-.14,24,24),(.12,26,28),(.35,25,34),(.6,22,28),(.85,20,20),(1.06,19,19)); m=np.zeros((HH,WW),np.float32)
    cv2.fillPoly(m,[np.round(np.array([g+d*L*z-n*a*k*.9 for z,a,h in pr]+[g+d*L*z+n*h*k*.9 for z,a,h in pr[::-1]])*K*16).astype(np.int32)],1.,cv2.LINE_AA,4)
    F.met(f,np.array([45,35,250],np.float32),cv2.GaussianBlur(m,(0,0),15*k*K)*(1-nero)*.34); v=(cv2.GaussianBlur(m,(0,0),3*k*K)*nero)[...,None]; lu=np.minimum(base.mean(2)/42.,2.2); f[:]=f*(1-v)+np.clip(np.dstack([22+20*lu,14+16*lu,196+34*lu]),0,255)*v
    for p in (g,c): F.cerchio(f,p[0],p[1],27*k,(40,30,250),5.5*k,1)

for riga,n,y in zip(TIT,MASSIMO,Y):
    parti=[(t,F.RO if i%2 else F.BI) for i,t in enumerate(riga.split('*')) if t]; n=min(n,n*LAR/(sum(F.font(n).getlength(t) for t,_ in parti)/F.K)); F.testo(f,parti,540,y,n,bordo=14)
F.logo(f,540,296,260); cv2.imwrite(A[2],np.clip(f,0,255).astype(np.uint8),[cv2.IMWRITE_JPEG_QUALITY,98,cv2.IMWRITE_JPEG_SAMPLING_FACTOR,cv2.IMWRITE_JPEG_SAMPLING_FACTOR_444])
