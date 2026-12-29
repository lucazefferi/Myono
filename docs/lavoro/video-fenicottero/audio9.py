import wave,numpy as np,scipy.signal as sg,soundfile as sf
from piano7 import *
# le pause si aprono PRIMA del fruscio di ogni cambio scena: aperte dopo, il fruscio partiva, si fermava di colpo e ricominciava
_n={9.49:9.41,15.10:15.06,21.36:21.25,32.71:32.68,35.64:35.60}; _q=[]; _c=lambda v:_n.get(round(v,2),v)
for a in AUD: _q.append(('X',_c(a[1]),_c(a[2])) if a[0]=='X' else ('I',_c(a[1]),a[2]) if a[0]=='I' else a)
_i=next(i for i,a in enumerate(_q) if a[0]=='B'); PRE=21.36-21.25+_q[_i-1][2]*BT; _q[_i-1:_i+1]=[('B',_q[_i][1]+PRE)]; AUD=_q   # la musica sotto i polpacci e' un nastro unico
SR=48000; s=lambda t:int(round(t*SR)); C=s(.035); X=sf.read('src.wav',always_2d=True)[0]; I=sf.read('inst.wav',always_2d=True)[0]; I=np.vstack([I,np.zeros((max(0,len(X)-len(I)),2))])[:len(X)]; rg=np.random.default_rng(5)
bp=lambda x,a,b:sg.sosfilt(sg.butter(2,[a,b],'band',fs=SR,output='sos'),x); ts=lambda d:np.arange(int(d*SR))/SR
# la finestra di musica piu' pulita (senza effetti) vicino a un punto, sfasata di un numero pari di battiti
m=I.mean(1); hf=np.abs(bp(m,900,9000)); lf=np.abs(sg.sosfilt(sg.butter(2,140,'low',fs=SR,output='sos'),m)); pas=s(.02); HF=hf[:len(hf)//pas*pas].reshape(-1,pas).mean(1); LF=lf[:len(lf)//pas*pas].reshape(-1,pas).mean(1)
_B=[(120,400),(400,1200),(1200,3000),(3000,6000),(6000,11000)]; _E=[]
for lo,hi in _B: e=bp(m,lo,hi)**2; k=len(e)//pas; _E.append(10*np.log10(e[:k*pas].reshape(k,pas).mean(1)+1e-9))
_E=np.array(_E); usate=[]
def finestra(c,nb,raggio,basso=.55):   # la battuta piu' pulita del video: quella che sporge meno dal motivo comune a tutte
    C=[]; w=int(round(nb*BT/.02)); lfm=np.percentile(LF,60)
    for q in range(-200,201,2):
        a=c+q*BT; k=int(round(a/.02))
        if a<10.2 or a+nb*BT>41.0: continue
        l=LF[k:k+w].mean()
        if l<lfm*basso: continue
        C.append((a,_E[:,k:k+w]-20*np.log10(l/lfm)))
    R=np.percentile(np.array([e for _,e in C]),35,axis=0); P=[]
    for a,e in C:
        x=(e-R).clip(0)[1:]; P.append((x.mean()+.35*np.percentile(x,95)+.01*abs(a-c)/BT,a))
    P.sort(); 0 and print('   candidate',[(round(p,1),round(a,2)) for p,a in P[:4]],'peggiore',round(P[-1][0],1)); k0=int((c-4*BT)/.02); lr=np.median(LF[max(0,k0):int(c/.02)]) if c>4 else lfm; B_=[(p,a) for p,a in P if p<max(6.2,P[0][0]+.1)][:4]; return [(a,float(np.clip(lr/np.median(LF[int(a/.02):int(a/.02)+w]),.75,1.3))) for p,a in B_]   # le migliori, ognuna al livello del punto in cui entra
def nastro(c,dur,nb,raggio,g=1.):   # dur secondi di musica sola, con C campioni di rincorsa; piu' battute pulite a turno
    F_=finestra(c,2,raggio); F_=F_[:1] if dur<1.8 else F_; L=s(2*BT); f=s(.012); N=s(dur); o=np.zeros((N+C+2*f+L,2)); r=np.sin(np.linspace(0,np.pi/2,2*f))[:,None]; k=0
    while k*L<N+f:
        a,gg=F_[k%len(F_)]; p=I[s(a)-(C if k==0 else f):s(a)+L+f].copy()*g*gg; p[-2*f:]*=r[::-1]
        if k: p[:2*f]*=r
        i=C+k*L-(C if k==0 else f); o[i:i+len(p)]+=p; k+=1
    print('musica da',[(round(a,2),round(q,2)) for a,q in F_],'per %.2f s'%dur); return o[:N+C]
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
    else: d=a[1]; B=nastro(21.25,d,4,10); Z=tratto(t-C/SR,B,[('p34-48.wav',.13,3.99,P3+.13),('p34-48.wav',4.30,7.06,P4+4.30)],[(sof(.3,350,3200),S3-.15,-17),(sof(.7,300,2600),P3+.20,-20),(sub(80,38,.5),P3+3.40,-13),(sof(.3,350,3200),S4-.15,-19)]+colpo(TN)); attacca(Z,C); t+=d
print('durata',round(len(Y)/SR,3),'piano',round(FINE,3)); sf.write('col9.wav',np.clip(Y,-1,1),SR)
