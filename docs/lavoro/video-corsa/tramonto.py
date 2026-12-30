# Il porto al tramonto che scorre: i due lati liberi dell'illustrazione, uniti e specchiati; il selciato corre piu' veloce del cielo
import cv2,numpy as np,math
_r=cv2.imread('/tmp/claude-0/s/063697067104/scratchpad/ramo/docs/lavoro/video-corsa/reference/runner-2-scarpe-accese.webp').astype(np.float32)
_v=60; _l,_d=_r[:,:395+_v],_r[:,905-_v:]; _k=np.linspace(0,1,_v)[None,:,None]; _u=np.concatenate([_l[:,:-_v],_l[:,-_v:]*(1-_k)+_d[:,:_v]*_k,_d[:,_v:]],1)
_h=np.arange(_u.shape[0],dtype=np.float32)[:,None,None]; _t=np.clip((_h-1290)/60,0,1); _gr=_u.mean(2,keepdims=True); _u=_u*(1-_t)+_gr*np.array([.72,.88,1.22])*_t   # il selciato resta caldo, senza il verde delle scarpe
PL=np.concatenate([_u,_u[:,::-1]],1); PW=PL.shape[1]
_p=np.concatenate([PL]*3,1); _b=cv2.resize(cv2.GaussianBlur(cv2.resize(_p,None,fx=.125,fy=.125,interpolation=cv2.INTER_AREA),(0,0),sigmaX=11,sigmaY=3),(_p.shape[1],_p.shape[0]))[:,PW:2*PW]; _w=.95*(1-np.clip((_h-820)/120,0,1))+.8*_t; PL=np.clip(PL-_w*(_b-_b.mean(1,keepdims=True)),0,255).astype(np.float32)   # niente fasce verticali
def porto_vivo(W,H,s,moto,zoom=1,cx=540,cy=1000):
    """s = strada percorsa in pixel, moto 0..1 = quanto e' mosso, zoom attorno a (cx,cy)"""
    K=W/1080; v,u=np.mgrid[0:H,0:W].astype(np.float32); x=cx+(u/K-cx)/zoom; y=cy+(v/K-cy)/zoom; vel=.22+.10*np.clip((y-700)/600,0,1)+.75*np.clip((y-1310)/250,0,1); X=(x+s*vel)%PW; Y=y+36
    f=cv2.remap(PL,X.astype(np.float32),Y.astype(np.float32),cv2.INTER_LINEAR,borderMode=cv2.BORDER_REFLECT); f=cv2.GaussianBlur(f,(0,0),(3+3*(zoom-1)*2)*K)
    n=int(74*moto*K)|1; return cv2.blur(f,(n,1)) if n>2 else f
