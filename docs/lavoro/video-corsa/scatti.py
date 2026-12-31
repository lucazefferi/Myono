# quanto cambia l'immagine da un fotogramma all'altro: uno stacco e' un picco isolato
import cv2,numpy as np,sys
v=cv2.VideoCapture(sys.argv[1]); p=None; D=[0]
while 1:
    ok,f=v.read()
    if not ok: break
    g=cv2.GaussianBlur(cv2.resize(f,(180,320),interpolation=cv2.INTER_AREA),(0,0),2).astype(np.float32)
    if p is not None: D.append(float(np.abs(g-p).mean()))
    p=g
D=np.array(D); med=np.array([np.median(D[max(0,i-8):i+9]) for i in range(len(D))]); r=D-med
print('mediana %.1f'%np.median(D),'| picchi:',[(round(i/30,2),round(float(D[i]),1),round(float(med[i]),1)) for i in np.argsort(-r)[:10]])
