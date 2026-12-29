import cv2,numpy as np
K=6; H=480; im=cv2.imread('Side_Lateral_Raise-1.webp'); b=im.astype(int); bg=((b[...,0]>195)&(b[...,1]>150)&(b[...,2]>135)&(b[...,0]-b[...,2]>12)); n,l=cv2.connectedComponents(bg.astype(np.uint8),connectivity=4); out=np.zeros((H,H),np.uint8)
for i in set(l[0])|set(l[:,0])|set(l[:,-1])|{l[250,240],l[430,240],l[380,240]}:
    if i: out[l==i]=1
big=cv2.resize(im,None,fx=K,fy=K,interpolation=cv2.INTER_CUBIC); big=cv2.medianBlur(big,9); big=cv2.bilateralFilter(big,13,34,9); s=cv2.GaussianBlur(big,(0,0),4.5); big=np.clip(big.astype(float)*2.0-s.astype(float),0,255).astype(np.uint8)
a=cv2.GaussianBlur(cv2.resize((1-out)*255,None,fx=K,fy=K,interpolation=cv2.INTER_CUBIC),(0,0),6); a=np.clip((a.astype(float)-165)*6,0,255); B=np.dstack([big,a]).astype(np.uint8); yy,xx=np.mgrid[0:H*K,0:H*K]/K
P=lambda p:cv2.fillPoly(np.zeros((H*K,H*K),np.uint8),[np.int32(np.array(p)*K)],1).astype(bool)
sx=P([(0,60),(150,60),(178,96),(190,99.5),(200,104),(205,112),(205.5,120),(203,135),(199,151),(192,152),(160,160),(0,190)]); gom=np.hypot(xx-134,yy-121)<15.5
SU=sx&((xx>134)|gom); AV=sx&((xx<134)|gom)&(xx>99); MA=sx&(xx<107)
def salva(nome,m,I=B,q=[2,90]):
    z=I.copy(); z[...,3]=(z[...,3]*np.clip(cv2.GaussianBlur(m.astype(np.float32),(0,0),1.4),0,1)).astype(np.uint8); cv2.imwrite(nome+'.webp',z,[cv2.IMWRITE_WEBP_QUALITY,95])
for q,m in (('su',SU),('av',AV),('ma',MA)): salva(q+'0',m); salva(q+'1',m[:,::-1])
C=B.copy(); C[...,3]=(C[...,3]*np.clip(cv2.GaussianBlur((~sx&~sx[:,::-1]).astype(np.float32),(0,0),1.4),0,1)).astype(np.uint8)
ss=lambda a,b,x:(lambda u:u*u*(3-2*u))(np.clip((x-a)/(b-a),0,1)); wx=ss(16,38,np.abs(xx-240)); wy=ss(84,101,yy)*(1-ss(118,195,yy))
for k in range(6):
    d=k/5*9.; my=yy.copy()
    for _ in range(4): my=yy+d*ss(16,38,np.abs(xx-240))*ss(84,101,my)*(1-ss(118,195,my))
    z=cv2.remap(C,(xx*K).astype(np.float32),(my*K).astype(np.float32),cv2.INTER_LINEAR); cv2.imwrite(f'corpo{k}.webp',z,[cv2.IMWRITE_WEBP_QUALITY,95])
print('fatto')
