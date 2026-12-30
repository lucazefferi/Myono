# Il runner smontato in pezzi e fatto correre con angoli continui: ogni fotogramma e' una posa nuova
import cv2,numpy as np,math
from scipy.interpolate import CubicSpline
A1=cv2.imread('a/lungo1.png',-1); A6=cv2.imread('a/lungo6.png',-1)
def pol(pts,morb=1.0,cer=()):
    m=np.zeros((800,640),np.uint8); cv2.fillPoly(m,[np.array(pts,np.int32)],255); [cv2.circle(m,c,r,255,-1,cv2.LINE_AA) for c,r in cer]; return cv2.GaussianBlur(m,(0,0),morb).astype(np.float32)/255
def giallo(z): h=cv2.cvtColor(z[...,:3],cv2.COLOR_BGR2HSV); return ((h[...,0]>22)&(h[...,0]<42)&(h[...,1]>120)&(h[...,2]>70))
def pezzo(z,m): z=z.copy().astype(np.float32); z[...,3]*=m; z[...,:3]*=z[...,3:]/255; return z
H=(320,395); G=(371,521); C=(376,668); SP=(338,200); SL=(388,207)
LC=math.hypot(G[0]-H[0],G[1]-H[1]); LG=math.hypot(C[0]-G[0],C[1]-G[1]); QC=math.degrees(math.atan2(G[0]-H[0],G[1]-H[1])); QG=math.degrees(math.atan2(C[0]-G[0],C[1]-G[1]))
b=A1.copy(); cv2.fillPoly(b,[np.array([(296,392),(350,392),(371,441),(330,470),(303,466)],np.int32)],(34,31,32,255),cv2.LINE_AA)   # la coscia continua sotto il pantaloncino
coscia=pezzo(b,pol([(296,392),(352,392),(374,440),(388,480),(395,512),(393,524),(349,524),(338,503),(303,466)],.8,[(G,22)]))
stinco=pezzo(A1,pol([(347,521),(396,521),(394,600),(392,640),(393,664),(358,668),(352,630),(338,585)],.8,[(G,22),((376,664),16)]))
scarpa=pezzo(A1,pol([(340,672),(362,660),(385,664),(395,655),(425,655),(475,690),(475,735),(340,735)],.6))
panno=pezzo(A1,pol([(270,392),(300,352),(350,368),(357,405),(374,443),(330,444),(329,455),(319,462),(297,470),(284,446)],.8))
b=A1.copy(); cv2.fillPoly(b,[np.array([(276,348),(300,338),(330,345),(338,372),(300,372),(272,368)],np.int32)],(36,33,36,255),cv2.LINE_AA)
bacino=pezzo(b,pol([(266,350),(286,338),(330,345),(358,372),(360,404),(340,420),(300,428),(268,418),(252,395)],2.2))
BR=[(326,160),(350,163),(368,185),(367,212),(354,236),(322,243),(312,238),(274,238),(286,286),(302,300),(334,322),(336,344),(312,356),(288,349),(280,320),(238,264),(218,230),(230,212),(275,188),(305,168)]
g=giallo(A6); w=A6.copy(); w[...,3]=np.where(cv2.dilate(g.astype(np.uint8),np.ones((3,3)))>0,0,w[...,3]); braccio=pezzo(w,pol(BR,.5))
GO=(243,227)   # gomito: l'avambraccio si piega da solo
omero=pezzo(w,pol([(326,160),(350,163),(368,185),(367,212),(354,236),(322,243),(312,238),(274,238),(262,240),(238,250),(218,230),(230,212),(275,188),(305,168)],.5)); avam=pezzo(w,pol([(224,236),(238,222),(266,226),(286,286),(302,300),(334,322),(336,344),(312,356),(288,349),(280,320),(238,264)],.5,[(GO,17)]))
def piega(z,cx,cy,g,lar=26):   # la punta della scarpa si piega sull'avampiede
    yy,xx=np.mgrid[0:z.shape[0],0:z.shape[1]].astype(np.float32); k=np.clip((xx-cx+lar/2)/lar,0,1); k=np.radians(g)*k*k*(3-2*k); return cv2.remap(z,(cx+(xx-cx)*np.cos(k)-(yy-cy)*np.sin(k)).astype(np.float32),(cy+(xx-cx)*np.sin(k)+(yy-cy)*np.cos(k)).astype(np.float32),cv2.INTER_LINEAR)
t=A6.copy(); no=(pol(BR,.1)>.4)&~g; t[no]=0
yy,xx=np.mgrid[0:800,0:640]; far=(yy>200)&(xx>404)&~cv2.dilate(g.astype(np.uint8),np.ones((3,3))).astype(bool); t[far]=0; t[(yy>388)]=0
fondo=np.zeros((800,640,4),np.uint8); sag=np.array([(348,164),(322,176),(306,205),(300,238),(302,298),(284,328),(282,343),(330,350),(372,330),(385,200)],np.int32); cv2.fillPoly(fondo,[sag],(24,222,214,255),cv2.LINE_AA); cv2.fillPoly(fondo,[np.array([(306,205),(300,238),(302,298),(284,328),(282,343),(312,346),(330,290),(322,240)],np.int32)],(10,178,172,255),cv2.LINE_AA); cv2.polylines(fondo,[sag[:7]],False,(20,40,40,255),2,cv2.LINE_AA)
cv2.circle(fondo,(337,203),34,(40,55,85,255),-1,cv2.LINE_AA); cv2.circle(fondo,(337,203),32,(140,185,240,255),-1,cv2.LINE_AA)
al=t[...,3:].astype(np.float32)/255; busto=(t[...,:3]*al+fondo[...,:3].astype(np.float32)*(fondo[...,3:]/255.)*(1-al)); busto=np.dstack([busto,np.maximum(t[...,3],fondo[...,3]*(1-al[...,0]))]).astype(np.float32)
DRITTO=12   # gradi tolti all'inclinazione del disegno; la testa ne riprende 10, cosi' guarda avanti
gy,gx=np.mgrid[0:800,0:640].astype(np.float32); te=np.radians(10)*np.clip((192-gy+(gx-395)*.25)/42,0,1); te=te*te*(3-2*te/np.radians(10))/np.radians(10) if False else te; ca_,sa_=np.cos(te),np.sin(te); busto=cv2.remap(busto,(393+(gx-393)*ca_+(gy-178)*sa_).astype(np.float32),(178-(gx-393)*sa_+(gy-178)*ca_).astype(np.float32),cv2.INTER_CUBIC); busto=np.clip(busto,0,255)
MEZ={}
def buio(z,k): q=z.copy(); q[...,:3]*=k; return q
SCA=[piega(scarpa,430,716,-g) for g in range(0,40,3)]
LONT=[buio(coscia,.62),buio(stinco,.62),[buio(z,.8) for z in SCA],buio(panno,.62),buio(omero,.62),buio(avam,.62)]
per=lambda f,v:CubicSpline(np.r_[np.array(f)-1,f,np.array(f)+1],np.tile(v,3))
FA=[0,.10,.20,.30,.40,.52,.66,.78,.90]
#      contatto carico  mezzo  spinta  stacco richiamo ginocchio  avanti  apre
COR=dict(c=per(FA,[24,17,3,-14,-17,4,38,46,35]),g=per(FA,[20,36,36,20,46,98,88,50,20]),p=per(FA,[2,0,0,-22,-58,-62,-28,-4,5]))
LUN=dict(c=per(FA,[37,27,8,-20,-26,-2,38,52,48]),g=per(FA,[9,26,32,14,34,88,86,46,11]),p=per(FA,[21,3,0,-26,-66,-66,-24,8,22]))
def gamba(u,m):
    u%=1; c,k,p=[COR[n](u)*(1-m)+LUN[n](u)*m for n in 'cgp']; a=math.radians(c); s=math.radians(c-k); gi=(LC*math.sin(a),LC*math.cos(a)); ca=(gi[0]+LG*math.sin(s),gi[1]+LG*math.cos(s)); r=math.radians(p); q=lambda x,y:(ca[0]+x*math.cos(r)+y*math.sin(r),ca[1]-x*math.sin(r)+y*math.cos(r))
    return dict(suolo=.12<u<.44,c=float(c),s=float(c-k),p=float(p),gi=gi,ca=ca,tac=q(-24,48),pun=q(50,55),basso=max(q(-24,48)[1],q(20,56)[1],q(50,55)[1],q(84,36)[1] if not .12<u<.44 else -9))
TAB={}
def tab(m):   # altezza del bacino e strada percorsa, dal piede che sta a terra (niente piede che scivola)
    k=round(m,2)
    if k in TAB: return TAB[k]
    n=200; U=np.arange(n+1)/n*.5; L=[gamba(u,k) for u in U]; M=[gamba(u+.5,k) for u in U]; h=np.array([max(a['basso'],b['basso']) for a,b in zip(L,M)]); fine=.33; i=int(fine/.5*n); v=np.zeros(n+1); x=np.array([l['tac'][0]*.5+l['pun'][0]*.5 for l in L]); d=-np.diff(x); d[i:]=d[2:i].mean(); d=np.maximum(d,0); d[-8:]=np.linspace(d[i],d[0],8)
    h0,h1=L[i]['basso'],M[-1]['basso']; vo=np.linspace(0,1,n+1-i); y=h.copy(); y[:i+1]=[l['basso'] for l in L[:i+1]]; y[i:]=h0*(1-vo)+h1*vo+26*4*vo*(1-vo); y=np.convolve(np.r_[y[-9:-1],y,y[1:9]],np.ones(9)/9,'same')[8:-8]
    TAB[k]=(U,y,np.r_[0,np.cumsum(d)]); return TAB[k]
def strada(u,m): U,_,s=tab(m); n=math.floor(u*2); return n*s[-1]+np.interp(u-n*.5,U,s)
def posa(u,m): U,y,_=tab(m); return float(np.interp((u%1)%.5,U,y))
def disegna(Z,u,m,x,hy,sc,K):
    HH,WW=Z.shape[:2]; V,W=gamba(u,m),gamba(u+.5,m); w2=2*math.pi*u
    def put(z,ax,ay,X,Y,rot,sx=1):
        a=math.radians(rot); c,s=math.cos(a)*sc*K,math.sin(a)*sc*K; M=np.array([[c*sx,s,0],[-s*sx,c,0]],np.float32); M[0,2]=X*K-M[0,0]*ax-s*ay; M[1,2]=Y*K-M[1,0]*ax-c*ay; k=sc*K
        if k<.62:
            if id(z) not in MEZ: MEZ[id(z)]=cv2.resize(z,None,fx=.5,fy=.5,interpolation=cv2.INTER_AREA)
            z=MEZ[id(z)]; M[:,:2]*=2
        h,w=z.shape[:2]; P=M[:,:2]@np.array([[0,w,0,w],[0,0,h,h]],np.float32)+M[:,2:]; x0,y0=max(0,int(P[0].min())),max(0,int(P[1].min())); x1,y1=min(WW,int(P[0].max())+2),min(HH,int(P[1].max())+2)
        if x1<=x0 or y1<=y0: return
        M[0,2]-=x0; M[1,2]-=y0; q=cv2.warpAffine(z,M,(x1-x0,y1-y0),flags=cv2.INTER_LINEAR if k<1.1 else cv2.INTER_CUBIC); Zr=Z[y0:y1,x0:x1]; Zr[:]=Zr*(1-np.clip(q[...,3:]/255,0,1))+q
    tw=math.cos(w2-.35)                       # torsione: bacino e spalle girano al contrario
    inc=-DRITTO+2.2*math.sin(2*w2+.6); an=math.radians(-inc); bx=3*math.sin(2*w2+.2)*sc
    T=lambda p:(x+bx+((p[0]-H[0])*math.cos(an)+(p[1]-H[1])*math.sin(an))*sc,hy+(-(p[0]-H[0])*math.sin(an)+(p[1]-H[1])*math.cos(an))*sc)
    amp=36+7*m; os=lambda q:46-amp*(math.cos(w2+2*math.pi*q-.3)+.10*math.cos(2*(w2+2*math.pi*q)-.4)); av=lambda q:-4+17*math.cos(w2+2*math.pi*q-.85)*-1   # il gomito segue la spalla in ritardo
    def leg(L,P,dx):
        X=x+dx*sc; put(P[0],*H,X,hy,L['c']-QC); put(P[1],*G,X+L['gi'][0]*sc,hy+L['gi'][1]*sc,L['s']-QG); g=min(12,max(0,int(round((-L['p']-6)/3)))) if L['p']<0 and L['suolo'] else 0; put(P[2][g],*C,X+L['ca'][0]*sc,hy+L['ca'][1]*sc,L['p']); put(P[3],*H,X,hy,.82*(L['c']-QC))
    def arm(P,S_,q,dx,base):
        o=os(q)+base; X,Y=T(S_); X+=dx*sc; put(P[0],*SP,X,Y,o); a=math.radians(o); ex,ey=GO[0]-SP[0],GO[1]-SP[1]; put(P[1],*GO,X+(ex*math.cos(a)+ey*math.sin(a))*sc,Y+(-ex*math.sin(a)+ey*math.cos(a))*sc,o+av(q))
    arm(LONT[4:],SL,.5,9*tw,-4); leg(W,LONT,-7*tw); leg(V,(coscia,stinco,SCA,panno),7*tw); put(bacino,*H,x,hy,-inc*.35+1.5*tw); put(busto,*H,x+bx,hy,-inc,1-.035*abs(tw)); arm((omero,avam),SP,0,-10*tw,-4)
    S=lambda p:(x+7*tw*sc+p[0]*sc,hy+p[1]*sc); return dict(anca=(x,hy),gin=S(V['gi']),cav=S(V['ca']),tac=S(V['tac']),pun=S(V['pun']),gin2=(x+(W['gi'][0]-7*tw)*sc,hy+W['gi'][1]*sc),testa=T((410,120)),flex=V['c']-V['s'])
SUB=5
def corri(f,u,m,x,terra,sc,K,al=1,bordo=0,luce=1,du=0):
    """disegna il runner; u = fase (0 = la gamba vicina tocca terra), m = 1 passo lungo, 0 corretto, du = fase per fotogramma (mosso). Torna i punti utili"""
    HH,WW=f.shape[:2]; n=SUB if du>.004 else 1; A=0; P=None
    for i in range(n):
        v=u+du*.55*((i+.5)/n-.5) if n>1 else u; Z=np.zeros((HH,WW,4),np.float32); p=disegna(Z,v,m,x,terra-posa(v,m)*sc,sc,K); P=p if i==n//2 else P; A=A+Z
    Z=A/n; f[:]=f*(1-np.clip(Z[...,3:]/255,0,1)*al)+Z[...,:3]*al; return P
if __name__=='__main__':
    r=[]
    for m in (1,0):
        q=[]
        for i in range(10):
            f=np.full((400,270,3),(200,170,150),np.float32); corri(f,i/10,m,260,720,.95,.5); q.append(f)
        r.append(np.hstack(q))
    cv2.imwrite('prova.png',np.vstack(r)); print(tab(1)[2][-1],tab(0)[2][-1])
