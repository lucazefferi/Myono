# il vogatore di Muse: via il grigio e l'ombra, specchiato; e la sua testa (codino), da mettere sugli altri esercizi.   hyrox/rema.py -> hyrox/r/%03d.png, hyrox/testa.png
import cv2,numpy as np,os,sys; sys.path.insert(0,'hyrox'); import testa as TT
from concurrent.futures import ThreadPoolExecutor as TP
cv2.setNumThreads(1); H,W=720,1280; yy,xx=np.mgrid[:H,:W]; VOL=(xx-1058)**2+(yy-395)**2<104**2; os.makedirs('hyrox/r',exist_ok=True)
def fai(k,salva=True):
    f=cv2.imread(f'hyrox/m/{k+1:03d}.png')[:,::-1].astype(np.float32); L=f.mean(2); S=f.max(2)-f.min(2)
    bg=(S<9)&(((L>143)&(L<170))|((yy>566)&(L>92)&(L<170)))&~VOL
    n,la,st,_=cv2.connectedComponentsWithStats(bg.astype(np.uint8),connectivity=4); ok=(st[:,4]>70)|((st[:,4]>9)&(st[:,1]<330)&(st[:,0]<560)); ok[0]=False; bg=ok[la]; z=TT.bordo(f,bg,np.array((158,158,158),np.float32)); giu=(yy>545)[...,None]; al=1-cv2.GaussianBlur(bg.astype(np.float32),(0,0),.7); z=np.where(giu,np.dstack([f,al*255]),z).clip(0,255).astype(np.uint8)
    if salva: cv2.imwrite(f'hyrox/r/{k:03d}.png',z,[cv2.IMWRITE_PNG_COMPRESSION,1])
    return z
if __name__=='__main__':
    with TP(3) as ex: list(ex.map(fai,range(476)))
    O=[]
    for k in (0,60,118,200):
        z=fai(k,0).astype(np.float32); q=z[...,3:]/255; O.append((z[...,:3]*q+np.float32((150,30,170))*(1-q)).astype(np.uint8)[60:700,150:1200])
    z=fai(118,0); print(z.shape); cv2.imwrite('hyrox/rema_p.png',np.vstack([np.hstack(O[:2]),np.hstack(O[2:])]))
    for k in (110,118,130,200):
        pass
    cv2.imwrite('hyrox/rema_t.png',np.hstack([cv2.resize(cv2.imread(f'hyrox/m/{k+1:03d}.png')[80:280,780:1060][:,::-1],None,fx=2.4,fy=2.4,interpolation=cv2.INTER_CUBIC) for k in (118,140,200)]))
