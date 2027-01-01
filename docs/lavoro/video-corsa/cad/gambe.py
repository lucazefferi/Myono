import sys,os; sys.argv=['x','0','0','1','.5','x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import film2 as F2,gemini as G,numpy as np,cv2
L=[]; print('PER',G.PER,'A',G.A,'B',G.B_,'SUO',G.SUO,'HX',G.HX)
n=int(round(G.PER))
for i in range(n):
    u=i/n; z,o,kx,ky=G.fotogramma(u,0,1); im=z[...,:3]*(z[...,3:]/255)+np.array([150,90,40])*(1-z[...,3:]/255); im=np.ascontiguousarray(np.clip(im,0,255).astype(np.uint8)); cv2.circle(im,(int(kx),int(ky)),9,(0,0,255),-1); im=im[380:,:]; im=cv2.copyMakeBorder(im,0,4,0,4,cv2.BORDER_CONSTANT,value=(255,255,255))
    for gx in range(0,im.shape[1],100): cv2.line(im,(gx,0),(gx,im.shape[0]),(200,200,200),1); cv2.putText(im,str(gx),(gx,12),0,.4,(255,255,255),1)
    for gy in range(20,im.shape[0],100): cv2.line(im,(0,gy),(im.shape[1],gy),(200,200,200),1); cv2.putText(im,str(gy+380),(0,gy),0,.4,(255,255,255),1)
    cv2.putText(im,f'{i}',(20,60),0,1.4,(0,255,255),3); L.append(im)
print(L[0].shape,n); c=7
while len(L)%c: L.append(L[0]*0)
S=np.vstack([np.hstack(L[i:i+c]) for i in range(0,len(L),c)]); s=min(1,2400/S.shape[1]); cv2.imwrite('cad/gambe.png',cv2.resize(S,None,fx=s,fy=s,interpolation=cv2.INTER_AREA)); print(S.shape)
