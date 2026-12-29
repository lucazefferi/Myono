import cv2,numpy as np
from home import K
C=cv2.imread('home-ric.png'); H,W=C.shape[:2]; yy,xx=np.mgrid[0:H,0:W]/K; b,g,r=[C[...,i].astype(int) for i in range(3)]; v=(r+g+b)/3
grigio=(np.abs(r-g)<30)&(np.abs(g-b)<34)&(v>88)&(v<146); reg=(xx>496)&(xx<np.where(yy>690,652,640))&(yy>592)&(yy<870)&~((np.abs(xx-572)<25)&(yy<638)); m=(grigio&reg).astype(np.uint8); m=cv2.morphologyEx(m,cv2.MORPH_OPEN,np.ones((3,3))); m=cv2.morphologyEx(m,cv2.MORPH_CLOSE,np.ones((5,5)))
corpo=((np.abs(r-g)<34)&(np.abs(g-b)<40)&(v>86)).astype(np.uint8); n,l,s,c=cv2.connectedComponentsWithStats(m); M=np.zeros_like(m)
for i in range(1,n):
    if s[i,4]>60: M[l==i]=1
print('pezzi',n,'area',M.sum()); cv2.imwrite('gambe-m.png',cv2.GaussianBlur(M*255,(0,0),.9))
E=C.astype(float); w=(cv2.GaussianBlur(M*255,(0,0),.9)/255.)[...,None]; E=E*(1-w)+np.array([120,40,255])*w; k=lambda a:a[int(560*K):int(940*K),int(460*K):int(690*K)]; cv2.imwrite('e.png',np.hstack([k(C),k(E).astype(np.uint8)]))
