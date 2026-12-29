import json,wave,numpy as np,scipy.signal as sg
SR=48000; rd=lambda p:(lambda f:np.frombuffer(f.readframes(f.getnframes()),np.int16).reshape(-1,f.getnchannels()).astype(float)/32768)(wave.open(p)); X=rd('src.wav'); P=json.load(open('punti.json')); BT=60/138; H3,L1,R0,R1=P['H3'],P['L1'],P['R0'],P['R1']; W=json.load(open('voci/parole.json')); TZ=L1+W['l1'][1]; rg=np.random.default_rng(5); s=lambda t:int(round(t*SR))
m=X[s(5.60):s(5.93)].mean(1); rm=np.sqrt((m**2).mean()); f,Pw=sg.welch(m,SR,nperseg=8192); lo=(f>35)&(f<130); fb=f[lo][Pw[lo].argmax()]; print('musica originale rms %.3f, basso %.0f Hz'%(rm,fb))
ts=lambda d:np.arange(int(d*SR))/SR; bp=lambda x,a,b:sg.sosfilt(sg.butter(2,[a,b],'band',fs=SR,output='sos'),x); lp=lambda x,b:sg.sosfilt(sg.butter(2,b,'low',fs=SR,output='sos'),x)
a0=3.70; N=s(R1+.04)-s(a0); B=np.zeros(N); E=np.zeros(N); V=np.zeros(N)
def met(Z,x,t,db):
    i=s(t)-s(a0); x=x[max(0,-i):]; i=max(0,i); n=min(len(x),N-i)
    if n>0: Z[i:i+n]+=x[:n]/np.abs(x).max()*10**(db/20)
sub=lambda f0,f1,d:(lambda t:np.sin(2*np.pi*np.cumsum(f0+(f1-f0)*(t/d)**.5)/SR)*np.exp(-t*4.5)*np.minimum(1,t/.004))(ts(d))
for k in range(int(a0/BT),int(R1/BT)+1):
    t=k*BT; met(B,sub(135,46,.28),t,0); u=ts(BT*.92); met(B,lp(sg.sawtooth(2*np.pi*fb*u)+.6*sg.square(2*np.pi*fb*2*u),420)*np.exp(-u*3)*np.minimum(1,u/.008),t,-6)
    met(B,bp(rg.normal(0,1,s(.05)),6000,13000)*np.exp(-ts(.05)*90),t+BT/2,-15)
    if k%2: met(B,bp(rg.normal(0,1,s(.14)),1100,6000)*np.exp(-ts(.14)*32),t,-9)
B*=rm*1.05/np.sqrt((B**2).mean()); B[(np.arange(N)>s(TZ-.38)-s(a0))&(np.arange(N)<s(TZ)-s(a0))]*=.12
sof=lambda d,a,b:bp(rg.normal(0,1,s(d)),a,b)*np.sin(np.pi*ts(d)/d)**2; ris=lambda d:bp(rg.normal(0,1,s(d)),300,4200)*(ts(d)/d)**2.2
met(E,sof(.3,350,3200),3.60,-17); met(E,ris(.32),3.88,-18); met(E,ris(.36),TZ-.36,-17); met(E,sub(110,36,.9),TZ,-7); met(E,bp(rg.normal(0,1,s(.5)),120,3500)*np.exp(-ts(.5)*11),TZ,-12); met(E,sof(.3,350,3200),R1-.10,-19)
for k,t in (('h3',H3),('l1',L1)): v=rd(f'voci/{k}.wav'); v=v[:,0]; v=sg.resample_poly(v,48000//wave.open(f'voci/{k}.wav').getframerate(),1) if wave.open(f'voci/{k}.wav').getframerate()!=48000 else v; vo=X[s(1.7):s(3.1)].mean(1); V0=np.percentile(np.abs(vo),97); v=v*V0*.92/np.percentile(np.abs(v),97); i=s(t)-s(a0); V[i:i+len(v)]+=v[:N-i]
d=np.clip(np.sqrt(sg.fftconvolve(V**2,np.ones(2400)/2400,'same').clip(0))/.06,0,1); d=sg.fftconvolve(d,np.hanning(9600)/np.hanning(9600).sum(),'same').clip(0,1); M=np.tanh((V+E*.8+B*10**(-5*d/20))*1.02)[:,None].repeat(2,1)
def cuci(A,Y,c): n=s(c); r=np.linspace(0,1,n)[:,None]; return np.vstack([A[:-n],A[-n:]*np.sqrt(1-r)+Y[:n]*np.sqrt(r),Y[n:]])
Y=cuci(X[:s(a0+.04)],M,.04); Y=cuci(Y,X[s(R0):s(26.50+.015)],.04); Y=cuci(Y,X[s(26.50+4*BT-.015):],.03); print('durata',round(len(Y)/SR,3),'era',round(len(X)/SR,3))
o=wave.open('col.wav','wb'); o.setnchannels(2); o.setsampwidth(2); o.setframerate(SR); o.writeframes((np.clip(Y,-1,1)*32767).astype(np.int16).tobytes()); o.close()
