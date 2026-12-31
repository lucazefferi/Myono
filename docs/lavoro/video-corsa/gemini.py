# Il runner animato da Gemini (clip di Davide) dentro il reel: fase continua, versione corretta ricavata dalla stessa clip
import cv2,numpy as np,math,json,os
D='/tmp/claude-0/s/063697067104/scratchpad/corsa/gem/'; M=json.load(open(D+'m.json')); X0,X1=330,860; HX,SUO=603-X0,668
def carica(i): f=cv2.imread(f'{D}f/{i+1:03d}.png')[:,X0:X1].astype(np.float32); return np.clip(f*(255/245.),0,255)
RI=.55   # quanto rientra il piede nella versione corretta
yy,xx=np.mgrid[0:720,0:X1-X0].astype(np.float32)
def liscia(a,b,v): k=np.clip((v-a)/(b-a),0,1); return k*k*(3-2*k)
def correggi(z,i,q=1.):
    """accorcia il passo: il piede davanti torna verso l'anca, il ginocchio cede in avanti"""
    o=M[i][0]-22; hx=HX   # punta davanti rispetto all'anca, meno mezza scarpa
    lim=62; s=q*RI*max(0,o-lim)
    if s<1: return z
    k=.30*liscia(360,500,yy)+.70*np.clip((yy-488)/128,0,1)**1.15; gin=9*(s/90)*np.exp(-((yy-495)/50)**2); d=(s*k-gin)*liscia(hx-8,hx+34,xx+0*yy)
    giu=7*(s/90)*liscia(380,640,yy)*liscia(hx,hx+40,xx); X=xx+d
    for _ in range(3): X=xx+(s*k-gin)*liscia(hx-8,hx+34,X)
    return cv2.remap(z,X.astype(np.float32),(yy-giu).astype(np.float32),cv2.INTER_CUBIC,borderMode=cv2.BORDER_REPLICATE)

A,B_=73,99; C0=75; PER=B_-A; SG=1.10; _c={}
def fluido(a,b,t):   # fotogramma intermedio: ogni punto segue il suo movimento
    if t<.02: return a
    g=[np.clip(cv2.cvtColor(z,cv2.COLOR_BGR2GRAY),0,255).astype(np.uint8) for z in (a,b)]; d=cv2.DISOpticalFlow_create(cv2.DISOPTICAL_FLOW_PRESET_MEDIUM); F1,F2=d.calc(g[0],g[1],None),d.calc(g[1],g[0],None); r=lambda z,F,k:cv2.remap(z,xx-F[...,0]*k,yy-F[...,1]*k,cv2.INTER_LINEAR,borderMode=cv2.BORDER_REPLICATE)
    return r(a,F1,t)*(1-t)+r(b,F2,1-t)*t
def intero(i):       # fotogramma del giro; gli ultimi quattro scivolano su quelli che precedono l'inizio
    if i not in _c: z=carica(i); w=(i-(B_-5))/5; _c[i]=fluido(z,carica(i-PER),w) if w>0 else z
    return _c[i]
def mis(i): w=(i-(B_-5))/5; return M[i][0]*(1-max(0,w))+M[i-PER][0]*max(0,w) if w>0 else M[i][0]
def rotula(z):       # la sporgenza davanti, a una coscia di distanza dall'anca: non il punto piu' avanzato, che a gamba tesa e' lo stinco
    d=z.max(2)<100; c={}
    for y in range(425,560):
        r=np.nonzero(d[y,HX-10:])[0]
        if len(r): c[y]=HX-10+r.max()
    y=next((y for y in c if np.hypot(c[y]-HX,y-392)>=114 and c[y]>HX+25),max(c,key=c.get))
    while y+6 in c and c[y+6]-c[y]>=3: y+=1
    return float(c[y]),float(y)
_s={}
def fotogramma(u,m,vel=1):
    p=A+((u*PER+C0-A)%PER); i=int(p); t=round(p-i) if vel>.012 else round((p-i)*12)/12; q=round(1-m,2)
    if t==1: i,t=i+1,0
    if i>=B_: i-=PER
    k=(i,t,q)
    if k not in _s:
        j=i+1 if i+1<B_ else A; z=fluido(intero(i),intero(j),t); o=mis(i)*(1-t)+mis(j)*t; M.append([o]); z=correggi(z,len(M)-1,q); M.pop(); o2=o-q*RI*max(0,o-22-62)
        X,Y=rotula(z); mx,mn=z.max(2),z.min(2); a=np.clip(np.maximum((mx-mn-45)/40,(150-mx)/40),0,1); a=cv2.GaussianBlur(a,(0,0),.7)
        if len(_s)>160: _s.clear()
        _s[k]=(np.dstack([np.clip(z*255/249,0,255),a*255]).astype(np.float32),o2,X-9,Y+8)
    return _s[k]
def strada(u,m): return u*858*SG*(.8+.2*m)
def gamba(u,m): return dict(tac=(105*SG if m else 55*SG,0),ca=(0,0))
def corri(f,u,m,x,terra,sc,K,du=1):
    z,o,kx,ky=fotogramma(u,m,du); H,W=f.shape[:2]; s=sc*SG*K; T=np.array([[s,0,x*K-HX*s],[0,s,terra*K-SUO*s]],np.float32); x0,y0=max(0,int(T[0,2])+1),max(0,int(T[1,2])+1); x1,y1=min(W,int(T[0,2]+z.shape[1]*s)-1),min(H,int(T[1,2]+z.shape[0]*s)-1); T[0,2]-=x0; T[1,2]-=y0
    vis=x1>x0 and y1>y0      # figura tutta fuori dallo schermo: si calcolano i punti, non si disegna
    if vis and s<.7: z=cv2.GaussianBlur(z,(0,0),.42/s)
    if vis: q=cv2.warpAffine(z,T,(x1-x0,y1-y0),flags=cv2.INTER_LINEAR if s<1 else cv2.INTER_CUBIC,borderMode=cv2.BORDER_REPLICATE); r=f[y0:y1,x0:x1]; a=np.clip(q[...,3:]/255,0,1); c=np.clip(q[...,:3],0,255); r[:]=r*(c/255)*(1-a)+c*a
    P=lambda X,Y:(x+(X-HX)*sc*SG,terra+(Y-SUO)*sc*SG); k=P(kx,ky); return dict(anca=P(HX,372),gin=k,gin2=k,tac=P(HX+o-88,SUO),pun=P(HX+o,SUO),cav=P(HX+o-76,SUO-50))
