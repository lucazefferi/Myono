import cv2,numpy as np,json
n=240; fr=[cv2.imread(f'f/{i+1:03d}.png') for i in range(n)]; print('fondo',np.median(fr[0].reshape(-1,3),0),np.median(fr[200].reshape(-1,3),0))
R=[]
for f in fr:
    h=cv2.cvtColor(f,cv2.COLOR_BGR2HSV); g=((h[...,0]>40)&(h[...,0]<75)&(h[...,1]>120)).astype(np.uint8); g[:420]=0; ys,xs=np.nonzero(g); d=(f.max(2)<90); yy,xx=np.nonzero(d); yg,xg=np.nonzero((h[...,0]>24)&(h[...,0]<38)&(h[...,1]>150)); hip=d[330:372]; hx=np.nonzero(hip)[1].mean()
    R.append((xs.max()-hx,xs.min()-hx,ys[xs>xs.max()-60].max(),ys.max(),hx,yy.min(),xg.mean()))
R=np.array(R); json.dump(R.tolist(),open('m.json','w')); sm=np.array([cv2.resize(cv2.cvtColor(f[:,300:900],cv2.COLOR_BGR2GRAY),(75,90),interpolation=cv2.INTER_AREA).astype(np.float32) for f in fr])
for a in (20,60,100,150,190): d=np.abs(sm[a+8:min(n,a+75)]-sm[a]).mean((1,2)); o=np.argsort(d)[:5]; print(a,[(int(k+8),round(float(d[k]),1)) for k in o])
fx=R[:,0]; pk=[i for i in range(2,n-2) if fx[i]==fx[i-2:i+3].max() and fx[i]>fx.mean()]; print('picchi',pk); print('anca x',R[:,4].min(),R[:,4].max(),'testa',R[:,5].min(),R[:,5].max(),'suola',R[:,3].min(),R[:,3].max())
for i in range(60,100): print(i,*[int(v) for v in R[i,:5]],end=' | ')
