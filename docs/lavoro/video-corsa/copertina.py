import sys; A=sys.argv; sys.argv=['film.py','0','0','1',A[1],'x.png']
import cv2,numpy as np,film as F
F.NOTTE=True; f=F.porto_vivo(F.WW,F.HH,1350,.12); gr=f.mean(2,keepdims=True); f=(f*.72+gr*np.array([.7,.55,.62])*.28)*.86
F.omb(f,575,1665,260,True); P=F.corri(f,0,1,480,1665,1.75,F.K,du=.001); F.alone(f,P['gin'][0]-8,P['gin'][1],190,F.RO,.7); F.dolore(f,P['gin'][0]-8,P['gin'][1],.75,.85)
F.testo(f,[('GINOCCHIA ',F.BI),('KO',(95,85,255))],540,345,112,bordo=14); F.testo(f,[('DOPO LA CORSA?',F.BI)],540,452,96,bordo=13); F.spr(f,F.LG,F.LG.shape[1]/2,F.LG.shape[0]/2,540,258,150/F.LG.shape[1])
cv2.imwrite(A[2],np.clip(f,0,255).astype(np.uint8),[cv2.IMWRITE_JPEG_QUALITY,95])
