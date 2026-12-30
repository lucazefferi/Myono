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
t=A6.copy(); no=(pol(BR,.1)>.4)&~g; t[no]=0
yy,xx=np.mgrid[0:800,0:640]; far=(yy>200)&(xx>404)&~cv2.dilate(g.astype(np.uint8),np.ones((3,3))).astype(bool); t[far]=0; t[(yy>388)]=0
fondo=np.zeros((800,640,4),np.uint8); sag=np.array([(348,164),(322,176),(306,205),(300,238),(302,298),(284,328),(282,343),(330,350),(372,330),(385,200)],np.int32); cv2.fillPoly(fondo,[sag],(24,222,214,255),cv2.LINE_AA); cv2.fillPoly(fondo,[np.array([(306,205),(300,238),(302,298),(284,328),(282,343),(312,346),(330,290),(322,240)],np.int32)],(10,178,172,255),cv2.LINE_AA); cv2.polylines(fondo,[sag[:7]],False,(20,40,40,255),2,cv2.LINE_AA)
cv2.circle(fondo,(337,203),34,(40,55,85,255),-1,cv2.LINE_AA); cv2.circle(fondo,(337,203),32,(140,185,240,255),-1,cv2.LINE_AA)
al=t[...,3:].astype(np.float32)/255; busto=(t[...,:3]*al+fondo[...,:3].astype(np.float32)*(fondo[...,3:]/255.)*(1-al)); busto=np.dstack([busto,np.maximum(t[...,3],fondo[...,3]*(1-al[...,0]))]).astype(np.float32)
MEZ={}
def buio(z,k): q=z.copy(); q[...,:3]*=k; return q
LONT=[buio(z,k) for z,k in ((coscia,.62),(stinco,.62),(scarpa,.8),(panno,.62),(braccio,.62))]
per=lambda f,v:CubicSpline(np.r_[np.array(f)-1,f,np.array(f)+1],np.tile(v,3))
FA=[0,.10,.20,.30,.40,.52,.66,.78,.90]
#      contatto carico  mezzo  spinta  stacco richiamo ginocchio  avanti  apre
COR=dict(c=per(FA,[24,17,3,-14,-17,4,38,46,35]),g=per(FA,[20,36,36,20,46,98,88,50,20]),p=per(FA,[2,0,0,-22,-58,-62,-28,-4,5]))
LUN=dict(c=per(FA,[37,27,8,-20,-26,-2,38,52,48]),g=per(FA,[9,26,32,14,34,88,86,46,11]),p=per(FA,[21,3,0,-26,-66,-66,-24,8,22]))
def gamba(u,m):
    u%=1; c,k,p=[COR[n](u)*(1-m)+LUN[n](u)*m for n in 'cgp']; a=math.radians(c); s=math.radians(c-k); gi=(LC*math.sin(a),LC*math.cos(a)); ca=(gi[0]+LG*math.sin(s),gi[1]+LG*math.cos(s)); r=math.radians(p); q=lambda x,y:(ca[0]+x*math.cos(r)+y*math.sin(r),ca[1]-x*math.sin(r)+y*math.cos(r))
    return dict(c=float(c),s=float(c-k),p=float(p),gi=gi,ca=ca,tac=q(-24,48),pun=q(50,55),basso=max(q(-24,48)[1],q(20,56)[1],q(50,55)[1],q(84,36)[1]))
TAB={}
def tab(m):   # altezza del bacino e strada percorsa, dal piede che sta a terra (niente piede che scivola)
    k=round(m,2)
    if k in TAB: return TAB[k]
    n=200; U=np.arange(n+1)/n*.5; L=[gamba(u,k) for u in U]; M=[gamba(u+.5,k) for u in U]; h=np.array([max(a['basso'],b['basso']) for a,b in zip(L,M)]); fine=.33; i=int(fine/.5*n); v=np.zeros(n+1); x=np.array([l['tac'][0]*.5+l['pun'][0]*.5 for l in L]); d=-np.diff(x); d[i:]=d[2:i].mean(); d=np.maximum(d,0); d[-8:]=np.linspace(d[i],d[0],8)
    h0,h1=L[i]['basso'],M[-1]['basso']; vo=np.linspace(0,1,n+1-i); y=h.copy(); y[:i+1]=[l['basso'] for l in L[:i+1]]; y[i:]=h0*(1-vo)+h1*vo+26*4*vo*(1-vo); y=np.convolve(np.r_[y[-9:-1],y,y[1:9]],np.ones(9)/9,'same')[8:-8]
    TAB[k]=(U,y,np.r_[0,np.cumsum(d)]); return TAB[k]
def strada(u,m): U,_,s=tab(m); n=math.floor(u*2); return n*s[-1]+np.interp(u-n*.5,U,s)
def posa(u,m): U,y,_=tab(m); return float(np.interp((u%1)%.5,U,y))
def corri(f,u,m,x,terra,sc,K,al=1,bordo=0,luce=1):
    """disegna il runner; u = fase (0 = la gamba vicina tocca terra), m = 1 passo lungo, 0 corretto. Torna i punti utili sullo schermo"""
    HH,WW=f.shape[:2]; hy=terra-posa(u,m)*sc; V,W=gamba(u,m),gamba(u+.5,m); Z=np.zeros((HH,WW,4),np.float32)
    def put(z,ax,ay,X,Y,rot):
        a=math.radians(rot); c,s=math.cos(a)*sc*K,math.sin(a)*sc*K; M=np.array([[c,s,0],[-s,c,0]],np.float32); M[0,2]=X*K-c*ax-s*ay; M[1,2]=Y*K+s*ax-c*ay; k=sc*K
        if k<.62:
            if id(z) not in MEZ: MEZ[id(z)]=cv2.resize(z,None,fx=.5,fy=.5,interpolation=cv2.INTER_AREA)
            z=MEZ[id(z)]; M[:,:2]*=2; M[:,2]+=0
        q=cv2.warpAffine(z,M,(WW,HH),flags=cv2.INTER_LINEAR if k<1.1 else cv2.INTER_CUBIC); Z[:]=Z*(1-np.clip(q[...,3:]/255,0,1))+q
    inc=3+2*math.sin(4*math.pi*u); an=math.radians(-inc); T=lambda p:(x+((p[0]-H[0])*math.cos(an)+(p[1]-H[1])*math.sin(an)*1)*sc,hy+(-(p[0]-H[0])*math.sin(an)+(p[1]-H[1])*math.cos(an))*sc)
    amp=38+6*m; br=lambda q:46-amp*math.cos(2*math.pi*(u+q)-.25)
    def leg(L,P):
        put(P[0],*H,x,hy,L['c']-QC); put(P[1],*G,x+L['gi'][0]*sc,hy+L['gi'][1]*sc,L['s']-QG); put(P[2],*C,x+L['ca'][0]*sc,hy+L['ca'][1]*sc,L['p']); put(P[3],*H,x,hy,.82*(L['c']-QC))
    put(LONT[4],*SP,*T(SL),br(.5)+inc*-1); leg(W,LONT); leg(V,(coscia,stinco,scarpa,panno)); put(bacino,*H,x,hy,-inc*.5); put(busto,*H,x,hy,-inc); put(braccio,*SP,*T(SP),br(0)-inc)
    if bordo: k=max(1,round(bordo*K)); h=cv2.GaussianBlur(cv2.dilate(Z[...,3],cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(2*k+1,2*k+1))),(0,0),.8)[...,None]/255; f[:]=f*(1-h*al)+255*h*al
    Z[...,:3]*=luce
    f[:]=f*(1-np.clip(Z[...,3:]/255,0,1)*al)+Z[...,:3]*al
    S=lambda p:(x+p[0]*sc,hy+p[1]*sc); return dict(anca=(x,hy),gin=S(V['gi']),cav=S(V['ca']),tac=S(V['tac']),pun=S(V['pun']),gin2=S(W['gi']),testa=T((410,120)),flex=V['c']-V['s'])
if __name__=='__main__':
    r=[]
    for m in (1,0):
        q=[]
        for i in range(10):
            f=np.full((400,270,3),(200,170,150),np.float32); corri(f,i/10,m,260,720,.95,.5); q.append(f)
        r.append(np.hstack(q))
    cv2.imwrite('prova.png',np.vstack(r)); print(tab(1)[2][-1],tab(0)[2][-1])
