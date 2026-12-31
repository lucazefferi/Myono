# MODELLO delle copertine dei video informativi, corsa e palestra (Davide, 31/12)
# copertina.py scala uscita.jpg ["GINOCCHIA *KO*|DOPO LA CORSA?"] [figura.png x y]
#   titolo: due righe divise da |, fra asterischi la parola in magenta; la misura si adatta da sola alla larghezza
#   figura: un ritaglio con sfondo trasparente (l'esercizio in palestra) e il punto che fa male, in pixel del ritaglio. Senza, il runner con il ginocchio
import sys; A=sys.argv; sys.argv=['film.py','0','0','1',A[1],'x.png']
import cv2,numpy as np,film as F
TIT=(A[3] if len(A)>3 else 'GINOCCHIA *KO*|DOPO LA CORSA?').split('|'); LAR=905; MASSIMO=(112,96); Y=(393,500); CIMA,TERRA=545,1665; ANELLO=16   # fra 240 e 1680 pixel si vede nella griglia del profilo
F.NOTTE=False; f=F.porto(0); F.scorre(f,300,TERRA,1,F.K); F.omb(f,575,TERRA,260,True)
if len(A)>4:
    z=cv2.imread(A[4],-1); r=np.nonzero(z[...,3]>20); x0,x1,y0,y1=r[1].min(),r[1].max(),r[0].min(),r[0].max(); s=min((TERRA-CIMA)/(y1-y0),980/(x1-x0)); cx=(x0+x1)/2
    F.spr(f,z,cx,y1,540,TERRA,s); F.dolore(f,540+(float(A[5])-cx)*s,TERRA+(float(A[6])-y1)*s,.66,1.05,ANELLO)
else: P=F.corri(f,0,1,485,TERRA,1.675,F.K,du=.001); F.dolore(f,P['gin'][0]-8,P['gin'][1],.66,1.05,ANELLO)
for riga,n,y in zip(TIT,MASSIMO,Y):
    parti=[(t,F.RO if i%2 else F.BI) for i,t in enumerate(riga.split('*')) if t]; n=min(n,n*LAR/(sum(F.font(n).getlength(t) for t,_ in parti)/F.K)); F.testo(f,parti,540,y,n,bordo=14)
F.logo(f,540,296,260); cv2.imwrite(A[2],np.clip(f,0,255).astype(np.uint8),[cv2.IMWRITE_JPEG_QUALITY,98,cv2.IMWRITE_JPEG_SAMPLING_FACTOR,cv2.IMWRITE_JPEG_SAMPLING_FACTOR_444])
