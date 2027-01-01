# affondi (e slitta) di Gemini: l'uomo sta sul posto e il pavimento scorre quanto il piede appoggiato.   hyrox/passi_sul_posto.py scala da a uscita
import sys,os,subprocess; SC_,DA,A,U=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]),sys.argv[4]; sys.argv=['film.py','0','0','1',SC_,'x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import cv2,numpy as np,film2 as C,film as F; sys.path.insert(0,'hyrox'); import testa as TT      # la testa col codino, uguale in tutte le scene
K=F.K; S=1.42; TE=1540; XU=500; D='hyrox/v2/'; VI=(165,25,215)
def chiave(n): b=cv2.imread(f'{D}{n+1:03d}.png').astype(np.float32); m=np.maximum(b[...,0],b[...,2]); e=b[...,1]-m; b[...,1]=np.minimum(b[...,1],m+6); return np.dstack([b,(1-np.clip((e-14)/46,0,1))*255])
if not os.path.exists(D+'giro.npy'):
    Z={n:cv2.resize(chiave(n)[...,3],None,fx=.25,fy=.25,interpolation=cv2.INTER_AREA) for n in range(112,212)}
    d,a,b=min((np.abs(Z[i]-Z[j]).mean(),i,j) for i in range(116,132) for j in range(194,210)); print('giro',a,b,round(float(d),2)); X=[]; x=None
    for n in range(a,b+1):
        z=chiave(n)[...,3]; y=np.nonzero(z[:,300:900].max(1)>128)[0].max(); t=(z[y-22:y+1]>128).max(0).astype(np.uint8); k,l,st,ce=cv2.connectedComponentsWithStats(t[None]); c=[ce[j][0] for j in range(1,k) if st[j,2]>18]
        if x is None: x=max(c)
        else:
            q=min(c,key=lambda v:abs(v-x))
            if max(c)-q>150 and n-a>30 and not any(v[2] for v in X): X.append((n,q-x if abs(q-x)<40 else 0,1)); x=max(c); continue      # l'altro piede tocca terra davanti: da qui comanda lui
            X.append((n,q-x if abs(q-x)<40 else 0,0)); x=q
    np.save(D+'giro.npy',np.array([[a,b,0]]+[list(v) for v in X],float)); print([round(v[1]) for v in X])
g=np.load(D+'giro.npy'); IN,FI=int(g[0,0]),int(g[0,1]); v=np.maximum(0,-g[1:,1]); v=np.convolve(np.r_[v[-2:],v,v[:2]],np.ones(5)/5,'valid')*S; CU=np.r_[0,np.cumsum(v)]; N=FI-IN
if A==0 and __name__=='__main__' and not U.endswith('.png'): print(N,CU[-1]); sys.exit()
Y0=int(np.median([np.nonzero(chiave(n)[:,300:900,3].max(1)>128)[0].max() for n in range(IN,FI,9)]))
def scena(t):
    q=t*24; gi,r=divmod(q,N); i=int(r); s=CU[-1]*gi+CU[i]+(CU[min(i+1,N)]-CU[i])*(r-i); f=C.fondo(s*.3/(C.VEL*.22),XU,TE,1.25,VI)
    for j in range(-1,8): X=(j*190-s)%(190*8)-120; F.pill(f,X,TE+62,92,14,(150,60,170),.8)
    F.omb(f,XU,TE,250,True); F.spr(f,TT.metti(chiave(IN+i),IN+i,'v2'),612,Y0,XU,TE+4,S); F.logo(f,990,240,190,destra=True); return np.clip(f,0,255).astype(np.uint8)
if U.endswith('.png'): cv2.imwrite(U,np.hstack([scena(k/24) for k in range(0,N+9,9)])); sys.exit()
p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{F.WW}x{F.HH}','-r','30','-i','-','-c:v','libx264','-crf','20','-pix_fmt','yuv420p',U],stdin=subprocess.PIPE)
for n in range(DA,A): p.stdin.write(scena(n/30).tobytes())
p.stdin.close(); p.wait()
