# la slitta di Muse (spinta): via parete e pavimento, scarpe ciano, e quanto scorre la terra sotto il piede appoggiato.   hyrox/spinge.py [prova] -> hyrox/q/%03d.png, hyrox/spinge_t.npy (fotogramma, strada)
import cv2,numpy as np,os,sys
from concurrent.futures import ThreadPoolExecutor as TP
from scipy.ndimage import gaussian_filter1d as gf,median_filter as mf
sys.path.insert(0,'hyrox'); import testa as TT
cv2.setNumThreads(1); N=300; H,W=720,1280; yy,xx=np.mgrid[:H,:W]; os.makedirs('hyrox/q',exist_ok=True); E=lambda n:cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(n,n))
FE=np.zeros((H,W),np.uint8)      # la slitta non si muove nella clip: si ritaglia a mano, una volta
for p in ([(681,212),(703,212),(704,540),(706,597),(677,597),(677,540)],[(958,252),(975,252),(977,536),(978,572),(957,572),(957,536)],[(982,233),(1001,233),(1003,553),(1005,598),(979,598),(980,553)],[(828,311),(843,311),(843,380),(828,380)],[(748,379),(921,380),(927,387),(927,588),(900,593),(770,593),(742,588),(742,386)],[(637,595),(660,594),(1050,596),(1051,600),(1014,636),(672,637)],[(639,569),(742,571),(745,596),(650,597)],[(930,569),(1026,569),(1020,584),(1008,598),(930,598)]): cv2.fillPoly(FE,[np.array(p,np.int32)],255)
FE=cv2.GaussianBlur(FE,(0,0),.7).astype(np.float32)/255
def briciole(z):      # il ciano fuori dalle scarpe (aloni chiari lungo le gambe) diventa trasparente
    b=z[...,:3].astype(int); c=((b[...,0]-b[...,2]>45)&(z[...,3]>30)).astype(np.uint8); o=cv2.morphologyEx(c,cv2.MORPH_OPEN,E(15)); n,l,s,_=cv2.connectedComponentsWithStats(o); o=np.isin(l,[j for j in range(1,n) if s[j,4]>260]).astype(np.uint8); z=z.copy(); z[(c>0)&(cv2.dilate(o,E(11))==0)&(xx<632),3]=0; return z
def fai(k):
    f=cv2.imread(f'hyrox/p/{k+1:03d}.png').astype(np.float32); L=f.mean(2); S=f.max(2)-f.min(2); giu=yy>522
    bg=np.where(giu,(S<22)&((L<135)|((yy<562)&(L<160))),(S<20)&(L>118)&(L<160)); u=(~bg).astype(np.uint8); u[:,720:]&=(yy[:,720:]<330).astype(np.uint8); u=cv2.morphologyEx(u,cv2.MORPH_OPEN,E(3))
    c=cv2.morphologyEx(u,cv2.MORPH_CLOSE,E(5)); u=np.where(giu,c,u).astype(np.uint8); n,l,s,_=cv2.connectedComponentsWithStats(u); u=np.isin(l,[j for j in range(1,n) if s[j,4]>500]).astype(np.uint8)
    n,l,s,_=cv2.connectedComponentsWithStats(1-u,connectivity=4); [u.__setitem__(l==j,1) for j in range(1,n) if s[j,4]<60]
    B=cv2.GaussianBlur(np.median(f[:,1090:1270],1)[:,None],(1,9),0).reshape(H,1,3); z=TT.bordo(f,u==0,B); a=np.maximum(z[...,3]/255,FE); z[...,:3]=np.where(FE[...,None]>.3,f,z[...,:3]); z[...,3]=a*255; q=(FE>.3); z2=TT.scarpe(z,[(0,380),(632,380),(632,719),(0,719)]); z2[q]=z[q]; return briciole(z2.clip(0,255).astype(np.uint8))
def piede(k):      # il piede a terra: la scarpa che tocca piu' in basso
    f=cv2.imread(f'hyrox/p/{k+1:03d}.png').astype(int); m=((f.mean(2)>165)&(f.max(2)-f.min(2)<30)&(yy>520)&(xx<632)).astype(np.uint8); n,l,s,c=cv2.connectedComponentsWithStats(m); return [(c[j][0],s[j,1]+s[j,3]) for j in range(1,n) if s[j,4]>500]
if __name__=='__main__':
    if len(sys.argv)<2:
        with TP(3) as ex: list(ex.map(lambda k:cv2.imwrite(f'hyrox/q/{k:03d}.png',fai(k),[cv2.IMWRITE_PNG_COMPRESSION,1]),range(N)))
        pi=[piede(k) for k in range(N)]; v=[]
        for k in range(8,N):      # velocita' su 8 fotogrammi, dal piede che arretra
            d=[a[0]-b[0] for a in pi[k-8] for b in pi[k] if 0<=a[0]-b[0]<90 and min(a[1],b[1])>605]; v.append(np.median(d)/8 if d else np.nan)
        v=np.array(v); print('velocita per fotogramma',np.nanpercentile(v,[10,50,90]).round(2),'vuoti',np.isnan(v).sum())
        im=[cv2.resize(cv2.imread(f'hyrox/p/{k+1:03d}.png')[300:640,100:640],(270,170)).astype(int) for k in range(N)]; st=[max(.02,np.abs(im[k+1]-im[k]).mean()-.15) for k in range(N-1)]; c=np.r_[0,np.cumsum(st)]; o=np.interp(gf(c,7,mode='nearest'),c,np.arange(N)).round().astype(int)
        np.save('hyrox/spinge_t.npy',np.stack([o,np.arange(N)*np.nanmedian(v)],1)); print('soste',(np.array(st)<.1).sum(),'salti',sorted(np.diff(o))[-6:])
    O=[]
    for k in (0,20,40,60,90,120): z=fai(k).astype(np.float32); q=z[...,3:]/255; O.append((z[...,:3]*q+np.float32((150,30,170))*(1-q)).astype(np.uint8)[130:660,120:1080])
    cv2.imwrite('hyrox/q_p.png',np.vstack([np.hstack(O[i:i+2]) for i in (0,2,4)]))
