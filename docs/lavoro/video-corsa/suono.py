import json,wave,numpy as np,scipy.signal as sg
J=json.load(open('tempi.json')); T,W,F=J['T'],J['W'],J['FINE']; SR=48000; N=int(F*SR); g=lambda k:T[k][0]; w=lambda k,i:W[k][i]; rg=np.random.default_rng(3); E=np.zeros(N); B=np.zeros(N)
ts=lambda d:np.arange(int(d*SR))/SR; fl=lambda x,a,b:sg.sosfilt(sg.butter(2,[a,b],'band',fs=SR,output='sos'),x); lp=lambda x,b:sg.sosfilt(sg.butter(2,b,'low',fs=SR,output='sos'),x)
def met(Z,x,t,db):
    i=max(0,int(t*SR)); n=min(len(x),N-i)
    if n>0: Z[i:i+n]+=x[:n]/max(1e-6,np.abs(x).max())*10**(db/20)
sof=lambda d=.28,a=300,b=2800:(lambda t:fl(rg.normal(0,1,len(t)),a,b)*np.sin(np.pi*t/d)**2)(ts(d)); sub=lambda f0,f1,d:(lambda t:np.sin(2*np.pi*np.cumsum(f0+(f1-f0)*(t/d)**.5)/SR)*np.exp(-t*4.5)*np.minimum(1,t/.004))(ts(d)); tac=lambda f=1500:(lambda t:np.sin(2*np.pi*f*t)*np.exp(-t*120)+fl(rg.normal(0,1,len(t)),1500,6000)*np.exp(-t*260)*.5)(ts(.08)); nota=lambda f,d=.9:(lambda t:(np.sin(2*np.pi*f*t)+.35*np.sin(2*np.pi*2*f*t)*np.exp(-t*3))*np.exp(-t*4.5)*np.minimum(1,t/.006))(ts(d))
male=lambda t:(met(E,sub(105,44,.45),t,-13),met(E,tac(420),t,-20)); bene=lambda t:(met(E,nota(660),t,-22),met(E,nota(990),t+.07,-24)); passa=lambda t:met(E,sof(),t-.14,-24)
fine=T['f1'][1]
g0=w('h1',5)-.02; met(E,sof(.75,300,4200),max(0,g0-.72),-13); met(E,sub(110,30,1.0),g0,-6)
for c in (g0+.78,g0+1.56): met(E,sub(74,38,.28),c,-9); met(E,sub(66,36,.26),c+.22,-12)
met(E,sof(.6,400,5000),T['h1'][1]-.30,-15); met(E,sof(1.2,250,3000),g('f1')-.5,-14); met(E,sub(60,34,1.4),g('f1')-.05,-9)
nv=int((T['f2'][1]+1.0-g('f1'))*SR); met(E,fl(rg.normal(0,1,nv),180,900)*np.sin(np.linspace(0,np.pi,nv))**.6*(.6+.4*np.sin(np.linspace(0,9,nv))),g('f1'),-27)
[(met(E,tac(900+150*i),w('s1',3+i),-17),met(E,sub(100,60,.2),w('s1',3+i),-18)) for i in range(3)]
for k in ('s1','a1','a2','x1','b1','c1','c2','f1'): passa(g(k)-.12)
P=lambda a,b,p,l:[met(E,fl(rg.normal(0,1,int(.1*SR)),140,1300)*np.exp(-ts(.1)*48),a+i*p,l) for i in range(int((b-a)/p))]
P(g('s1')-.1,g('a1')-.1,.385,-17); P(g('a1')-.1,g('a2')-.15,.45,-15); met(E,sof(.7,600,5000),w('x1',0)+.35,-17); male(w('a2',3)); male(w('a2',8)); bene(g('x1')-.12-2.95+.25)
M=np.zeros(N); colpi=[]; legno=lambda f:(lambda t:(np.sin(2*np.pi*f*t)+.45*np.sin(2*np.pi*2.71*f*t)*np.exp(-t*90))*np.exp(-t*75)*np.minimum(1,t/.0008)+fl(rg.normal(0,1,len(t)),2000,7000)*np.exp(-t*500)*.35)(ts(.09))
kb=w('b3',3); b_=g('b1')-.12; u0=(b_-(g('x1')-.52))*30/26   # u0: la fase con cui film.py entra nel punto 2; il metronomo: lento, poi fitto
for h in range(int(u0*2),int(u0*2)+80):
    uh=h*.5; kf=u0+(kb-b_)*28/26; tk=b_+(uh-u0)*26/28 if uh<=kf else kb+(uh-kf)*26/31.5
    if b_-.01<tk<g('c1')-.2: met(M,legno(950 if uh<kf-.01 else 1200),tk,-12); colpi.append(tk)      # solo il click, niente rumore di passi (Davide): si sente la frequenza salire
c_=g('c1')-.12; uc=u0+(kb-b_)*28/26+(c_-kb)*31.5/26   # punto 3: un passo a ogni appoggio
for h in range(int(uc*2)+1,int(uc*2)+20):
    tk=c_+(h*.5-uc)*26/30
    if tk<g('c2')-.2: met(E,fl(rg.normal(0,1,int(.1*SR)),140,1300)*np.exp(-ts(.1)*48),tk,-15)
male(w('b2',3)); male(w('b2',9)); met(E,sof(.6,500,4500),kb+.1,-17); [bene(w('b3',q)) for q in (4,9,12)]; met(E,sof(.8,400,5200),w('b4',7)-.6,-16); bene(w('b4',7)); met(E,sub(80,150,.35),w('b4',7),-13)

met(E,sub(60,34,1.1),w('c1',3),-10); met(E,tac(700),g('c2'),-18); met(E,sub(80,150,.35),w('c2',3),-13); bene(w('c2',4)); tp=g('f1')-.12; met(E,sof(.35,400,5200),tp-.05,-13); met(E,sub(150,60,.35),tp+.42,-9); [met(E,nota(v),tp+.44+.05*i,-19) for i,v in enumerate((880,1174.7,1568))]; met(E,sof(.6,300,5000),fine-.42,-11); met(E,sub(100,36,.9),fine+.1,-8); bene(fine+.16)
# musica sobria: 96 battiti, la minore, cassa morbida, basso e un tappeto
bt=60/126; ac=[(110,(220,261.6,329.6)),(87.3,(174.6,220,261.6)),(130.8,(196,261.6,329.6)),(98,(196,246.9,293.7))]; n=int(F/bt)+1
for i in range(n):
    t=i*bt; m=(i//8)%4; f0,ch=ac[m]
    if i%8==0:
        d=8*bt+.6; u=ts(d); pad=sum(sg.sawtooth(2*np.pi*f*u*(1+k)) for f in ch for k in (-.0025,.0025)); met(B,lp(pad,700)*np.minimum(1,u/.8)*np.minimum(1,(d-u)/.8),t,-25)
    if b_-.1<t<g('c1')-.2: continue      # nel punto 2 resta il tappeto: il tempo lo da' il metronomo
    met(B,sub(120,44,.30),t,-14 if i%2==0 else -30); u=ts(bt*.9); met(B,lp(np.sin(2*np.pi*f0/2*u)+.4*sg.square(2*np.pi*f0/2*u),260)*np.exp(-u*2.2)*np.minimum(1,u/.01),t,-19)
    if i%2: met(B,fl(rg.normal(0,1,int(.09*SR)),1200,5200)*np.exp(-ts(.09)*45),t,-27)
    for h in (.5,): met(B,fl(rg.normal(0,1,int(.03*SR)),6500,12000)*np.exp(-ts(.03)*160),t+h*bt,-33)
V=np.zeros(N)
for k in T: f=wave.open(f'voci/{k}.wav'); v=np.frombuffer(f.readframes(f.getnframes()),np.int16)/32768; v=v if f.getframerate()==SR else sg.resample_poly(v,SR,f.getframerate()); i=int((g(k)-.05)*SR); v=v[max(0,-i):]; i=max(0,i); m=min(len(v),N-i); V[i:i+m]+=v[:m]   # Giulio entra com'e'
d=np.clip(np.sqrt(sg.fftconvolve(V**2,np.ones(2400)/2400,'same').clip(0))/.05,0,1); d=sg.fftconvolve(d,np.hanning(9600)/np.hanning(9600).sum(),'same').clip(0,1); k=(np.sqrt((V[np.abs(V)>.02]**2).mean()),np.sqrt((B**2).mean()),np.sqrt((E**2).mean())); print('voce %.3f musica %.3f effetti %.3f'%k); tm=np.arange(len(B))/SR; bg=1-.72*np.clip((tm-g0+.1)/.15,0,1)*np.clip((2.9-tm)/.5,0,1); B=(B.T*bg).T; x=V/k[0]*.17+B/k[1]*.05*10**(-9*d/20)+E*10**(-10*d/20)*.6+M*10**(-4*d/20)*.8; x=np.tanh(x*1.2)/1.2; a=int(.6*SR); x[-a:]*=np.linspace(1,0,a)
o=wave.open('col.wav','wb'); o.setnchannels(1); o.setsampwidth(2); o.setframerate(SR); o.writeframes((np.clip(x*.5,-1,1)*32767).astype(np.int16).tobytes()); o.close(); print('suono',round(F,1),'click/min prima e dopo:',[round(60/np.median(np.diff([c for c in colpi if (c<kb)==p]))) for p in (True,False)])
