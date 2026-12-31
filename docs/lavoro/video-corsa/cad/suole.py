import sys; sys.argv=['x','0','0','1','.5','x.png']; sys.path[:0]=['.','cad']
import film2 as F,cv2,numpy as np
G=F.G_; R=[]
for m in (1,0):
    r=[]
    for i in range(26):
        z=F.ciano(i/26+.0001,m,.044)[0]; al=z[...,3]; b=(al>128).astype(np.uint8); n,lb,st,_=cv2.connectedComponentsWithStats(1-b)
        for k in range(1,n):
            x,y,w,h,A=st[k]
            if 25<A<4000 and y>470: print('m',m,'fot',i,'x%d y%d %dx%d area %d'%(x,y,w,h,A))
        a=al[...,None]/255; q=(np.array([150,30,170])*(1-a)+z[...,:3]*a)[440:690]; r.append(cv2.resize(np.clip(q,0,255).astype(np.uint8),None,fx=.36,fy=.72))
    R+=[np.hstack(r[:13]),np.hstack(r[13:])]
cv2.imwrite('cad/suole.png',np.vstack(R))
