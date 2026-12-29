import wave,numpy as np,scipy.signal as sg,soundfile as sf
from piano7 import *
SR=48000; s=lambda t:int(round(t*SR)); C=s(.035); X=sf.read('src.wav',always_2d=True)[0]; I=sf.read('inst.wav',always_2d=True)[0]; I=np.vstack([I,np.zeros((max(0,len(X)-len(I)),2))])[:len(X)]; rg=np.random.default_rng(5)
bp=lambda x,a,b:sg.sosfilt(sg.butter(2,[a,b],'band',fs=SR,output='sos'),x); ts=lambda d:np.arange(int(d*SR))/SR
# la finestra di musica piu' pulita (senza effetti) vicino a un punto, sfasata di un numero pari di battiti
m=I.mean(1); hf=np.abs(bp(m,900,9000)); lf=np.abs(sg.sosfilt(sg.butter(2,140,'low',fs=SR,output='sos'),m)); pas=s(.02); HF=hf[:len(hf)//pas*pas].reshape(-1,pas).mean(1); LF=lf[:len(lf)//pas*pas].reshape(-1,pas).mean(1)
def finestra(c,nb,raggio,basso=.55):
    best=None; lfm=np.percentile(LF,60)
    for q in range(-raggio,raggio+1,2):
        a=c+q*BT; b=a+nb*BT
        if a<3.9 or b>42.8: continue
        h=HF[int(a/.02):int(b/.02)]; l=LF[int(a/.02):int(b/.02)].mean()
        if l<lfm*basso: continue
        v=np.percentile(h,97)/np.median(h)+abs(np.log(l/lfm)); best=min(best,(v,a)) if best else (v,a)
    return best[1]
def nastro(c,dur,nb,raggio,g=1.):   # musica sola lunga dur, che comincia con la fase del punto c
    # torna dur secondi piu' C campioni di rincorsa, presi davvero da prima del punto scelto
    a=finestra(c,nb,raggio); L=s(nb*BT); f=s(.012); N=s(dur); o=np.zeros((N+C+2*f+L,2)); r=np.sin(np.linspace(0,np.pi/2,2*f))[:,None]; k=0
    while k*L<N+f:
        p=I[s(a)-(C if k==0 else f):s(a)+L+f].copy()*g; p[-2*f:]*=r[::-1]
        if k: p[:2*f]*=r
        i=C+k*L-(C if k==0 else f); o[i:i+len(p)]+=p; k+=1
    print('musica da %.2f per %.2f s'%(a,dur)); return o[:N+C]
sof=lambda d,a,b:bp(rg.normal(0,1,s(d)),a,b)*np.sin(np.pi*ts(d)/d)**2; ris=lambda d:bp(rg.normal(0,1,s(d)),300,4200)*(ts(d)/d)**2.2; sub=lambda f0,f1,d:(lambda t:np.sin(2*np.pi*np.cumsum(f0+(f1-f0)*(t/d)**.5)/SR)*np.exp(-t*4.5)*np.minimum(1,t/.004))(ts(d)); luce=lambda d:(lambda t:sum(np.sin(2*np.pi*f*t)*np.exp(-t*4)*a for f,a in ((660,.5),(990,.35),(1320,.2)))*np.minimum(1,t/.05))(ts(d))
colpo=lambda t:[(ris(.36),t-.36,-17),(sub(110,36,.9),t,-7),(bp(rg.normal(0,1,s(.5)),120,3500)*np.exp(-ts(.5)*11),t,-12)]
VR=np.percentile(np.abs(X[s(1.7):s(3.1)].mean(1)),97); rd=lambda p:sf.read(p)[0]
def tratto(t0,B,voci,eff):
    N=len(B); E=np.zeros(N); V=np.zeros(N)
    def met(Z,x,t):
        i=s(t)-s(t0); x=x[max(0,-i):]; i=max(0,i); k=min(len(x),N-i)
        if k>0: Z[i:i+k]+=x[:k]
    for x,t,db in eff: met(E,x/np.abs(x).max()*10**(db/20),t)
    for f,a,b,t in voci: v=rd(f)[s(a):s(b)].copy(); v[:200]*=np.linspace(0,1,200); v[-1600:]*=np.linspace(1,0,1600); met(V,v*VR*.92/np.percentile(np.abs(v),97),t)
    d=np.clip(np.sqrt(sg.fftconvolve(V**2,np.ones(2400)/2400,'same').clip(0))/.06,0,1); d=sg.fftconvolve(d,np.hanning(9600)/np.hanning(9600).sum(),'same').clip(0,1); return np.tanh((V+E*.8)[:,None]+B*(10**(-3.5*d/20))[:,None])
Y=np.zeros((0,2))
def attacca(Z,pre):   # Z comincia pre campioni prima del punto di giunzione
    global Y
    if len(Y)==0: Y=Z; return
    r=np.linspace(0,1,pre)[:,None]; Y=np.vstack([Y[:-pre],Y[-pre:]*np.sqrt(1-r)+Z[:pre]*np.sqrt(r),Z[pre:]])
t=0
for a in AUD:
    if a[0]=='X': Z=X[max(0,s(a[1])-C):s(a[2])]; attacca(Z,C); t+=a[2]-a[1]
    elif a[0]=='I': Z=nastro(a[1],a[2]*BT,2,6,1.15); attacca(Z,C); t+=a[2]*BT
    elif a[0]=='A': d=a[1]; B=nastro(R0-round(d/BT*1e6)/1e6*BT if False else R0-d+40*BT-int((R0-d+40*BT-12)/(2*BT))*2*BT,d,4,8); Z=tratto(t-C/SR,B,[('h3-48.wav',0,3.68,H3),('l1-48.wav',2.36,4.56,L1)],[(sof(.3,350,3200),3.60,-17),(ris(.32),3.90,-18),(sof(.8,500,5200),H3+2.30,-19),(luce(1.2),H3+3.05,-17),(sub(70,120,.5),H3+3.05,-14),(sof(.3,350,3200),R1-.10,-19)]+colpo(L1+.26)); attacca(Z,C); t+=d
    else: d=a[1]; B=nastro(21.36,d,4,10); Z=tratto(t-C/SR,B,[('p34-48.wav',0,3.99,P3),('p34-48.wav',4.30,7.06,P4+4.30)],[(sof(.7,300,2600),P3+.20,-20),(sub(80,38,.5),P3+3.40,-13),(sof(.3,350,3200),S4-.15,-19)]+colpo(TN)); attacca(Z,C); t+=d
print('durata',round(len(Y)/SR,3),'piano',round(FINE,3)); sf.write('col8.wav',np.clip(Y,-1,1),SR)
