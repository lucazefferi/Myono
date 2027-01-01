# dov'e' la palla in ogni fotogramma (anche in mano): il baricentro della striscia magenta, e la sua inclinazione
import cv2,numpy as np
o=[]
for n in range(212):
    b=cv2.imread(f'hyrox/w/{n+1:03d}.png').astype(int); m=(b[...,2]>140)&(b[...,1]<90)&(b[...,0]>70); m[:,930:]=0; y,x=np.nonzero(m)
    if len(x)<80: o.append((n,np.nan,np.nan,np.nan,len(x))); continue
    c=np.cov(np.vstack([x,y])); w,v=np.linalg.eigh(c); a=np.degrees(np.arctan2(v[1,1],v[0,1])); a=(a+90)%180-90; o.append((n,(x.min()+x.max())/2,(y.min()+y.max())/2,a,len(x)))
o=np.array(o); np.save('hyrox/w/palla.npy',o)
for r in ((34,68),(84,112),(134,164),(178,206)): print('\n'.join(' '.join(f'{int(v[0])}:{v[1]:.0f},{v[2]:.0f},{v[3]:.0f}' for v in o[k:min(k+12,r[1])]) for k in range(*r,12)),'\n')
