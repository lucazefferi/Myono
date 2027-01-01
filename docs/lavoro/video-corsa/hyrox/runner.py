# il runner della corsa vestito come l'uomo degli esercizi: canotta e pantaloncini neri, braccia e gambe di pelle, la sua testa.   hyrox/runner.py -> hyrox/runner.npy (26 disegni)
import sys,os; os.environ['MAGLIA']='nera'; sys.argv=['film.py','0','0','1','1','x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import cv2,json,numpy as np,film2 as C,gemini as G
OR=json.load(open('hyrox/orli.json'))
ly=lambda a,b,v:(lambda k:k*k*(3-2*k))(np.clip((v-a)/(b-a),0,1)); BL=lambda z,s:cv2.GaussianBlur(z.astype(np.float32),(0,0),s); EL=lambda n:cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(n,n))
LUCE,OMBRA,RIGA=np.array([163,207,250],np.float32),np.array([112,160,214],np.float32),np.array([38,52,78],np.float32)
# la testa: fotogramma 5 del wall ball, dal collo in su
t=cv2.imread('hyrox/w/005.png').astype(np.float32); m=np.maximum(t[...,0],t[...,2]); a=1-np.clip((t[...,1]-m-14)/46,0,1); t[...,1]=np.minimum(t[...,1],m+4); TE=np.dstack([t,a*255])[80:200,560:720]
E0=(607-560,150-80)      # l'orecchio, nella testa
yt,xt=np.mgrid[0:120,0:160]; TE[...,3]*=(yt+80<192)
def orecchio(b):        # l'auricolare giallo
    h=cv2.cvtColor(b[:150].clip(0,255).astype(np.uint8),cv2.COLOR_BGR2HSV); q=((h[...,0]>18)&(h[...,0]<34)&(h[...,1]>150)&(h[...,2]>150)).astype(np.uint8); n,l,s,c=cv2.connectedComponentsWithStats(q); j=[i for i in range(1,n) if s[i,4]>12 and c[i][1]<135]; return np.mean([c[i] for i in j],0) if j else None
B=[C._fo(i/26,1) for i in range(26)]; EA=np.array([orecchio(r[0][...,:3]) if orecchio(r[0][...,:3]) is not None else (np.nan,np.nan) for r in B]); print('orecchio',EA.round().tolist())
for c in (0,1): v=EA[:,c]; md=np.nanmedian(v); k=np.flatnonzero(~np.isnan(v)&(abs(v-md)<30)); EA[:,c]=np.interp(np.arange(26),k,v[k],period=26)
EA=(np.roll(EA,1,0)+2*EA+np.roll(EA,-1,0))/4; O=[]
for i,r in enumerate(B):
    b=r[0][...,:3].copy(); z=C.ciano(i/26,1)[0].copy(); al=z[...,3]; V=b.max(2); ex,ey=EA[i]; yy,xx=G.yy,G.xx
    h_=np.array(OR['orlo'][i],float); orl=np.interp(xx[0],h_[:,0],h_[:,1],left=h_[0,1]+6,right=0)[None]; x0,y0,x1,y1=OR['vita'][i]; vita=y0+(xx-x0)*(y1-y0)/(x1-x0)-13; pant=(yy>vita)&(yy<orl)
    if str(i) in OR['mano']: mx,my=OR['mano'][str(i)]; pant&=((xx-mx)/21)**2+((yy-my)/18)**2>1
    p=((V<92)&(al>90)&(yy>ey+48)&~pant).astype(np.uint8); n,l,s,_=cv2.connectedComponentsWithStats(p); p=np.isin(l,[j for j in range(1,n) if s[j,4]>140]).astype(np.uint8); p=cv2.morphologyEx(p,cv2.MORPH_OPEN,EL(3)); hsv=cv2.cvtColor(b.clip(0,255).astype(np.uint8),cv2.COLOR_BGR2HSV); ch=cv2.morphologyEx(p,cv2.MORPH_CLOSE,EL(13)); p=(p|(ch&(yy>orl+2)&(yy>vita+30)&(yy<590)&(hsv[...,1]<70)&(al>60)&~pant)).astype(np.uint8)      # le schegge chiare dentro le gambe
    n,l,s,_=cv2.connectedComponentsWithStats(1-p); [p.__setitem__(l==j,1) for j in range(1,n) if s[j,4]<160 and (V[l==j]<86).mean()>.9]
    L=cv2.bilateralFilter(V.astype(np.float32),5,14,3); k=p>0; giu=yy>vita+8
    col=np.zeros_like(b)
    for zona in (k&giu,k&~giu):
        if zona.sum()<50: continue
        q=np.percentile(L[zona],[12,60]); u=ly(q[0]+(q[1]-q[0])*.25,q[0]+(q[1]-q[0])*.75,L)[...,None]; c=OMBRA*(1-u)+LUCE*u; r_=(1-ly(5,13,L))[...,None]*.85; c=c*(1-r_)+RIGA*r_; col[zona]=c[zona]
    vera=((b[...,2]>150)&(b[...,2]-b[...,0]>30)&(b[...,1]-b[...,0]>8)&(hsv[...,0]<17)).astype(np.uint8); vera=cv2.dilate(cv2.morphologyEx(vera,cv2.MORPH_OPEN,EL(3)),EL(9)); bordo=cv2.morphologyEx(p,cv2.MORPH_GRADIENT,EL(3))*p*(1-vera); w=BL(p,.7)[...,None]; w_=BL(bordo,.6)[...,None]*.8; col=cv2.inpaint(col.clip(0,255).astype(np.uint8),((p==0)&(cv2.dilate(p,EL(5))>0)).astype(np.uint8),3,cv2.INPAINT_TELEA).astype(np.float32); col=col*(1-w_)+RIGA*w_; z[...,:3]=z[...,:3]*(1-w)+col*w
    gi=((cv2.dilate(p,EL(5))>0)&(cv2.dilate(cv2.erode(vera,EL(9)),EL(7))>0)&(yy<ey+150)&(xx<ex)).astype(np.uint8); z[...,:3]=cv2.inpaint(z[...,:3].clip(0,255).astype(np.uint8),gi,4,cv2.INPAINT_TELEA).astype(np.float32)      # la riga dove finiva la manica
    # via cappello, occhiali e capelli; poi la testa nuova appoggiata sull'orecchio
    d=(yy<ey+27)|((yy<ey+46)&(xx>ex+14)&(yy<ey+62-(xx-ex)*.5)); z[...,3]=np.where(d,0,z[...,3])
    s=1.06; T=np.float32([[s,0,ex-4-E0[0]*s],[0,s,ey-2-E0[1]*s]]); h=cv2.warpAffine(TE,T,(z.shape[1],z.shape[0]),flags=cv2.INTER_CUBIC).clip(0,255); q=h[...,3:]/255; sopra=np.clip((ey+36-yy)/5,0,1)[...,None]; az=z[...,3:]/255; ah=h[...,3:]/255; qs=ah*np.maximum(sopra,1-az); z[...,:3]=z[...,:3]*(1-qs)+h[...,:3]*qs; z[...,3]=np.maximum(z[...,3],h[...,3]); O.append(z)
np.savez_compressed('hyrox/runner.npz',z=np.array(O).clip(0,255).astype(np.uint8),p=np.array([r[1:4] for r in B],np.float32))
g=[]
for i in range(1,26,2): a=O[i][...,3:]/255; g.append((O[i][...,:3]*a+np.array([170,30,190])*(1-a))[20:,30:500])
cv2.imwrite('hyrox/r_p.png',cv2.resize(np.vstack([np.hstack(g[:6]),np.hstack(g[6:12])]).astype(np.uint8),None,fx=.9,fy=.9,interpolation=cv2.INTER_AREA))
