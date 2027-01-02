# la testa del vogatore (codino) su wall ball, affondi e runner.   hyrox/testa.py -> hyrox/testa.png, hyrox/testa_w.npy, hyrox/testa_v2.npy; poi metti(z,n,'w'|'v2')
import cv2,numpy as np,sys
OX,OY=100.,96.      # l'orecchio nella testa nuova
def bordo(f,bg,B):      # il contorno pulito: nell'orlo si toglie il colore dello sfondo B e si mette quello della figura accanto
    fg=(~bg).astype(np.uint8); nu=cv2.erode(fg,np.ones((3,3),np.uint8)); nu=cv2.erode(nu,cv2.getStructuringElement(cv2.MORPH_CROSS,(3,3))); _,l=cv2.distanceTransformWithLabels(1-nu,cv2.DIST_L2,5,labelType=cv2.DIST_LABEL_PIXEL); co=np.zeros((l.max()+1,3),np.float32); co[l[nu>0]]=f[nu>0]; F=co[l]
    d=F-B; a=np.clip(((f-B)*d).sum(2)/np.maximum((d*d).sum(2),1),0,1); a=np.where(nu>0,1,np.where(cv2.dilate(fg,np.ones((3,3),np.uint8))>0,np.clip((a-.12)/.76,0,1),0)); o=(nu==0)[...,None]; return np.dstack([np.where(o,F,f),a*255])
CIUFFO=[(203,301),(206,318),(211,338),(209,352),(206,366),(150,372),(145,325),(178,314)]      # il ciuffo basso sotto la coda: via (Davide)
BAFFO=[(363,459),(410,464),(410,490),(354,490),(359,474)]      # la riga sul collo, sotto il mento: nella sagoma nera sembrava un baffo (Davide)
FRONTE=[(403,205),(416,202),(440,206),(462,209),(471,216),(475,232),(474,263),(402,263),(399,238),(400,216)]      # le ciocche sulla fronte: via (Davide)
def prepara():
    b=cv2.imread('hyrox/m/081.png')[:,::-1][62:262,137:337].astype(np.float32); l=np.zeros((200,200),np.uint8); cv2.line(l,(126,127),(146,118),255,4); b=cv2.inpaint(b.astype(np.uint8),l,3,cv2.INPAINT_TELEA).astype(np.float32)
    b=cv2.resize(b,None,fx=3,fy=3,interpolation=cv2.INTER_CUBIC).clip(0,255); B=np.array((158,158,158),np.float32); q=(np.abs(b-B).max(2)<30).astype(np.uint8); n,l,s,_=cv2.connectedComponentsWithStats(q,connectivity=4); q=np.isin(l,[j for j in range(1,n) if s[j,4]>1500])      # le fessure fra le ciocche si chiudono: da piccole sembravano buchi
    z=bordo(b,q,B); L=z[...,:3].mean(2); S=z[...,:3].max(2)-z[...,:3].min(2); yy,xx=np.mgrid[:600,:600]; co=((xx<222)&(yy<345)&(S<30)&(L>70)).astype(np.uint8); co=cv2.dilate(co,np.ones((5,5),np.uint8)); z[...,:3]=cv2.inpaint(z[...,:3].clip(0,255).astype(np.uint8),co,5,cv2.INPAINT_TELEA)
    w=cv2.imread('hyrox/w/005.png')[135:150,615:640].reshape(-1,3).astype(np.float32); pe=np.median(w[w[:,2]>200],0); q=z[240:330,375:435,:3].reshape(-1,3); pn=np.median(q[q[:,2]>200],0); print('pelle',pe,pn); k=np.clip((z[...,2]-120)/90,0,1)[...,None]; z[...,:3]=z[...,:3]*(1-k+k*pe/pn)
    m=np.zeros((600,600),np.uint8); cv2.fillPoly(m,[np.array(FRONTE,np.int32)],255); m=cv2.GaussianBlur(m,(0,0),1.6).astype(np.float32)[...,None]/255; z[...,:3]=z[...,:3]*(1-m)+np.median(z[262:270,410:465,:3].reshape(-1,3),0)*m
    su=[(20,90),(100,30),(200,10),(430,10),(640,60),(640,440),(530,552),(410,552)]      # dal disegno ingrandito quattro volte; corta per chi ha gia' il suo collo, lunga per il runner
    for nome,giu in (('testa',[(385,530),(300,490),(250,440),(215,405),(185,402),(120,400),(20,330)]),('testa_r',[(330,545),(270,505),(165,476),(120,476),(120,400),(20,330)])):
        m=np.zeros((600,600),np.uint8); cv2.fillPoly(m,[np.array([((x/4+20)*3,(y/4+20)*3) for x,y in su+giu],np.int32)],255); cv2.fillPoly(m,[np.array(CIUFFO,np.int32)],0); cv2.fillPoly(m,[np.array(BAFFO,np.int32)],0); c=z.copy(); c[...,3]*=cv2.GaussianBlur(m,(0,0),1.5).astype(np.float32)/255; c[...,:3][c[...,3]<1]=c[...,:3][c[...,3]>=1].mean(0); cv2.imwrite(f'hyrox/{nome}.png',cv2.GaussianBlur(c,(0,0),1.1).clip(0,255).astype(np.uint8))      # tre volte piu' grande del vero
    c=cv2.imread('hyrox/testa_r.png',-1).astype(np.float32); a=c[...,3:]/255; cv2.imwrite('hyrox/t2.png',(c[...,:3]*a+np.float32((150,30,170))*(1-a)).astype(np.uint8))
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
    n,l,s,_=cv2.connectedComponentsWithStats(q.astype(np.uint8)); chiari=np.bincount(l[q&(V>165)],minlength=n); ok=(chiari>25); ok[0]=False; o=ok[l].astype(np.uint8); E_=lambda k:cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(k,k)); o=cv2.dilate(cv2.morphologyEx(cv2.morphologyEx(o,cv2.MORPH_CLOSE,E_(7)),cv2.MORPH_OPEN,E_(13)),E_(13)); l=np.where(o>0,l,0); m=cv2.GaussianBlur(ok[l].astype(np.float32),(0,0),.6)[...,None]
    u=b.mean(2)/255; c=np.dstack([np.interp(u,(.2,.5,.8,1),k) for k in ((70,175,254,255),(38,120,205,236),(8,22,57,150))]); z=z.copy(); z[...,:3]=b*(1-m)+c*m; return z
_t={}
def trasf(ex,ey,ang,s,rot): th=np.deg2rad(ang+rot); s=s/3; c,n=np.cos(th)*s,np.sin(th)*s; return np.float32([[c,n,ex-c*OX*3-n*OY*3],[-n,c,ey+n*OX*3-c*OY*3]])
def metti(z,n,d,S=.75,ROT=10):
    if d not in _t:
        from scipy.ndimage import gaussian_filter1d as gf,median_filter as mf
        R=np.load(f'hyrox/testa_{d}.npy'); _t[d]=(cv2.imread('hyrox/testa.png',-1).astype(np.float32),gf(mf(R[:,1],5),2),gf(mf(R[:,2],3),.8),gf(mf(R[:,3],3),.8))
    TE,A,X,Y=_t[d]; ex,ey,a=X[n],Y[n],A[n]; th=np.deg2rad(a); c,s=np.cos(th),np.sin(th); H,W=z.shape[:2]; yy,xx=np.mgrid[:H,:W]; v=(xx-ex)*s+(yy-ey)*c
    P=np.stack([ex+VE[:,0]*c+VE[:,1]*s,ey-VE[:,0]*s+VE[:,1]*c],1); m=np.zeros((H,W),np.uint8); cv2.fillPoly(m,[np.int32(P.round())],255); m=cv2.dilate(m,np.ones((5,5),np.uint8)).astype(np.float32)/255
    if d=='v2': m*=(v<8.5)
    m=cv2.GaussianBlur(m,(0,0),.7); h=cv2.warpAffine(TE,trasf(ex,ey,a,S,ROT),(W,H),flags=cv2.INTER_LINEAR).clip(0,255); z=z.copy(); z[...,3]*=1-m
    az=z[...,3:]/255; ah=h[...,3:]/255; o=az+ah*(1-az); z[...,:3]=(z[...,:3]*az+h[...,:3]*ah*(1-az))/np.maximum(o,1e-3); z[...,3]=o[...,0]*255; return scarpe(z)
def chiave(n,d): b=cv2.imread(f'hyrox/{d}/{n+1:03d}.png').astype(np.float32); m=np.maximum(b[...,0],b[...,2]); e=b[...,1]-m; b[...,1]=np.minimum(b[...,1],m+6); return np.dstack([b,(1-np.clip((e-14)/46,0,1))*255])
if __name__=='__main__':
    prepara()      # con un argomento rifa solo la testa, non le posizioni
    O=[]
    for d,ns in (('w',(4,20,49,70,104)),('v2',(122,140,160,180,200))):
        for n in ns: z=metti(chiave(n,d),n,d); q=z[...,3:]/255; X=int(np.load(f'hyrox/testa_{d}.npy')[n,2]); O.append((z[...,:3]*q+np.float32((150,30,170))*(1-q))[40:360,X-130:X+170].astype(np.uint8))
    cv2.imwrite('hyrox/t1.png',cv2.resize(np.vstack([np.hstack(O[:5]),np.hstack(O[5:])]),None,fx=1.3,fy=1.3,interpolation=cv2.INTER_CUBIC))
