# la testa del vogatore (codino) su wall ball, affondi e runner.   hyrox/testa.py -> hyrox/testa.png, hyrox/testa_w.npy, hyrox/testa_v2.npy; poi metti(z,n,'w'|'v2')
import cv2,numpy as np,sys
OX,OY=114.,81.      # l'orecchio nella testa nuova
def prepara():
    import importlib; sys.path.insert(0,'hyrox'); import rema
    b=rema.fai(118,0)[70:270,210:410].astype(np.float32); yy,xx=np.mgrid[:200,:200]
    l=np.zeros((200,200),np.uint8); cv2.line(l,(138,115),(160,106),255,4); b[...,:3]=cv2.inpaint(b[...,:3].astype(np.uint8),l,3,cv2.INPAINT_TELEA)
    P=np.array([(40,40),(90,10),(190,10),(190,118),(165,142),(136,142),(122,136),(108,132),(92,114),(80,101),(40,97)],np.int32); m=np.zeros((200,200),np.uint8); cv2.fillPoly(m,[P],255); b[...,3]*=cv2.GaussianBlur(m,(0,0),1).astype(np.float32)/255
    # la pelle piu' chiara, come quella degli altri disegni
    w=cv2.imread('hyrox/w/005.png').astype(np.float32); pe=np.median(w[135:150,615:640].reshape(-1,3)[w[135:150,615:640].reshape(-1,3)[:,2]>200],0); q=b[60:95,130:150,:3].reshape(-1,3); pn=np.median(q[q[:,2]>200],0); print('pelle',pe,pn); k=np.clip((b[...,2]-120)/90,0,1)[...,None]; b[...,:3]=b[...,:3]*(1-k+k*pe/pn)
    cv2.imwrite('hyrox/testa.png',b.clip(0,255).astype(np.uint8))
    if len(sys.argv)>1: return
    EX,EY=607.5,150.; t=cv2.imread('hyrox/w/005.png')
    for d,N,x0,y0 in (('w',240,440,20),('v2',240,420,20)):
        R=[]; MO={}
        for a in np.arange(-16,16.1,2): M=cv2.getRotationMatrix2D((EX,EY),a,1); MO[a]=cv2.warpAffine(t,M,(1280,720),borderValue=(68,210,52))[94:156,578:654]
        for n in range(N):
            z=cv2.imread(f'hyrox/{d}/{n+1:03d}.png')[y0:y0+420,x0:x0+460]; best=(-1,)
            for a,m in MO.items():
                r=cv2.matchTemplate(z,m,cv2.TM_CCOEFF_NORMED); _,v,_,p=cv2.minMaxLoc(r)
                if v>best[0]: best=(v,a,p[0]+x0+EX-578,p[1]+y0+EY-94)
            R.append(best)
        R=np.array(R); np.save(f'hyrox/testa_{d}.npy',R); print(d,'minimo',R[:,0].min().round(2),R[:,0].argmin(),'angoli',R[:,1].min(),R[:,1].max())
VE=np.array([(588,168),(580,140),(577,110),(596,93),(632,93),(650,102),(650,123),(656,157),(648,184),(635,186),(623,179),(615,164),(608,163),(598,168)],float)-(607.5,150)
def scarpe(z,zona=None):      # le scarpe bianche diventano ciano, con le loro ombre (Davide); zona: dove cercarle, se c'e' altro di chiaro
    b=z[...,:3]; V=b.max(2); S=(V-b.min(2))/np.maximum(V,1); q=(S<.24)&(V>72)&(z[...,3]>40); q[:int(z.shape[0]*.5)]=False
    if zona is not None: p=np.zeros(V.shape,np.uint8); cv2.fillPoly(p,[np.array(zona,np.int32)],1); q&=p>0
    n,l,s,_=cv2.connectedComponentsWithStats(q.astype(np.uint8)); chiari=np.bincount(l[q&(V>165)],minlength=n); ok=(chiari>25); ok[0]=False; m=cv2.GaussianBlur(ok[l].astype(np.float32),(0,0),.6)[...,None]
    u=b.mean(2)/255; c=np.dstack([np.interp(u,(.2,.5,.8,1),k) for k in ((70,175,254,255),(38,120,205,236),(8,22,57,150))]); z=z.copy(); z[...,:3]=b*(1-m)+c*m; return z
_t={}
def trasf(ex,ey,ang,s,rot): th=np.deg2rad(ang+rot); c,n=np.cos(th)*s,np.sin(th)*s; return np.float32([[c,n,ex-c*OX-n*OY],[-n,c,ey+n*OX-c*OY]])
def metti(z,n,d,S=.75,ROT=10):
    if d not in _t:
        from scipy.ndimage import gaussian_filter1d as gf,median_filter as mf
        R=np.load(f'hyrox/testa_{d}.npy'); _t[d]=(cv2.imread('hyrox/testa.png',-1).astype(np.float32),gf(mf(R[:,1],5),2),gf(mf(R[:,2],3),.8),gf(mf(R[:,3],3),.8))
    TE,A,X,Y=_t[d]; ex,ey,a=X[n],Y[n],A[n]; th=np.deg2rad(a); c,s=np.cos(th),np.sin(th); H,W=z.shape[:2]; yy,xx=np.mgrid[:H,:W]; v=(xx-ex)*s+(yy-ey)*c
    P=np.stack([ex+VE[:,0]*c+VE[:,1]*s,ey-VE[:,0]*s+VE[:,1]*c],1); m=np.zeros((H,W),np.uint8); cv2.fillPoly(m,[np.int32(P.round())],255); m=cv2.dilate(m,np.ones((5,5),np.uint8)).astype(np.float32)/255
    if d=='v2': m*=(v<8.5)
    m=cv2.GaussianBlur(m,(0,0),.7); h=cv2.warpAffine(TE,trasf(ex,ey,a,S,ROT),(W,H),flags=cv2.INTER_AREA if S<1 else cv2.INTER_CUBIC).clip(0,255); z=z.copy(); z[...,3]*=1-m
    az=z[...,3:]/255; ah=h[...,3:]/255; o=az+ah*(1-az); z[...,:3]=(z[...,:3]*az+h[...,:3]*ah*(1-az))/np.maximum(o,1e-3); z[...,3]=o[...,0]*255; return scarpe(z)
def chiave(n,d): b=cv2.imread(f'hyrox/{d}/{n+1:03d}.png').astype(np.float32); m=np.maximum(b[...,0],b[...,2]); e=b[...,1]-m; b[...,1]=np.minimum(b[...,1],m+6); return np.dstack([b,(1-np.clip((e-14)/46,0,1))*255])
if __name__=='__main__':
    prepara()      # con un argomento rifa solo la testa, non le posizioni
    O=[]
    for d,ns in (('w',(4,20,49,70,104)),('v2',(122,140,160,180,200))):
        for n in ns: z=metti(chiave(n,d),n,d); q=z[...,3:]/255; X=int(np.load(f'hyrox/testa_{d}.npy')[n,2]); O.append((z[...,:3]*q+np.float32((150,30,170))*(1-q))[40:360,X-130:X+170].astype(np.uint8))
    cv2.imwrite('hyrox/t1.png',cv2.resize(np.vstack([np.hstack(O[:5]),np.hstack(O[5:])]),None,fx=1.3,fy=1.3,interpolation=cv2.INTER_CUBIC))
