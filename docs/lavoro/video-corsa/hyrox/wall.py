# wall ball di Gemini con la palla che sale al bersaglio alto: hyrox/wall.py scala da a uscita   (dalla cartella corsa; fotogrammi a 30 al secondo)
# l'uomo e' quello del video; quando la palla e' staccata dalle mani si toglie, il volo dura di piu' e la palla segue una parabola vera fino al bersaglio
import sys,os,subprocess; SC_,DA,A,U=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]),sys.argv[4]; sys.argv=['film.py','0','0','1',SC_,'x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import cv2,numpy as np,film2 as C,film as F
K=F.K; S=1.16; TE=1560; XU=330; MU=850; BERS=480; VOLO=.98; FINE=8.62
def chiave(n):
    b=cv2.imread(f'hyrox/w/{n+1:03d}.png').astype(np.float32); m=np.maximum(b[...,0],b[...,2]); e=b[...,1]-m; a=1-np.clip((e-14)/46,0,1); a[:,925:]=0; b[...,1]=np.minimum(b[...,1],m+6); return np.dstack([b,a*255])
def palla(z):                    # la palla staccata: una macchia tonda e larga un centinaio di pixel, lontana dal corpo
    n,l,st,ce=cv2.connectedComponentsWithStats((z[...,3]>110).astype(np.uint8)); r=[j for j in range(1,n) if 3000<st[j,4]<9500 and abs(st[j,2]-st[j,3])<14 and st[j,1]<230]; return (l==r[0],ce[r[0]]) if r else None
if not os.path.exists('hyrox/w/stacchi.npy'):
    o=[]
    for n in range(210):
        b=cv2.imread(f'hyrox/w/{n+1:03d}.png').astype(np.float32); e=b[...,1]-np.maximum(b[...,0],b[...,2]); sc=((b.max(2)<95)|((b[...,2]>170)&(b[...,1]<90))).astype(np.uint8); sc[300:]=0; p=palla(chiave(n)); o.append((1 if p else 0,)+(tuple(p[1]) if p else (0,0)))
    np.save('hyrox/w/stacchi.npy',np.array(o))
D=np.load('hyrox/w/stacchi.npy'); V=[]; n=0
while n<len(D):
    if D[n,0]:
        a=n
        while n<len(D) and (D[n,0] or D[n:n+6,0].any() or n-a<5): n+=1
        V.append((a,n))           # staccata dal fotogramma a; n e' il primo di nuovo in mano
    else: n+=1
if __name__=='__main__' and A==0: print(V,[D[a,1:].round() for a,_ in V],[D[b-1,1:].round() for _,b in V]); sys.exit()
# tempo del reel -> fotogramma del video, con il volo allungato
TR=[]; t=0; prec=0
for a,b in V: t+=(a-prec)/24; TR.append((t,t+VOLO,a,b)); t+=VOLO; prec=b
def dove(t):
    add=0
    for t0,t1,a,b in TR:
        if t<t0: break
        if t<t1: h=(t-t0)/VOLO; return a+min(b-a-1,int(h*(b-a))),(a,b,h)
        add=(t1,b)
    if add: return int(add[1]+(t-add[0])*24),None
    return int(t*24),None
def ferma(n): z=chiave(n); p=palla(z); return p
NP=next(i for i in range(V[0][0],V[0][1]) if D[i,0] and D[i,1]<860); z=chiave(NP); m,ce=palla(z); m=cv2.dilate(m.astype(np.uint8),np.ones((5,5),np.uint8)); z[...,3]*=m; q=np.nonzero(z[...,3]>100); PA=z[q[0].min()-2:q[0].max()+3,q[1].min()-2:q[1].max()+3]; RA=PA.shape[1]/2*S
X0=610; Y0=674
su=lambda x,y:np.array((XU+(x-X0)*S,TE+(y-Y0)*S))
def scena(t):
    f=C.fondo(0,430,TE,1.25,(165,25,215)); F.met(f,np.array((58,17,52)),(F.xx>MU).astype(np.float32)); F.met(f,np.array((200,90,245)),(np.abs(F.xx-MU)<4).astype(np.float32))
    for a,b_,c in ((34,92,(255,255,255)),(26,71,F.RO),(17,47,(255,255,255)),(9,25,F.RO)): F.met(f,np.array(c,np.float32),np.clip((1-np.hypot((F.xx-MU)/a,(F.yy-BERS)/b_))*a*K,0,1))
    n,v=dove(t); z=chiave(n); F.omb(f,XU+10,TE,150,True)
    if v:
        p=palla(z)
        if p: z[...,3]*=1-cv2.dilate(p[0].astype(np.uint8),np.ones((9,9),np.uint8))
        else: z[:170,790:,3]=0       # palla sul muro bianco: resta solo il pezzo sul verde, via anche quello
    F.spr(f,z,X0,Y0,XU,TE,S)
    if v:
        a,b,h=v; P0=su(*D[a,1:]); P1=su(*D[max(i for i in range(a,b) if D[i,0]),1:]); W=np.array((MU-RA*.94,BERS)); hm=.44
        if h<hm: u=h/hm; P=np.array((P0[0]+(W[0]-P0[0])*u,P0[1]+(W[1]-P0[1])*(1-(1-u)**2)))
        else: u=(h-hm)/(1-hm); P=np.array((W[0]+(P1[0]-W[0])*(1-(1-u)**1.25),W[1]+(P1[1]-W[1])*(.25*u+.75*u*u)))
        F.spr(f,PA,PA.shape[1]/2,PA.shape[0]/2,P[0],P[1],S,rot=-38*np.sin(h*np.pi)); e=(h-hm)*VOLO
        if 0<e<.22: F.cerchio(f,MU-6,BERS,70+e*420,(255,255,255),10*(1-e/.22)+1,(1-e/.22)*.8)
    F.logo(f,175,250,190); return np.clip(f,0,255).astype(np.uint8)
if U.endswith('.png'): t0=TR[0][0]; cv2.imwrite(U,np.hstack([scena(t0+d) for d in (-.3,-.04,.02,.2,.43,.65,.95,1.02,1.3)])); sys.exit()
p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{F.WW}x{F.HH}','-r','30','-i','-','-c:v','libx264','-crf','20','-pix_fmt','yuv420p',U],stdin=subprocess.PIPE)
for n in range(DA,A): p.stdin.write(scena(n/30).tobytes())
p.stdin.close(); p.wait()
