# ritaglia i personaggi e i primi piani; il ginocchio diventa col leggings, la scarpa senza strisce di marca
import cv2,numpy as np
R='/tmp/claude-0/s/063697067104/scratchpad/ramo/docs/lavoro/video-corsa/reference/'
def alfa(im,s=235):   # bianco collegato al bordo = sfondo
    w=(im.min(2)>s).astype(np.uint8); n,l=cv2.connectedComponents(w); b=np.unique(np.r_[l[0],l[-1],l[:,0],l[:,-1]]); f=np.isin(l,b[b>0]); return (~f).astype(np.uint8)
def grande(a):
    n,l,st,_=cv2.connectedComponentsWithStats(a); k=1+np.argmax(st[1:,4]); return (l==k).astype(np.uint8)
def esci(im,a,n): 
    a=cv2.GaussianBlur(cv2.erode(a,np.ones((3,3),np.uint8))*255,(0,0),.9); cv2.imwrite('a/'+n+'.png',np.dstack([im,a]))
for q,f in (('lungo','orig.png'),('corto','corretta.png')):
    im=cv2.imread(f); a=alfa(im,232); n,l,st,_=cv2.connectedComponentsWithStats(a); k=sorted([i for i in range(1,n) if st[i,4]>20000],key=lambda i:st[i,0]+st[i,2]/2); print(q,len(k)); assert len(k)==6
    for z,i in enumerate(k,1):
        hx=(245,574,925,1291,1620,2010)[z-1]; c=np.full((800,640,3),255,np.uint8); m=np.zeros((800,640),np.uint8); x0=hx-320; xa,xb=max(0,x0),min(im.shape[1],x0+640); c[:,xa-x0:xb-x0]=im[150:950,xa:xb]; m[:,xa-x0:xb-x0]=(l==i)[150:950,xa:xb]; w=((c.min(2)>240)&((np.arange(800)[:,None]<420)|((np.arange(800)[:,None]<640)&(np.arange(640)[None]>300)))).astype(np.uint8); nn,ll,ss,_=cv2.connectedComponentsWithStats(w); [m.__setitem__(cv2.dilate((ll==j).astype(np.uint8),np.ones((3,3),np.uint8))>0,0) for j in range(1,nn) if ss[j,4]>120]; esci(c,m,f'{q}{z}')
g=cv2.imread('/root/.claude/uploads/097f8087-d9b0-5aa8-9bd5-7c012d52f0d7/291069ed-image.webp')
k=g[:,:890]; a=grande(alfa(k,238)); v=k.astype(float)@[.114,.587,.299]; t=np.clip((v-90)/140,0,1)[...,None]; line=np.clip(v/90,0,1)[...,None]; n=(np.array([30,24,24])*(1-t)+np.array([84,70,68])*t)*(.25+.75*line)
hl=np.clip((v-232)/18,0,1)[...,None]; n=n*(1-hl*.6)+np.array([170,150,150])*hl*.6; esci(cv2.flip(n.clip(0,255).astype(np.uint8),1),cv2.flip(a,1),'ginocchio')
s=cv2.imread(R+'scarpa-ammortizzata.webp'); a=alfa(s,240); P=np.zeros(a.shape,np.uint8); cv2.fillPoly(P,[np.array([(0,0),(1792,0),(1792,880),(1728,900),(1715,960),(1660,1030),(1560,1095),(1450,1140),(1300,1160),(1160,1167),(1050,1150),(950,1130),(865,1105),(840,1068),(700,1062),(640,1075),(540,1077),(430,1062),(340,1035),(230,1010),(140,975),(80,935),(55,880),(0,860)])],1); a=grande(cv2.morphologyEx(a*P,cv2.MORPH_OPEN,np.ones((5,5),np.uint8))); w=((s.min(2)>246)&(np.arange(a.shape[0])[:,None]<470)).astype(np.uint8); nn,ll,ss,_=cv2.connectedComponentsWithStats(w); [a.__setitem__(cv2.dilate((ll==j).astype(np.uint8),np.ones((3,3),np.uint8))>0,0) for j in range(1,nn) if ss[j,4]>1500]; esci(s,a,'scarpa')
q=cv2.imread(R+'scarpa-gara.webp'); a=grande(alfa(q,244)); esci(cv2.flip(q,1),cv2.flip(a,1),'gara')
def su(n,c=(120,70,60)):
    z=cv2.imread('a/'+n+'.png',-1).astype(float); return (z[...,:3]*z[...,3:]/255+np.array(c)*(1-z[...,3:]/255)).astype(np.uint8)
f=[cv2.resize(su(n),(int(500*su(n).shape[1]/su(n).shape[0]),500)) for n in ('gara','scarpa','lungo6','corto6','corto5')]; cv2.imwrite('prova.png',np.hstack(f))
f=cv2.imread(R+'runner-1-fermo.webp')[:1345,0:470]; cv2.imwrite('fondo.png',cv2.GaussianBlur(np.hstack([f,cv2.flip(f,1)]*3),(0,0),1.6))
