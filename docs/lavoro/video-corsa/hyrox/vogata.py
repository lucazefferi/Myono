# la clip di Muse va a gruppi di 8 fotogrammi con una sosta in mezzo, e dalla seconda vogata ha fotogrammi impastati: qui si ripete la prima, con il movimento ridistribuito e senza i fotogrammi sporchi.   hyrox/vogata.py -> hyrox/rema_t.npy, un fotogramma ogni sessantesimo
import cv2,numpy as np
from scipy.ndimage import gaussian_filter1d as gf
N=185; q=[cv2.resize(cv2.imread(f'hyrox/m/{i+1:03d}.png')[60:560],(320,125),interpolation=cv2.INTER_AREA).astype(int) for i in range(N)]; sb=[]
for i in range(N): z=cv2.imread(f'hyrox/r/{i:03d}.png',-1)[60:470,150:800].astype(int); S=z[...,:3].max(2)-z[...,:3].min(2); L=z[...,:3].mean(2); sb.append(((S<26)&(L>125)&(L<185)&(z[...,3]>200)).sum())
sb=np.array(sb); d,a,b=min((np.abs(q[a]-q[b]).mean(),a,b) for a in range(0,25) for b in range(150,N)); print('giro',a,b,round(d,2))
seq=np.r_[np.arange(0,b),np.arange(a,b),np.arange(a,b)]; st=[max(.02,np.abs(q[seq[i+1]]-q[seq[i]]).mean()-.15) for i in range(len(seq)-1)]; c=np.r_[0,np.cumsum(st)]; pos=np.interp(gf(c,7,mode='nearest'),c,np.arange(len(seq)))
for sog in (300,450,600,800):
    ok=np.flatnonzero(sb[seq]<sog); print(sog,len(ok),'buco',np.diff(ok).max())
ok=np.flatnonzero(sb[seq]<800); o=seq[[ok[np.abs(ok-v).argmin()] for v in pos]]; np.save('hyrox/rema_t.npy',o.astype(float)); print('sec',len(o)/60,'salti',sorted(np.abs(np.diff(o)))[-8:])
g=[]
for t in np.linspace(40,330,30): z=cv2.imread(f'hyrox/r/{int(o[int(t)]):03d}.png',-1)[60:620,100:800].astype(float); al=z[...,3:]/255; g.append(cv2.resize((z[...,:3]*al+np.array((150,30,170))*(1-al)).astype(np.uint8),(320,256),interpolation=cv2.INTER_AREA))
cv2.imwrite('hyrox/r2.png',np.vstack([np.hstack(g[i:i+6]) for i in range(0,30,6)]))
