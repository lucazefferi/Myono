# dove la spinta della slitta si ripete: due pose uguali, con lo stesso passo prima e dopo   -> hyrox/spinge_giro.npy
import cv2,numpy as np
from concurrent.futures import ThreadPoolExecutor as TP
S=np.load('hyrox/spinge_t.npy'); g=lambda i:cv2.resize(cv2.imread(f'hyrox/q/{int(S[i,0]):03d}.png',-1)[130:660,120:640],(130,132),interpolation=cv2.INTER_AREA).astype(np.int16)
with TP(4) as e: q=np.stack(list(e.map(g,range(len(S)))))
d=lambda a,b:np.mean([np.abs(q[a+k]-q[b+k]).mean() for k in (-4,-2,0,2,4)]); r=sorted((d(a,b),a,b) for a in range(5,120,2) for b in range(a+100,295,2)); print([(round(float(v),2),a,b) for v,a,b in r[:6]],'passo normale',round(float(np.median([np.abs(q[i+2]-q[i]).mean() for i in range(0,290,5)])),2))
a,b=min((d(a,b),a,b) for a in range(max(5,r[0][1]-2),r[0][1]+3) for b in range(r[0][2]-2,min(296,r[0][2]+3)))[1:]; np.save('hyrox/spinge_giro.npy',np.array([a,b])); print(a,b)
