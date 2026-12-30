# Le due illustrazioni di Davide (tramonto, due strade) mosse in profondita': camera, scintille, neve, luce. Coordinate su base 1125
import cv2,numpy as np,math
R='/tmp/claude-0/s/063697067104/scratchpad/ramo/docs/lavoro/video-corsa/reference/'
def prof(n,pol,oriz,piedi):    # profondita' morbida: il terreno viene avanti, il runner sta tutto a quella dei piedi
    yy=np.mgrid[0:500,0:282][0]*4.; d=np.clip((yy-oriz)/(2000-oriz),0,1); m=np.zeros((500,282),np.uint8); [cv2.fillPoly(m,[(np.array(p)/4).astype(np.int32)],255) for p in pol]; m=cv2.GaussianBlur(cv2.dilate(m,np.ones((5,5))),(0,0),3.5)/255.
    return (d*(1-m)+(piedi-oriz)/(2000-oriz)*1.15*m).astype(np.float32)
Q=dict(intro=(cv2.imread(R+'runner-2-scarpe-accese.webp'),prof('i',[[(575,370),(620,310),(740,320),(745,470),(790,600),(800,860),(815,930),(800,1080),(860,1390),(720,1370),(700,1050),(630,980),(520,1200),(460,1450),(365,1440),(420,1150),(480,950),(435,720),(490,520),(620,460)]],1000,1400)),
 fine=(cv2.imread(R+'runner-3-due-strade.webp'),prof('f',[[(285,690),(330,610),(430,620),(440,740),(445,820),(510,1150),(480,1300),(545,1560),(390,1560),(400,1300),(330,1420),(290,1760),(180,1750),(205,1450),(265,1200),(220,1000),(240,830),(340,740)]],640,1700)))
def quadro(n,W,H,cx,cy,lar,px=0,py=0,resp=0):
    """camera centrata in cx,cy larga lar; px,py = spostamento in parallasse di chi sta davanti"""
    im,d=Q[n]; h,w=im.shape[:2]; k=w/1125; v,u=np.mgrid[0:H,0:W].astype(np.float32); s=lar/W; hal=lar*H/W/2; cy=min(max(cy,hal+4),2000-hal-4); cx=min(max(cx,lar/2+4),1125-lar/2-4); X=cx+(u-W/2)*s; Y=cy+(v-H/2)*s
    D=cv2.remap(d,X/4,Y/4,cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE); X2=X-px*D; Y2=Y-py*D
    if resp and n=='intro': g=np.exp(-((X-640)/130)**2-((Y-640)/130)**2); X2-=(X-640)*.018*resp*g; Y2+=5*resp*np.exp(-((X-650)/170)**2-((Y-470)/190)**2)
    if resp and n=='fine': g=np.exp(-((X-350)/120)**2-((Y-920)/130)**2); X2-=(X-350)*.018*resp*g; Y2+=5*resp*np.exp(-((X-350)/170)**2-((Y-760)/190)**2)
    o=cv2.remap(im,X2*k,Y2*k,cv2.INTER_CUBIC,borderMode=cv2.BORDER_REFLECT).astype(np.float32); return o,lambda x,y:((x-cx)/s+W/2,(y-cy)/s+H/2)
def luce(f,x,y,r,c,a):   # bagliore vero, sommato
    H,W=f.shape[:2]; q=slice(int(max(0,y-3.5*r)),int(max(0,min(H,y+3.5*r)))),slice(int(max(0,x-3.5*r)),int(max(0,min(W,x+3.5*r)))); z=f[q]
    if z.size: v,u=np.mgrid[q].astype(np.float32); f[q]=np.clip(z+np.exp(-((u-x)**2+(v-y)**2)/(2*r*r))[...,None]*np.array(c,np.float32)*a,0,255)
def scintille(f,to,t,punti,c,n=40,forza=1):
    r=np.random.default_rng(4); W=f.shape[1]
    for i in range(n):
        x,y=punti[i%len(punti)]; e=(t*r.uniform(.5,1.1)+r.random())%1; X=x+r.normal(0,60)+50*math.sin(e*5+i); Y=y+20-e*r.uniform(200,560); a,b=to(X,Y); g=to(1,0)[0]-to(0,0)[0]; luce(f,a,b,max(.8,r.uniform(1.6,3.6)*g),c,2.2*forza*math.sin(e*math.pi))
def neve(f,t,K,n=130):
    r=np.random.default_rng(6); H,W=f.shape[:2]; m=np.zeros((H,W),np.float32)
    for i in range(n):
        z=r.uniform(.3,1)**2+.08; x=(r.uniform(0,1300)-t*z*260+25*math.sin(t*1.5+i))%1300-100; y=(r.uniform(0,2000)+t*z*430)%2000-40; R=max(1,(2+9*z)*K); L=6*z*K; cv2.line(m,(int(x*K*16),int(y*K*16)),(int((x*K+L*.6)*16),int((y*K-L)*16)),float(.35+.5*(1-z)),max(1,int(R)),cv2.LINE_AA,4)
    m=cv2.GaussianBlur(m,(0,0),1.6*K*1.4); f[:]=np.clip(f+m[...,None]*np.array([255,245,235]),0,255)
