# musica del reel Hyrox: 126 battiti, asciutta; un tonfo morbido quando la palla tocca il muro
import json,wave,numpy as np,scipy.signal as sg
J=json.load(open('hyrox/tempi_r.json')); T,W=J['T'],J['W']; C=json.load(open('hyrox/colpi_r.json')); SR=48000; N=int(J['FINE']*SR); rg=np.random.default_rng(3); B,E,V=[np.zeros(N) for _ in range(3)]; ts=lambda d:np.arange(int(d*SR))/SR
fl=lambda x,a,b:sg.sosfilt(sg.butter(2,[a,b],'band',fs=SR,output='sos'),x); lp=lambda x,b:sg.sosfilt(sg.butter(2,b,'low',fs=SR,output='sos'),x)
def met(Z,x,t,db):
    i=max(0,int(t*SR)); n=min(len(x),N-i)
    if n>0: Z[i:i+n]+=x[:n]/max(1e-6,np.abs(x).max())*10**(db/20)
sub=lambda a,b,d:(lambda t:np.sin(2*np.pi*np.cumsum(a+(b-a)*(t/d)**.5)/SR)*np.exp(-t*4.5)*np.minimum(1,t/.004))(ts(d)); sof=lambda d,a,b:fl(rg.normal(0,1,int(d*SR)),a,b)*np.sin(np.pi*ts(d)/d)**2
P=60/126; giri=((73.4,(293.7,349.2,440)),(58.3,(233.1,293.7,349.2)),(87.3,(261.6,349.2,440)),(65.4,(261.6,329.6,392)))
for n in range(int(J['FINE']/P)+1):
    t=n*P; f0,ch=giri[(n//8)%4]; met(B,sub(122,46,.26),t,-13)
    if n%2: met(B,fl(rg.normal(0,1,int(.1*SR)),1400,6000)*np.exp(-ts(.1)*40),t,-24)
    for h in (.5,): met(B,fl(rg.normal(0,1,int(.03*SR)),6500,12000)*np.exp(-ts(.03)*160),t+h*P,-30)
    for h in (.5,.75): u=ts(P*.3); met(B,lp(sg.sawtooth(2*np.pi*f0*u),620)*np.exp(-u*7)*np.minimum(1,u/.005),t+h*P,-19)
    z=ts(.3); met(B,lp(sg.square(2*np.pi*ch[(n*2)%3]*z,.3),2200)*np.exp(-z*11)*np.minimum(1,z/.004),t+P*.5,-28)
    if n%8==0: d=8*P+.4; u=ts(d); met(B,lp(sum(sg.sawtooth(2*np.pi*f*u*(1+k)) for f in ch for k in (-.003,.003)),650)*np.minimum(1,u/.4)*np.minimum(1,(d-u)/.4),t,-25)
for c in C['colpi']: met(E,sub(150,55,.3),c,-9); met(E,lp(fl(rg.normal(0,1,int(.08*SR)),200,1800),1500)*np.exp(-ts(.08)*60),c,-17)
for c in C['tagli']: met(E,sof(.5,300,4500),c-.08,-18)
for k in T: f=wave.open(f'hyrox/voci_r/{k}.wav'); v=np.frombuffer(f.readframes(f.getnframes()),np.int16)/32768; i=int(T[k][0]*SR); m=min(len(v),N-i); V[i:i+m]+=v[:m]
d=np.clip(np.sqrt(sg.fftconvolve(V**2,np.ones(2400)/2400,'same').clip(0))/.05,0,1); d=sg.fftconvolve(d,np.hanning(9600)/np.hanning(9600).sum(),'same').clip(0,1); r=lambda x:np.sqrt((x**2).mean()); k=np.sqrt((V[np.abs(V)>.02]**2).mean())
x=V/k*.17+B/r(B)*.055*10**(-8*d/20)+E*10**(-8*d/20)*.6; x=np.tanh(x*1.2)/1.2; a=int(.35*SR); x[-a:]*=np.linspace(1,0,a); o=wave.open('hyrox/col_r.wav','wb'); o.setnchannels(1); o.setsampwidth(2); o.setframerate(SR); o.writeframes((np.clip(x*.5,-1,1)*32767).astype(np.int16).tobytes()); o.close()
