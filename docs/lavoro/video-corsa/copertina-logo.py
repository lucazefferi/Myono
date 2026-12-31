import sys; A=sys.argv; sys.argv=['film.py','0','0','1',A[1],'x.png']
import cv2,numpy as np,film as F
F.NOTTE=False; f=F.porto(0); F.scorre(f,300,1665,1,F.K)      # senza titolo: runner, dolore e logo grande (Davide, 31/12)
F.omb(f,595,1665,275,True); P=F.corri(f,0,1,500,1665,1.83,F.K,du=.001); F.dolore(f,P['gin'][0]-8,P['gin'][1],.66,1.10)
F.logo(f,540,320,680)
cv2.imwrite(A[2],np.clip(f,0,255).astype(np.uint8),[cv2.IMWRITE_JPEG_QUALITY,95])
