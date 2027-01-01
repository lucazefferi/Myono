# le clip nuove di Muse. Affondi: 24 disegni al secondo mischiati in 60 fotogrammi, qui si torna ai disegni veri. Vogatore: i fotogrammi sono gia' puliti.   hyrox/muse2.py m2|a2 [prova | da a] -> hyrox/k_m2/%03d.png, hyrox/k_a2/%03d.png
import cv2,numpy as np,os,sys
from concurrent.futures import ThreadPoolExecutor as TP
sys.path.insert(0,'hyrox'); import testa as TT
cv2.setNumThreads(1); D=sys.argv[1]; prova=sys.argv[2:]==['prova']; DA,AA=(int(v) for v in sys.argv[2:4]) if len(sys.argv)>3 else (0,189 if D=='a2' else 238); H,W=720,1280; yy,xx=np.mgrid[:H,:W]; os.makedirs('hyrox/k_'+D,exist_ok=True)
L=lambda k:cv2.imread(f'hyrox/{D}/{k+1:03d}.png').astype(np.float32)
def disegno(j):      # fotogrammi 5n: puliti. 5n+2 e 5n+3: quattro quinti del disegno di mezzo e un quinto del vicino
    n,r=divmod(j,2)
    if D=='m2': return L(2*j)      # il vogatore e' gia' continuo: un fotogramma si' e uno no, 30 al secondo
    return L(5*n) if r==0 else (((L(5*n+2)-.2*L(5*n))/.8+(L(5*n+3)-.2*L(5*n+5))/.8)/2).clip(0,255)
SC={}
# tre pose col contorno aperto, ripassate a mano; nella 47 lo spazio fra le ginocchia
MANO={45:[(404,550),(420,546),(446,546),(449,552),(441,564),(452,577),(465,578),(465,600),(410,600),(405,575)],49:[(496,594),(506,588),(520,586),(527,568),(530,582),(541,588),(552,585),(563,590),(565,605),(572,622),(585,628),(590,635),(587,645),(575,649),(560,645),(538,628),(508,608)],51:[(545,620),(551,612),(562,598),(568,595),(575,605),(590,606),(598,600),(605,606),(606,628),(597,640),(592,645),(570,640),(552,634)]}
VUOTO={47:[(643,474),(653,486),(651,495),(640,514),(633,526),(630,519),(638,505),(641,490)]}
def cut(j):
    f=disegno(j); f=f[:,::-1].copy() if D=='m2' else f; M=f.mean(2); S=f.max(2)-f.min(2); S=cv2.blur(S,(3,3))
    if D=='m2': bg=(S<7)&(((M>173)&(M<198))|((yy>575)&(M>118)&(M<198)))&~((xx-1030)**2+(yy-394)**2<98**2)
    else: bg=(S<9)&(((M>207)&(M<227))|((yy>636)&(M>158)&(M<227)))
    n,l,s,_=cv2.connectedComponentsWithStats(bg.astype(np.uint8),connectivity=4); ok=(s[:,4]>(60 if D=='m2' else 400)); ok|=(D=='m2')&(s[:,4]>25)&(s[:,0]<700)&(s[:,1]>180)&(s[:,1]<465); ok[0]=False
    if D=='a2': me=np.bincount(l.ravel(),M.ravel())/s[:,4]; ok|=(s[:,0]>485)&(s[:,1]>380)&(((s[:,4]>70)&(np.abs(me-218.3)<1.6))|((s[:,4]>30)&(s[:,0]>540)&(s[:,1]+s[:,3]<612))); ok[0]=False
    if D=='m2': ok|=(s[:,4]>9)&(s[:,1]<330)&(s[:,0]<560); ok&=~((s[:,0]>596)&(s[:,0]+s[:,2]<730)&(s[:,1]>462)&(s[:,1]+s[:,3]<602)); ok[0]=False
    bg=ok[l]
    if D=='m2': q=np.s_[466:604,596:730]; bg[q]=cv2.morphologyEx((~bg[q]).astype(np.uint8),cv2.MORPH_CLOSE,np.ones((7,7),np.uint8))==0
    fg=(~bg).astype(np.uint8); n,l,s,_=cv2.connectedComponentsWithStats(fg); fg=np.isin(l,[i for i in range(1,n) if s[i,4]>(300 if D=='a2' or s[i,1]>560 else 60)]); bg=~fg
    if D=='a2':
        E=lambda n:cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(n,n)); se=cv2.morphologyEx(((M>231)&(S<16)&(yy>500)).astype(np.uint8),cv2.MORPH_OPEN,E(5)); n,l,s,_=cv2.connectedComponentsWithStats(se); se=np.isin(l,[i for i in range(1,n) if s[i,4]>50]).astype(np.uint8)      # le scarpe: bianche su grigio chiaro. Lo sfondo entra da fuori ma non passa dai varchi stretti del contorno
        sf=((S<9)&(((M>207)&(M<227))|((yy>630)&(M>158)&(M<227)))).astype(np.uint8); n,l=cv2.connectedComponents(cv2.erode(sf,E(9))); li=np.bincount(l.ravel()); me=np.bincount(l.ravel(),M.ravel())/li; buchi=(li>90)&(np.abs(me-218.3)<1.6)&(np.bincount(l.ravel(),xx.ravel())/li>505); buchi[0]=False; buchi[l[5,5]]=True; fuori=(cv2.dilate(buchi[l].astype(np.uint8),E(9))>0)&(sf>0); pe=cv2.boxFilter((S>40).astype(np.float32),-1,(3,3))>.3
        c=((~fuori)&(cv2.dilate(se,E(75))>0)&~pe&(yy>500)).astype(np.uint8); c=cv2.morphologyEx(c,cv2.MORPH_OPEN,E(7)); n,l,s,_=cv2.connectedComponentsWithStats(c); c=np.isin(l,[i for i in range(1,n) if s[i,4]>300 and se[l==i].any()]).astype(np.uint8); c=cv2.morphologyEx(c,cv2.MORPH_CLOSE,E(5))
        if j in MANO: cv2.fillPoly(c,[np.int32(MANO[j])],1); c[pe]=0
        SC[j]=c
        for _ in range(5): fg&=~((cv2.dilate((~fg).astype(np.uint8),np.ones((3,3),np.uint8))>0)&(M>196)&(S<30)&(c==0))      # l'alone chiaro attorno alla pelle
        fg=cv2.morphologyEx((fg&((c>0)|(yy<560)|(S>30)|(M<150))).astype(np.uint8),cv2.MORPH_OPEN,E(3)); fg=((fg>0)|(c>0)); n,l,s,_=cv2.connectedComponentsWithStats(fg.astype(np.uint8)); fg=np.isin(l,[i for i in range(1,n) if s[i,4]>900]); bg=~fg
    if D=='a2' and j in VUOTO: v=np.zeros((H,W),np.uint8); cv2.fillPoly(v,[np.int32(VUOTO[j])],1); bg=bg|(v>0); fg=~bg
    _,e=cv2.distanceTransformWithLabels(fg.astype(np.uint8),cv2.DIST_L2,5,labelType=cv2.DIST_LABEL_PIXEL); co=np.zeros((e.max()+1,3),np.float32); co[e[bg]]=cv2.blur(f,(3,3))[bg]; z=TT.bordo(f,bg,co[e])
    if D=='m2': giu=(yy>560)[...,None]; z=np.where(giu,np.dstack([f,(1-cv2.GaussianBlur(bg.astype(np.float32),(0,0),.7))*255]),z)
    return z
# la testa col codino sugli affondi: l'orecchio seguito disegno per disegno
VA=(np.array([(268,186),(296,128),(388,56),(545,56),(662,92),(662,160),(662,190),(676,300),(656,342),(640,432),(582,452),(528,428),(512,380),(470,328),(440,312),(400,298),(330,292),(288,238)],float)/4+(540,20))-(648,87.5)
def segui():
    t=disegno(0); MO={a:cv2.warpAffine(t,cv2.getRotationMatrix2D((648,87.5),a,1),(W,H),borderValue=(218,218,218))[34:92,608:700].astype(np.uint8) for a in np.arange(-10,10.1,2)}
    def uno(j):
        z=disegno(j)[10:330,520:800].astype(np.uint8); b=(-1,)
        for a,m in MO.items():
            _,v,_,p=cv2.minMaxLoc(cv2.matchTemplate(z,m,cv2.TM_CCOEFF_NORMED))
            if v>b[0]: b=(v,a,p[0]+520+648-608,p[1]+10+87.5-34)
        return b
    with TP(4) as ex: r=np.array(list(ex.map(uno,range(189))))
    print('testa',r[:,0].min().round(2),r[:,1].min(),r[:,1].max()); np.save('hyrox/testa_a2.npy',r)
_te={}
def testa(z,j):
    if not _te:
        from scipy.ndimage import gaussian_filter1d as gf,median_filter as mf
        r=np.load('hyrox/testa_a2.npy'); _te.update(a=gf(mf(r[:,1],5),2),x=gf(mf(r[:,2],3),.7),y=gf(mf(r[:,3],3),.7),t=cv2.imread('hyrox/testa.png',-1).astype(np.float32))
    ex,ey,a=_te['x'][j],_te['y'][j],_te['a'][j]; th=np.deg2rad(a); c,n=np.cos(th),np.sin(th); P=np.stack([ex+VA[:,0]*c+VA[:,1]*n,ey-VA[:,0]*n+VA[:,1]*c],1); m=np.zeros((H,W),np.uint8); cv2.fillPoly(m,[np.int32(P.round())],255); m=cv2.GaussianBlur(cv2.dilate(m,np.ones((3,3),np.uint8)).astype(np.float32)/255,(0,0),.7)
    h=cv2.warpAffine(_te['t'],TT.trasf(ex,ey,a,.76,12),(W,H),flags=cv2.INTER_LINEAR).clip(0,255); z=z.copy(); z[...,3]*=1-m; az=z[...,3:]/255; ah=h[...,3:]/255; o=az+ah*(1-az); z[...,:3]=(z[...,:3]*az+h[...,:3]*ah*(1-az))/np.maximum(o,1e-3); z[...,3]=o[...,0]*255; k=TT.scarpe(z.copy(),[(0,480),(W,480),(W,H),(0,H)]); return np.where((cv2.dilate(SC[j],np.ones((3,3),np.uint8))>0)[...,None],k,z)
def finito(j): z=cut(j); return testa(z,j) if D=='a2' else TT.scarpe(z,[(600,492),(668,470),(718,466),(728,500),(640,600),(598,590)])
def suole(j):      # le punte delle scarpe che toccano terra
    n,l,s,_=cv2.connectedComponentsWithStats(SC[j]); r=[]
    for i in range(1,n):
        y=np.nonzero((l==i).any(1))[0].max(); x=np.nonzero((l==i)[y-14:y+1].any(0))[0]; r.append((int(x.min()),int(x.max()),int(y)))
    return r
def salva(j): z=finito(j); cv2.imwrite(f'hyrox/k_{D}/{j:03d}.png',z.clip(0,255).astype(np.uint8),[cv2.IMWRITE_PNG_COMPRESSION,1])
if __name__=='__main__':
    if D=='a2' and not os.path.exists('hyrox/testa_a2.npy'): segui()
    for n in (3,9,30): a,b,m=disegno(2*n+1),L(5*n+5),L(5*n+4); print('controllo miscela',round(float(np.abs(m-.4*a-.6*b).mean()/max(.01,np.abs(a-b).mean())),3))
    if not prova:
        with TP(4) as ex: list(ex.map(salva,range(DA,AA)))
        if D=='a2': import json; json.dump({j:suole(j) for j in range(DA,AA)},open(f'hyrox/suole_{DA}.json','w'))
    O=[]
    for j in ((0,9,17,25,31,41) if D=='m2' else (1,11,13,19,25,31)):
        z=finito(j); a=z[...,3:]/255; q=(z[...,:3]*a+np.float32((150,30,170))*(1-a)).astype(np.uint8); O.append(q[60:690,100:1150] if D=='m2' else q[10:690,370:930])
    cv2.imwrite(f'hyrox/k_{D}.png',np.vstack([np.hstack(O[i:i+3]) for i in (0,3)]))
