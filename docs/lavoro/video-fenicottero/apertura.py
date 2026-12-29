# Fenicottero: apertura nuova. «Ecco i tre errori sulle gambe. Il terzo lo sbagliano tutti.» La faccia del terzo errore passa da 26,5 s a subito dopo l'apertura
import cv2,json,sys,os,numpy as np
from PIL import Image,ImageDraw,ImageFont
BT=60/138; D=json.load(open('voci/durate.json')); W=json.load(open('voci/parole.json')); H3=3.795; L1=round(H3+D['h3']['dur']+.12,3); FA=L1-.12; R0=5.99; R1=R0+4*BT; V0=6.055+4*BT; assert L1+D['l1']['dur']<R1+.02,(L1+D['l1']['dur'],R1)
json.dump(dict(H3=H3,L1=L1,R0=R0,R1=R1,V0=V0,FA=FA),open('punti.json','w')); F=30; N=1319; TZ=L1+W['l1'][1]
SCR=[(H3+W['h3'][0],'ECCO I'),(H3+W['h3'][2],'*TRE ERRORI*'),(H3+W['h3'][4],'SULLE *GAMBE*'),(L1+W['l1'][0],'IL *TERZO*'),(L1+W['l1'][2],'LO *SBAGLIANO*'),(L1+W['l1'][4],'*TUTTI*')]
im=lambda i:cv2.imread(f'src/{max(0,min(N-1,int(round(i)))):04d}.jpg'); BOX=(196,292)
def masc(a):
    b,g,r=[a[BOX[0]:BOX[1],:,i].astype(int) for i in range(3)]; m=((np.minimum(np.minimum(b,g),r)>150)|((b>165)&(g>150)&(r<130))).astype(np.uint8); m[:14,560:]=0; return cv2.dilate(m,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(27,27)))
M={}
def pulisci(i,lo,hi):
    a=im(i); m=np.zeros((BOX[1]-BOX[0],720),np.uint8)
    for j in range(max(lo,int(i)-7),min(hi,int(i)+8)):
        if j not in M: M[j]=masc(im(j))
        m|=M[j]
    if not m.any(): return a
    y0=BOX[0]-30; z=a[y0:BOX[1]+30].copy(); q=np.zeros(z.shape[:2],np.uint8); q[30:30+m.shape[0]]=m; s=cv2.resize(cv2.inpaint(cv2.resize(z,None,fx=.5,fy=.5,interpolation=cv2.INTER_AREA),(cv2.resize(q,None,fx=.5,fy=.5)>0).astype(np.uint8),7,cv2.INPAINT_TELEA),(720,z.shape[0]),interpolation=cv2.INTER_CUBIC); s=cv2.GaussianBlur(s,(0,0),5); w=cv2.GaussianBlur(q.astype(np.float32),(0,0),2.5)[...,None]; a[y0:BOX[1]+30]=(z*(1-w)+s*w).astype(np.uint8); return a
def scritta(a,s,al,k):
    c=74.7; fn=lambda c:ImageFont.truetype('jost900.ttf',c); parti=[(p,i%2) for i,p in enumerate(s.split('*')) if p]; L=sum(fn(c).getlength(p) for p,_ in parti)
    if L>600: c*=600/L; L=600
    c*=k; L*=k; f=fn(c); T=Image.new('RGBA',(720,160),(0,0,0,0)); d=ImageDraw.Draw(T); 
    for giro in (0,1):
        x=360-L/2
        for p,e in parti: d.text((x,80+c*.35),p,font=f,anchor='ls',fill=(10,5,24,255) if giro==0 else ((49,227,250,255) if e else (255,255,255,255)),stroke_width=round(c*.12) if giro==0 else 0,stroke_fill=(10,5,24,255)); x+=f.getlength(p)
    T=np.array(T).astype(float); w=T[...,3:]/255*al; y=235-80; z=a[y:y+160].astype(float); a[y:y+160]=(z*(1-w)+T[...,2::-1]*w).astype(np.uint8); return a
def quadro(n):
    t=n/F
    if t<3.735: return im(n)
    if t<V0-1e-6:
        if t<FA: a=pulisci(n,112,176)
        else: u=(t-FA)/(TZ-FA)*.365 if t<TZ else .365+(t-TZ)/(V0-TZ)*(1.79-.365-.034); a=pulisci(round((26.535+u)*F),797,849)
        i=max((j for j,(q,_) in enumerate(SCR) if q<=t+.03),default=-1)
        if i>=0:
            q,s=SCR[i]; e=1-(1-min(1,max(0,(t-q)/.22)))**3; fine=FA+.0 if i<3 else V0-.10; al=e*min(1,max(0,(fine-t)/.12)) if t<fine else 0
            if al>0: a=scritta(a,s,al,.95+.05*e)
        return a
    if t<26.535+4*BT: return im((t-4*BT)*F)
    return im(max(n,850))
if __name__=='__main__':
    os.makedirs('out',exist_ok=True)
    if sys.argv[1]=='foto':
        cv2.imwrite('c.png',np.vstack([np.hstack([cv2.resize(quadro(round(float(t)*F)),(300,533)) for t in r.split(',')]) for r in sys.argv[2:]]))
    else:
        for n in range(int(sys.argv[2]),int(sys.argv[3])): cv2.imwrite(f'out/{n:04d}.jpg',quadro(n),[1,95])
