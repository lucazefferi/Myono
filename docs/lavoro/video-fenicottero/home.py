# la Home ricostruita dai fotogrammi del video (senza scritte sopra), poi la maschera dei muscoli delle gambe
import cv2,numpy as np
K=1.6; W,H=int(780*K),int(1690*K)
def tr(i):
    t=i/30; z1=4.135; z2=5.935; x=np.clip((t-z1-.24)/(z2-z1-.24),0,1); q=x**3; k=(1.385+(2.40-1.385)*q)*(1+.035*x); e=x*x*(3-2*x); px=min(780-540/k,390+181*q); py=720-70*e; s=k*2/3; return s,360-px*s,640-py*s
if __name__=='__main__':
    acc=np.zeros((H,W,3)); wt=np.zeros((H,W,1)); yy=np.arange(1280)[:,None]*1.5
    for i in range(134,175,2):
        a=cv2.imread(f'src/{i:04d}.jpg').astype(np.float32); s,x0,y0=tr(i); al=np.clip((520-yy)/370,0,1)*.92; al=al[...,None]; bg=np.array([16,3,8],np.float32); a=np.clip((a-bg*al)/(1-al),0,255); w=np.ones((1280,720),np.float32)*(s**3); w[190:300]=0; w[:205]*=.02; w*=np.clip(1-al[...,0]/.75,0.0,1); w[125:180,540:640]=0; w[:3]=w[-3:]=0
        M=np.float32([[K/s,0,-x0*K/s],[0,K/s,-y0*K/s]]); acc+=cv2.warpAffine(a,M,(W,H),flags=cv2.INTER_LANCZOS4)*cv2.warpAffine(w,M,(W,H))[...,None]; wt+=cv2.warpAffine(w,M,(W,H))[...,None]
    C=np.where(wt>1e-4,acc/np.maximum(wt,1e-4),0); C=np.clip(C,0,255).astype(np.uint8); vuoto=(wt[...,0]<=1e-4).astype(np.uint8); cv2.imwrite('home-ric.png',C); print('vuoto',round(vuoto.mean(),3))
    cv2.imwrite('e.png',np.hstack([cv2.resize(C,(560,int(560*H/W))),cv2.resize(C[int(330*K):int(960*K),int(420*K):int(730*K)],(597,int(560*H/W)))]))
