# wall ball di Gemini con la palla che sale al bersaglio alto: hyrox/wall.py scala da a uscita   (dalla cartella corsa, dopo misura.py; fotogrammi a 30 al secondo)
# la palla si stacca quando le mani la spingono ancora verso l'alto, e da li' alla presa vola con una gravita' sola: niente pieghe, cambia verso solo sul muro
import sys,os,subprocess; SC_,DA,A,U=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]),sys.argv[4]; sys.argv=['film.py','0','0','1',SC_,'x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import cv2,numpy as np,film2 as C,film as F; sys.path.insert(0,'hyrox'); import testa as TT      # la testa col codino, uguale in tutte le scene
K=F.K; S=1.16; TE=1560; XU=330; MU=870; BERS=540; GR=2700.; X0=610; Y0=674; RB=48; SP=1.6
M=np.load('hyrox/w/palla.npy'); V=[(44,62),(91,107),(142,158),(184,201)]      # (ultimo fotogramma con la palla in mano, primo con la palla ripresa)
su=lambda x,y:np.array((XU+(x-X0)*S,TE+(y-Y0)*S))
def leggi(n): return cv2.imread(f'hyrox/w/{n+1:03d}.png').astype(np.float32)
def chiave(n,via=False):
    b=leggi(n); m=np.maximum(b[...,0],b[...,2]); e=b[...,1]-m; a=1-np.clip((e-14)/46,0,1); a[:,925:]=0
    if via:
        y,x=np.mgrid[:720,:1280]; cx,cy=centro(n); d=np.hypot(x-cx,y-cy)<RB+5; pelle=(b[...,2]>120)&(b[...,2]-b[...,0]>28)&(b[...,1]>b[...,0]+6)&(b[...,2]>b[...,1]); k,l,st,_=cv2.connectedComponentsWithStats((pelle&(a>.5)).astype(np.uint8))
        pelle=np.isin(l,[j for j in range(1,k) if st[j,4]>150]); a=np.where(d,a*cv2.GaussianBlur(cv2.dilate(pelle.astype(np.float32),np.ones((3,3))),(3,3),0),a)
        if cx>840: a[:180,int(cx-RB-4):]=0
    b[...,1]=np.minimum(b[...,1],m+6); return TT.metti(np.dstack([b,a*255]),n,'w')
_c={}
def centro(n):                  # il disco della palla, cercato attorno alla striscia magenta
    if n not in _c:
        b=leggi(n); s=((b.max(2)<95)|((b[...,2]>140)&(b[...,1]<90))).astype(np.float32); y,x=np.mgrid[-60:61,-60:61]; r=np.hypot(x,y); k=(r<RB).astype(np.float32)/(np.pi*RB**2)-((r>=RB+1)&(r<RB+9)).astype(np.float32)/(np.pi*((RB+9)**2-(RB+1)**2)); q=cv2.filter2D(s,-1,k,borderType=cv2.BORDER_CONSTANT)
        mx,my=int(M[n,1]),int(M[n,2]); x0,y0=max(0,mx-12),max(0,my-12); w=q[y0:my+13,x0:mx+13]; j=np.unravel_index(np.argmax(w),w.shape); _c[n]=(x0+j[1],y0+j[0])
    return _c[n]
b=leggi(50); cx,cy=centro(50); m=1-np.clip((b[...,1]-np.maximum(b[...,0],b[...,2])-14)/46,0,1); yy,xx=np.mgrid[:720,:1280]; PA=np.dstack([b,255*m*(np.hypot(xx-cx,yy-cy)<RB+3)])[cy-RB-4:cy+RB+5,cx-RB-4:cx+RB+5]; AP=M[50,3]; RA=RB*S; XM=MU-RA*.96
# tempi: la spinta accelera, il volo dura quanto vuole la gravita'
G=[]; t=0.; p=0
for a,z in V:
    P0,P1=su(*centro(a)),su(*centro(z)); ts=np.sqrt(2*(P0[1]-BERS)/GR); tg=np.sqrt(2*(P1[1]-BERS)/GR); q=a-7; G.append((t,t+(q-p)/24,p,q,None)); t+=(q-p)/24; G.append((t,t+7/24/1.35,q,a,None)); t+=7/24/1.35; G.append((t,t+ts+tg,a,z,(P0,P1,ts,tg,M[a,3],M[z,3]))); t+=ts+tg; p=z
G.append((t,t+(206-p)/24,p,206,None)); FINE=G[-1][1]
def scena(t):
    f=C.fondo(0,430,TE,1.25,(165,25,215)); F.met(f,np.array((34,30,32)),(F.xx>MU).astype(np.float32)); F.met(f,np.array((200,90,245)),(np.abs(F.xx-MU)<4).astype(np.float32))
    for a,b_,c in ((34,92,(255,255,255)),(26,71,F.RO),(17,47,(255,255,255)),(9,25,F.RO)): F.met(f,np.array(c,np.float32),np.clip((1-np.hypot((F.xx-MU)/a,(F.yy-BERS)/b_))*a*K,0,1))
    t0,t1,a,b,v=next((g for g in G if g[0]<=t<g[1]),G[-1]); u=(t-t0)/(t1-t0); F.omb(f,XU+10,TE,150,True)
    if v and t-t0>1e-6:
        h=u; h=.5+np.sign(h-.5)*.5*abs(2*h-1)**1.5; n=min(b-1,a+1+int(h*(b-a-1))); F.spr(f,chiave(n,True),X0,Y0,XU,TE,S); P0,P1,ts,tg,r0,r1=v; d=t-t0
        x=P0[0]+(XM-P0[0])*d/ts if d<ts else XM+(P1[0]-XM)*(d-ts)/tg; y=BERS+GR/2*(d-ts)**2; F.spr(f,PA,PA.shape[1]/2,PA.shape[0]/2,x,y,S,rot=-(r0+(r1-r0)*u-AP)); e=d-ts
        if 0<e<.2: F.cerchio(f,MU-4,BERS,70+e*420,(255,255,255),9*(1-e/.2)+1,(1-e/.2)*.7)
    else: F.spr(f,chiave(min(b-1,a+int(u*(b-a)+1e-6)) if not v else a),X0,Y0,XU,TE,S)
    F.logo(f,175,250,190); return np.clip(f,0,255).astype(np.uint8)
if A==0: print('durata',round(FINE,2),[(np.round(g[4][0]),np.round(g[4][1]),round(g[4][2]+g[4][3],2)) for g in G if g[4]]); sys.exit()
if U.endswith('.png'): t0=G[2][0]; h=int(380*K),int(1640*K); cv2.imwrite(U,np.vstack([np.hstack([scena(t0+(i+r*9-4)/15)[h[0]:h[1]] for i in range(9)]) for r in range(3)])); sys.exit()
p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{F.WW}x{F.HH}','-r','30','-i','-','-c:v','libx264','-crf','20','-pix_fmt','yuv420p',U],stdin=subprocess.PIPE)
for n in range(DA,A): p.stdin.write(scena(n/30).tobytes())
p.stdin.close(); p.wait()
