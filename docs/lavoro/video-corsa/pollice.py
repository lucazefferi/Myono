# Chiusura: il runner di fronte (disegno mandato da Davide) alza il pollice, sorride, e la camera va sul volto
import cv2,numpy as np,math
from quadri import quadro,neve,luce
_L=[cv2.imread(f'a/pol-{n}.png',-1).astype(np.float32) for n in ('tutto','corpo','braccio')]; _b=_L[0]; _len=((_b[...,0]>_b[...,2]+45)&(_b[...,0]>70)).astype(np.float32); _len[:285]=0; _len[465:]=0; _len[:,:490]=0; _len[:,825:]=0; _len=cv2.GaussianBlur(_len,(0,0),1.5)
for z in _L: z[...,:3]*=z[...,3:]/255
_M=[cv2.resize(z,None,fx=.5,fy=.5,interpolation=cv2.INTER_AREA) for z in _L]
mo=lambda x:min(max(x,0),1)**2*(3-2*min(max(x,0),1)); molla=lambda x:0 if x<=0 else 1-math.exp(-7*x)*math.cos(10*x)
def scena_pollice(q,qz,W,H,t):
    """q = secondi dal taglio, qz = secondi (relativi al taglio) in cui parte lo zoom"""
    K=W/1080; z=mo((q-qz)/.48); entra=1-(1-min(1,max(0,q/.42)))**3; lar=(1108-30*mo(q/2.2))*(1-z)+(690-14*mo((q-qz-.48)/2))*z; cx=572*(1-z)+628*z; cy=965*(1-z)+590*z-(1-entra)*620*(1-z); s=lar/W
    f,_=quadro('fine',W,H,800+20*math.sin(q*.7),1000-30*q,520,px=0,py=0); f=cv2.GaussianBlur(f,(0,0),(13+7*z)*K*1.6)*.80; neve(f,t,K,70)
    for x,y,r,a in ((880,520,240,.30),(180,1150,260,.22),(930,1500,300,.30)): luce(f,x*K,y*K,r*K,(50,255,80),a*(.8+.2*math.sin(t*2+x)))
    v,u=np.mgrid[0:H,0:W].astype(np.float32); X=cx+(u-W/2)*s; Y=cy+(v-H/2)*s; Y=Y+5*math.sin(q*2.6)*np.clip((1700-Y)/900,0,1)
    fi=math.radians(-3.2+3.6*molla((q-.28)/.7)+1.0*math.sin(q*1.9)); k=np.clip((790-Y)/190,0,1); k=k*k*(3-2*k)*fi; dx,dy=X-600,Y-770; X=600+dx*np.cos(k)+dy*np.sin(k); Y=770-dx*np.sin(k)+dy*np.cos(k)
    sm=-.9+1.9*mo((q-.45)/.35)+.25*mo((q-qz-.1)/.4)      # il sorriso si apre
    for x,y,sx in ((556,503,-1),(714,539,1)): g=np.exp(-((X-x)**2+(Y-y)**2)/(2*30**2)); X=X-sx*5*sm*g; Y=Y+9*sm*g
    for x,y in ((905,330),(372,335),(890,455)): X=X+5*math.sin(t*4+x)*np.exp(-((X-x)**2+(Y-y)**2)/(2*42**2))
    p=1+.13*math.exp(-max(0,q-.46)*6)*math.sin(max(0,q-.40)*16)*(q>.40); g=np.exp(-((X-390)**2+(Y-950)**2)/(2*230**2)); r=1+(1/p-1)*g; X=390+(X-390)*r; Y=950+(Y-950)*r
    lay,h=(_M,.5) if s>1.5 else (_L,1.); rm=lambda z,A,B:cv2.remap(z,(A*h+(h-1)/2*0).astype(np.float32),(B*h).astype(np.float32),cv2.INTER_LINEAR if h<1 else cv2.INTER_CUBIC,borderMode=cv2.BORDER_REPLICATE)
    an=62*(1-molla((q-.16)/.46)) if q>.16 else 62
    if abs(an)<.8: o=rm(lay[0],X,Y)
    else:
        o=rm(lay[1],X,Y); n=9 if abs(an)>3 else 1; ac=0
        for i in range(n): a=math.radians(an+(i-(n-1)/2)/n*min(17,abs(an)*.55)*(q>.17)); ex,ey=95,1480; dx,dy=X-ex,Y-ey; ac=ac+rm(lay[2],ex+dx*math.cos(a)+dy*math.sin(a),ey-dx*math.sin(a)+dy*math.cos(a))*1.
        ac=np.clip(ac/n,0,255); o=o*(1-ac[...,3:]/255)+ac
    o=np.clip(o,0,255); a=o[...,3:]/255; sh=max(1,round(9*K)); ri=np.clip(a-np.roll(a,-sh,1),0,1); ri[:,-sh:]=0; ri=cv2.GaussianBlur(ri,(0,0),2.4*K)[...,None]*a; c=o[...,:3]*np.array([1.0,.97,.95]); c=np.clip(c+ri*np.array([60,235,80])*.75,0,255)
    e=((q-.75)%2.0)/.55
    if q>.75 and e<1: le=cv2.remap(_len,X.astype(np.float32),Y.astype(np.float32),cv2.INTER_LINEAR); b=X+.45*Y; c=np.clip(c+(np.exp(-((b-(600+520*e))/26)**2)*.95+np.exp(-((b-(660+520*e))/9)**2)*.7)[...,None]*le[...,None]*235,0,255)
    f=f*(1-a)+c; to=lambda x,y:((x-cx)/s+W/2,(y-cy)/s+H/2)
    if .40<q<1.0 and z==0:       # scintilla sul pollice
        g=(q-.40)/.6; x,y=to(352,650); R=(60+150*g)*K
        for i in range(8): w=i*math.pi/4+.2; cv2.line(f,(int(x+math.cos(w)*R*.6),int(y+math.sin(w)*R*.6)),(int(x+math.cos(w)*R),int(y+math.sin(w)*R)),(150,255,170),max(1,int(9*K*(1-g))),cv2.LINE_AA)
    g=np.clip((v/K-(1250-150*z))/(520-280*z),0,1)[...,None]; f*=1-(.55+.23*z)*g; return np.clip(f,0,255).astype(np.float32)
