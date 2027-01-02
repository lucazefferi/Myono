# il vogatore senza il ciuffo basso sotto la coda e senza il capello storto davanti alla fronte (Davide): l'orecchio seguito fotogramma per fotogramma.   hyrox/ciuffo.py [prova]
import cv2,numpy as np,os,sys,shutil; from scipy.ndimage import gaussian_filter1d as gf,median_filter as mf
D,S='hyrox/k_m2/','hyrox/k_m2_prima/'; os.path.isdir(S) or shutil.copytree(D,S); N=238; B=np.array((178,170,175),np.float32); E=lambda k:cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(k,k))
L=[cv2.imread(f'{S}{i:03d}.png',-1).astype(np.float32) for i in range(N)]; su=lambda z:(z[...,:3]*(z[...,3:]/255)+B*(1-z[...,3:]/255)).astype(np.uint8)
def cima(z): al=z[...,3]>128; y=np.flatnonzero(al.sum(1)>12)[0]; return int(np.flatnonzero(al[y:y+12].any(0)).mean()),y
x,y=cima(L[60]); EX,EY=x-90+77.5,y-15+75.; t=su(L[60]); MO={}
for a in np.arange(-12,46.1,2): M=cv2.getRotationMatrix2D((EX,EY),-a,1); m=cv2.warpAffine(t,M,t.shape[1::-1]); MO[a]=m[int(EY)-24:int(EY)+25,int(EX)-22:int(EX)+30]
R=[]
for z in L:
    x,y=cima(z); x0,y0=max(0,x-110),max(0,y-5); q=su(z)[y0:y0+170,x0:x0+220]; best=(-1,)
    for a,m in MO.items():
        _,v,_,p=cv2.minMaxLoc(cv2.matchTemplate(q,m,cv2.TM_CCOEFF_NORMED))
        if v>best[0]: best=(v,a,p[0]+x0+22+EX%1,p[1]+y0+24+EY%1)
    R.append(best)
R=np.array(R); print('minimo',R[:,0].min().round(2),'angoli',R[:,1].min(),R[:,1].max()); A,X,Y=gf(mf(R[:,1],7),1.5),gf(mf(R[:,2],3),.6),gf(mf(R[:,3],3),.6)
P=(np.array([(200,303),(206,318),(211,338),(209,352),(206,364),(150,368),(140,325),(178,314)],float)-(300,288))/3*.95
F=np.array([(33,-26),(40,-27.5),(47,-26),(53,-23.5),(56,-20),(56,-12),(55.5,-5),(36,-5),(31,-9),(33,-18)],float)
PELLE=np.median(L[60][int(EY)-10:int(EY)-3,int(EX)+38:int(EX)+50,:3].reshape(-1,3),0)
def via(i):
    z=L[i].copy(); th=np.deg2rad(A[i]); c,s=np.cos(th),np.sin(th); q=np.stack([X[i]+P[:,0]*c-P[:,1]*s,Y[i]+P[:,0]*s+P[:,1]*c],1); m=np.zeros(z.shape[:2],np.uint8); cv2.fillPoly(m,[np.int32((q*16).round())],255,cv2.LINE_AA,4)
    V=z[...,:3].max(2); pelle=cv2.morphologyEx(((V>150)&(z[...,3]>150)).astype(np.uint8),cv2.MORPH_OPEN,E(5)); m=cv2.GaussianBlur(m.astype(np.float32)/255*(1-pelle),(0,0),.7); z[...,3]*=1-m
    q=np.stack([X[i]+F[:,0]*c-F[:,1]*s,Y[i]+F[:,0]*s+F[:,1]*c],1); m=np.zeros(z.shape[:2],np.uint8); cv2.fillPoly(m,[np.int32((q*16).round())],255,cv2.LINE_AA,4); m=cv2.GaussianBlur(m.astype(np.float32)/255,(0,0),.7)[...,None]; z[...,:3]=z[...,:3]*(1-m)+PELLE*m
    al=(z[...,3]>20).astype(np.uint8); o=cv2.dilate(cv2.morphologyEx((z[...,3]>128).astype(np.uint8),cv2.MORPH_OPEN,E(9)),E(5)); yy,xx=np.mgrid[:z.shape[0],:z.shape[1]]; u=(xx-X[i])*c+(yy-Y[i])*s; v=-(xx-X[i])*s+(yy-Y[i])*c; z[(al>0)&(o==0)&(u>42)&(u<130)&(v>-50)&(v<34),3]=0; return z
if len(sys.argv)<2:
    for i in range(N): cv2.imwrite(f'{D}{i:03d}.png',via(i).clip(0,255).astype(np.uint8),[cv2.IMWRITE_PNG_COMPRESSION,1])
g=[]
for i in range(0,238,10): z=su(via(i)); x,y=cima(L[i]); g.append(cv2.resize(z[y-15:y+105,x-90:x+60],(300,240))); cv2.putText(g[-1],str(i),(4,20),0,.6,(0,0,255),2)
cv2.imwrite('hyrox/f2.png',np.vstack([np.hstack(g[i:i+6]) for i in range(0,24,6)]))
