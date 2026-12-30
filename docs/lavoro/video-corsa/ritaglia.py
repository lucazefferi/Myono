import cv2,numpy as np
im=cv2.imread('/tmp/claude-0/s/063697067104/scratchpad/ramo/docs/lavoro/video-corsa/reference/pollice.jpg'); print(im.shape); im=cv2.resize(im,(1140,round(im.shape[0]*1140/im.shape[1])),interpolation=cv2.INTER_AREA) if im.shape[1]!=1140 else im; H,W=im.shape[:2]
# il disegno con il logo sulla maglia, allineato al primo (le misure sono prese su quello)
nu=cv2.imread('/tmp/claude-0/s/063697067104/scratchpad/ramo/docs/lavoro/video-corsa/reference/pollice-logo.jpg'); nu=cv2.resize(nu,(1140,round(nu.shape[0]*1140/nu.shape[1])),interpolation=cv2.INTER_AREA)
sf_=cv2.SIFT_create(6000); (k1,d1),(k2,d2)=[sf_.detectAndCompute(cv2.cvtColor(z,cv2.COLOR_BGR2GRAY),None) for z in (nu,im)]; mt=[a for a,b in cv2.BFMatcher().knnMatch(d1,d2,k=2) if a.distance<.75*b.distance]
M,inl=cv2.estimateAffinePartial2D(np.float32([k1[a.queryIdx].pt for a in mt]),np.float32([k2[a.trainIdx].pt for a in mt]),ransacReprojThreshold=6); print('allineo',len(mt),int(inl.sum()),M.round(3).tolist())
H=min(H,int(M[1,0]*0+M[1,1]*nu.shape[0]+M[1,2])-3); im=cv2.warpAffine(nu,M,(W,H),flags=cv2.INTER_CUBIC,borderMode=cv2.BORDER_REPLICATE); print('alto',H)
g=cv2.GaussianBlur(im,(0,0),1); m=np.zeros((H+2,W+2),np.uint8)
def vicino(p): c=g[min(H-1,p[1]),min(W-1,p[0])].astype(int); return c.max()-c.min()<40 and c.max()>105
for p in [(5,5),(1135,5),(5,600),(1135,700),(60,1750),(1120,1500),(925,1750),(915,1650),(930,1950),(925,1560),(2,1080),(3,1110),(1137,1850),(1137,1930),(1130,1980)]:
    if p[1]<H and vicino(p) and m[p[1]+1,p[0]+1]==0: cv2.floodFill(g.copy(),m,p,0,(5,5,5),(5,5,5),4|(255<<8)|cv2.FLOODFILL_MASK_ONLY)
b=m[1:-1,1:-1]; b=cv2.morphologyEx(b,cv2.MORPH_CLOSE,np.ones((5,5))); a=255-cv2.dilate(b,np.ones((3,3))); n,l,s,_=cv2.connectedComponentsWithStats(a); a=(l==1+np.argmax(s[1:,4])).astype(np.uint8)*255; a=cv2.GaussianBlur(a,(0,0),1.1)
# braccio che si alza: avambraccio e pugno a parte, sotto si ricostruiscono maglia e manica
P=np.array([(322,640),(400,650),(400,860),(470,880),(526,925),(526,1010),(508,1100),(486,1135),(482,1186),(420,1200),(345,1235),(330,1290),(270,1430),(190,1520),(100,1570),(40,1545),(0,1440),(0,1330),(60,1260),(170,1170),(215,1110),(240,1010),(270,860),(312,790)],np.int32)
pm=np.zeros((H,W),np.uint8); cv2.fillPoly(pm,[P],255); av=cv2.GaussianBlur(pm,(0,0),1.2); av=np.minimum(av,a)
c=im.copy(); aa=a.copy(); mk=cv2.dilate(pm,np.ones((9,9)))>0; yy,xx=np.mgrid[0:H,0:W]
bordo=np.interp(yy[:,0],[640,740,800,870,1000,1150,1300,1520,1600],[330,318,250,275,262,240,215,180,185])[:,None]    # dove comincia la maglia
gi=np.array([70,221,216]); omb=np.array([54,170,164]); pe=np.array([84,139,211]); ne=np.array([28,32,38])
c[mk&(xx>=bordo)]=gi; c[mk&(xx>=bordo)&(xx<bordo+34)]=omb; c[mk&(xx<bordo)&(yy<1060)]=pe; c[mk&(xx<bordo)&(yy>=1060)]=ne; collo=mk&(yy<800)&(xx>335)&(xx-335>(yy-640)*.55); c[collo]=im[760,430]; c[mk&(np.abs(xx-bordo)<4)&(yy>800)]=(20,24,30); sf=cv2.GaussianBlur(c,(0,0),2); c[mk]=sf[mk]
sopra=mk&(yy<790)&(xx<335); aa[sopra&(yy<745)]=0; aa=cv2.GaussianBlur(aa,(0,0),1); aa[~cv2.dilate(mk.astype(np.uint8),np.ones((9,9))).astype(bool)]=a[~cv2.dilate(mk.astype(np.uint8),np.ones((9,9))).astype(bool)]
su=np.zeros((H,W),np.uint8); cv2.fillPoly(su,[np.array([(180,600),(446,600),(446,640),(425,690),(398,716),(322,746),(262,772),(180,800)],np.int32)],255); su=cv2.GaussianBlur(su,(0,0),1.2)/255.; reg=cv2.dilate(pm,np.ones((13,13)))>0; aa=np.where(reg,aa*(1-su),aa).astype(np.uint8)
h=cv2.cvtColor(im,cv2.COLOR_BGR2HSV); gl=((h[...,0]>=25)&(h[...,0]<40)&(h[...,1]>95)&(h[...,2]>90)).astype(np.uint8); gl=cv2.dilate(cv2.morphologyEx(gl,cv2.MORPH_OPEN,np.ones((3,3))),np.ones((4,4))); k=np.where(gl>0,0,av).astype(np.uint8); n,l,s_,_=cv2.connectedComponentsWithStats((k>100).astype(np.uint8)); k[(l!=1+np.argmax(s_[1:,4]))&(k>100)]=0; av=np.minimum(av,cv2.GaussianBlur(k,(0,0),.9))
cv2.imwrite('a/pol-corpo.png',np.dstack([c,aa])); cv2.imwrite('a/pol-braccio.png',np.dstack([im,av])); cv2.imwrite('a/pol-tutto.png',np.dstack([im,a]))
v=lambda i,al:(i*(al[...,None]/255.)+np.array([60,160,60])*(1-al[...,None]/255.)); cv2.imwrite('prova.png',cv2.resize(np.hstack([v(im,a),v(c,aa),v(im,av)]),None,fx=.5,fy=.5,interpolation=cv2.INTER_AREA))
