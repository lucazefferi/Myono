# Passo corto: le gambe del disegno mosse come una marionetta (anca, ginocchio, caviglia), senza ridisegnare niente
import numpy as np,cv2
im=cv2.imread('orig.png'); out=im.copy()
ss=lambda x:np.clip(x,0,1)**2*(3-2*np.clip(x,0,1))
def rot(d):   # d gradi: positivo porta la gamba avanti (verso destra)
    a=np.radians(d); c,s=np.cos(a),np.sin(a); return np.array([[c,s],[-s,c]])
def seg(P,a,b):
    v=b-a; L=np.linalg.norm(v); t=(P-a)@v/L; k=np.clip(t,0,L); return t,L,np.linalg.norm(P-a-k[:,None]*v/L,axis=1)
def campo(P,gambe):
    D=[];Q=[]
    for g in gambe:
        h,k,c=[np.array(g[n],float) for n in 'hkc']; an=lambda v:np.degrees(np.arctan2(v[0],v[1]))
        A,B,F=rot(g['coscia']-an(k-h)),rot(g['gamba']-an(c-k)),rot(g['piede']); k2=h+A@(k-h); c2=k2+B@(c-k); print('caviglia rispetto all\'anca: %d -> %d, altezza %d -> %d'%(c[0]-h[0],c2[0]-h[0],c[1],c2[1]))
        t1,L1,d1=seg(P,h,k); t2,L2,d2=seg(P,k,c); f=np.array(g['punta'],float); _,_,d3=seg(P,c,f)
        w1=ss((t1-.05*L1)/(.55*L1))*ss((P[:,1]-512)/45); w2=ss((t2+22)/44)*(t1>L1*.5); w3=ss((t2-L2+16)/32)*(t1>L1*.5)
        p=P+w1[:,None]*(h+(P-h)@A.T-P); p=p+w2[:,None]*(k2+(P-k)@B.T-p); p=p+w3[:,None]*(c2+(P-c)@F.T-p); Q.append(p); D.append(np.minimum(np.minimum(d1,d2),d3))
    if len(Q)==1: return Q[0]
    w=ss((D[1]-D[0])/36+.5)[:,None]; return Q[0]*w+Q[1]*(1-w)
_,LAB=cv2.connectedComponents((im.min(2)<225).astype(np.uint8))
def figura(x0,y0,x1,y1,gambe,G=4):
    # solo la figura del bacino, non i vicini; la maglia copre la figura e un margine di pochi pixel
    hx,hy=map(int,gambe[0]['h']); ma=(LAB==LAB[hy,hx]).astype(np.uint8); ma=cv2.dilate(ma,np.ones((5,5),np.uint8)); s=np.where(ma[...,None]>0,im,np.uint8(253)); vic=cv2.dilate(ma,np.ones((9,9),np.uint8))
    xs=np.arange(x0,x1+1,G); ys=np.arange(y0,y1+1,G); gx,gy=np.meshgrid(xs,ys); P=np.stack([gx.ravel(),gy.ravel()],1).astype(float); q=campo(P,gambe).reshape(len(ys),len(xs),2); P=P.reshape(len(ys),len(xs),2)
    K=2; H,W=(y1-y0+60)*K,(x1-x0+80)*K; O=np.array([x0-40,y0]); C=np.full((H,W,3),253,np.uint8); S2=s
    for b in range(len(ys)-1):
        for a in range(len(xs)-1):
            if not vic[ys[b]:ys[b]+G+1,xs[a]:xs[a]+G+1].any(): continue
            for tr in (((b,a),(b,a+1),(b+1,a)),((b,a+1),(b+1,a+1),(b+1,a))):
                p=np.array([P[t] for t in tr]); d=(np.array([q[t] for t in tr])-O)*K; lo=np.floor(d.min(0)).astype(int); hi=np.ceil(d.max(0)).astype(int)+1; lo=np.maximum(lo,0); hi=np.minimum(hi,[W,H])
                if (hi<=lo).any(): continue
                X,Y=np.meshgrid(np.arange(lo[0],hi[0]),np.arange(lo[1],hi[1])); M=np.array([d[1]-d[0],d[2]-d[0]]).T; det=np.linalg.det(M)
                if abs(det)<1e-6: continue
                uv=np.stack([X-d[0,0],Y-d[0,1]],-1)@np.linalg.inv(M).T; ok=(uv[...,0]>=-.03)&(uv[...,1]>=-.03)&(uv.sum(-1)<=1.03)
                src=(p[0]+uv@np.array([p[1]-p[0],p[2]-p[0]])).astype(np.float32); col=cv2.remap(S2,src[...,0],src[...,1],cv2.INTER_CUBIC,borderMode=cv2.BORDER_REPLICATE)
                z=C[lo[1]:hi[1],lo[0]:hi[0]]; me=ok&(col.sum(-1,dtype=int)<z.sum(-1,dtype=int)); z[me]=col[me]
    C=cv2.resize(C,(W//K,H//K),interpolation=cv2.INTER_AREA); R=out[y0:y1+60,max(0,x0-40):x1+40]; C=C[:,max(0,40-x0):]; h,w=R.shape[:2]; al=(cv2.dilate(ma,np.ones((15,15),np.uint8))>0)&((LAB==0)|(ma>0)); m2=al[y0:y1+60,max(0,x0-40):x1+40]; R[m2]=253; C=C[:h,:w]; u=C.min(2)<250; R[u]=np.minimum(R,C)[u]
dav=dict; fermo=lambda h,k,c,p:dav(h=h,k=k,c=c,punta=p,coscia=np.degrees(np.arctan2(k[0]-h[0],k[1]-h[1])),gamba=np.degrees(np.arctan2(c[0]-k[0],c[1]-k[1])),piede=0)
figura(20,470,412,900,[dav(h=(245,545),k=(300,670),c=(302,830),punta=(370,855),coscia=20,gamba=-12,piede=0),fermo((215,545),(215,680),(95,665),(55,725))])
figura(712,470,1125,900,[dav(h=(925,545),k=(885,675),c=(780,795),punta=(795,865),coscia=-10,gamba=-40,piede=15),fermo((965,540),(1080,615),(970,725),(980,800))])
figura(1752,470,2280,900,[dav(h=(2010,545),k=(2115,665),c=(2150,810),punta=(2230,820),coscia=31,gamba=-19,piede=-11),dav(h=(1985,555),k=(1932,685),c=(1812,775),punta=(1795,850),coscia=-12,gamba=-62,piede=-8)])
cv2.imwrite('corretta.png',out)
print('fuori dalle gambe, pixel cambiati:',int((np.abs(out[:470].astype(int)-im[:470])>12).any(2).sum()))
r=np.vstack([im[190:900],out[190:900]]).copy()
for riga in (0,710): # filo a piombo dal bacino sui due appoggi
    for x in (245,2010):
        for y in range(330,690,18): cv2.line(r,(x,riga+y),(x,riga+y+9),(60,60,235),3,cv2.LINE_AA)
cv2.imwrite('confronto.png',r); cv2.imwrite('conf.png',cv2.resize(r,None,fx=.87,fy=.87,interpolation=cv2.INTER_AREA))
z=[out[470:900,a:b] for a,b in ((20,420),(700,1110),(1745,2275))]; cv2.imwrite('zoom.png',cv2.resize(np.hstack(z),None,fx=1.45,fy=1.45,interpolation=cv2.INTER_CUBIC))
