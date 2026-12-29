import cv2,numpy as np
S='/tmp/claude-0/s/063697067104/scratchpad/'; m=cv2.imread(S+'tre/m.png',0); acc=np.zeros((1280,720,3)); wt=np.zeros((1280,720,1))
for j,fr in enumerate(((912,918,924),(990,1000,1008),(1024,1028,1032))):
    k=cv2.dilate((cv2.resize(m[:,j*720:(j+1)*720],(720,1280))>20).astype(np.uint8),np.ones((37,37))); k[200:285,:]=1; k[115:210,:140]=1; k[125:200,520:690]=1; k[800:1140,150:580]=1
    if j==2: k[290:520,130:580]=1
    for f in fr: a=cv2.imread(S+f'feni/src/{f:04d}.jpg').astype(float); w=(1-k)[...,None].astype(float); acc+=a*w; wt+=w
A=acc/np.maximum(wt,1); V=wt[...,0]>0
# righe: valore a destra (o a sinistra) dove si vede; in mezzo si interpola
dx=np.zeros((1280,3)); ok=np.zeros(1280,bool)
for y in range(1280):
    c=np.flatnonzero(V[y,560:])+560
    if len(c)>8: dx[y]=np.median(A[y,c[-60:]],0); ok[y]=True
ys=np.arange(1280); dx=np.stack([np.interp(ys,ys[ok],dx[ok,i]) for i in range(3)],1); dx=cv2.GaussianBlur(dx.astype(np.float32),(1,0),0,sigmaX=.1,sigmaY=3) if False else np.stack([np.convolve(np.pad(dx[:,i],6,'edge'),np.ones(13)/13,'valid') for i in range(3)],1)
yy,xx=np.mgrid[0:1280,0:720]; r=np.hypot(xx-373,yy-653)/427; C=np.array([[210,86,214],[190,60,140],[90,20,60]],float); al=np.interp(r,[0,.45,1],[.46,.24,0]); g=np.stack([np.interp(r,[0,.45,1],C[:,i]) for i in range(3)],2)*al[...,None]/255
r0=np.hypot(690-373,ys-653)/427; g0=np.stack([np.interp(r0,[0,.45,1],C[:,i]) for i in range(3)],1)*np.interp(r0,[0,.45,1],[.46,.24,0])[:,None]/255
base=1-(1-dx/255)/(1-g0).clip(.2,1); B=(1-(1-base[:,None,:].clip(0,1))*(1-g))*255
w=cv2.GaussianBlur(cv2.erode(V.astype(np.uint8),np.ones((25,25))).astype(np.float32),(0,0),12)[...,None]; o=A*w+B*(1-w); cv2.imwrite('web/sfondo.png',o.clip(0,255).astype(np.uint8)); cv2.imwrite('g3.png',np.hstack([A.clip(0,255).astype(np.uint8),o.clip(0,255).astype(np.uint8)]))
