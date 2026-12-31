import sys; A=sys.argv; sys.argv=['film.py','0','0','1',A[1],'x.png']
import cv2,numpy as np,film as F
F.NOTTE=False; f=F.porto(0); F.scorre(f,300,1665,1,F.K)      # sfondo chiaro come nel video (Davide, 31/12); prima era il tramonto
F.omb(f,575,1665,260,True); P=F.corri(f,0,1,480,1665,1.75,F.K,du=.001); F.dolore(f,P['gin'][0]-8,P['gin'][1],.66,1.05)
F.testo(f,[('GINOCCHIA ',F.BI),('KO',F.RO)],540,345,112,bordo=14); F.testo(f,[('DOPO LA CORSA?',F.BI)],540,452,96,bordo=13); F.logo(f,540,256,170)
cv2.imwrite(A[2],np.clip(f,0,255).astype(np.uint8),[cv2.IMWRITE_JPEG_QUALITY,95])
