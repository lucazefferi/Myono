# musica nuova per «164 o 180?»: la batte il passo, quindi accelera con la cadenza
import sys,wave,numpy as np,scipy.signal as sg; sys.path.insert(0,'cad')
from passi import *
SR=48000; N=int(F*SR); rg=np.random.default_rng(7); B,E,Mt,V=[np.zeros(N) for _ in range(4)]; ts=lambda d:np.arange(int(d*SR))/SR
fl=lambda x,a,b:sg.sosfilt(sg.butter(2,[a,b],'band',fs=SR,output='sos'),x); lp=lambda x,b:sg.sosfilt(sg.butter(2,b,'low',fs=SR,output='sos'),x)
def met(Z,x,t,db):
    i=max(0,int(t*SR)); n=min(len(x),N-i)
    if n>0: Z[i:i+n]+=x[:n]/max(1e-6,np.abs(x).max())*10**(db/20)
sof=lambda d,a,b:fl(rg.normal(0,1,int(d*SR)),a,b)*np.sin(np.pi*ts(d)/d)**2; sub=lambda f0,f1,d:(lambda t:np.sin(2*np.pi*np.cumsum(f0+(f1-f0)*(t/d)**.5)/SR)*np.exp(-t*4.5)*np.minimum(1,t/.004))(ts(d)); nota=lambda f,d=.9:(lambda t:(np.sin(2*np.pi*f*t)+.35*np.sin(4*np.pi*f*t)*np.exp(-t*3))*np.exp(-t*4.5)*np.minimum(1,t/.006))(ts(d))
legno=lambda f:(lambda t:(np.sin(2*np.pi*f*t)+.45*np.sin(2*np.pi*2.71*f*t)*np.exp(-t*90))*np.exp(-t*75)*np.minimum(1,t/.0008)+fl(rg.normal(0,1,len(t)),2000,7000)*np.exp(-t*500)*.35)(ts(.09))
C=colpi(); giri=((73.4,(293.7,349.2,440)),(58.3,(233.1,293.7,349.2)),(87.3,(261.6,349.2,440)),(65.4,(261.6,329.6,392)))   # re minore, si bemolle, fa, do
for n,(t,q) in enumerate(C):
    pas=60/(180 if q else 164); f0,ch=giri[(n//8)%4]; met(Mt,legno(1200 if q else 950),t,-12)
    if n%2==0: met(B,sub(118,46,.26),t,-14)
    else: met(B,fl(rg.normal(0,1,int(.1*SR)),1400,6000)*np.exp(-ts(.1)*40),t,-25)
    u=ts(pas*.92); met(B,lp(sg.sawtooth(2*np.pi*f0*(2 if n%4==3 else 1)*u),380+(500 if q else 0))*np.exp(-u*4)*np.minimum(1,u/.006),t,-19); met(B,fl(rg.normal(0,1,int(.03*SR)),6500,12000)*np.exp(-ts(.03)*160),t+pas/2,-32)
    z=ts(.32); met(B,lp(sg.square(2*np.pi*ch[(n*2)%3]*(2 if q else 1)*z,.3),2200)*np.exp(-z*11)*np.minimum(1,z/.004),t+pas/2,-27 if q else -31)
    if n%8==0: d=8*pas+.4; u=ts(d); met(B,lp(sum(sg.sawtooth(2*np.pi*f*u*(1+k)) for f in ch for k in (-.003,.003)),800 if q else 520)*np.minimum(1,u/.4)*np.minimum(1,(d-u)/.4),t,-25)
met(E,sof(kB-S1[0]+.3,300,5000),S1[0]-.1,-16); met(E,sub(110,36,.9),kB,-8); [met(E,nota(v),kB+.05*i,-20) for i,v in enumerate((587.3,880,1174.7))]
for a in (9,15): met(E,sub(100,44,.4),w('b2',a),-13)
for a in (w('b3',6),w('b3',9),w('b4',0)): met(E,nota(880),a,-22); met(E,nota(1174.7),a+.07,-24)
[met(E,nota(v),w('b4',6)+.06*i,-21) for i,v in enumerate((880,1174.7,1396.9))]
met(E,nota(587.3),w('b5',0),-22); met(E,nota(880),w('b5',3),-21); met(E,sof(.7,300,4500),S2[0]-.05,-15); met(E,sof(.7,700,5500),w('x1',0)+.55,-17); met(E,sof(.7,300,5000),S3[0]-.05,-14); met(E,sub(100,36,.9),S3[1]-.05,-9); met(E,nota(1174.7),S3[1]+.05,-19)
for k in T: f=wave.open(f'cad/voci/{k}.wav'); v=np.frombuffer(f.readframes(f.getnframes()),np.int16)/32768; assert f.getframerate()==SR; i=int((g(k)-.05)*SR); m=min(len(v),N-i); V[i:i+m]+=v[:m]
d=np.clip(np.sqrt(sg.fftconvolve(V**2,np.ones(2400)/2400,'same').clip(0))/.05,0,1); d=sg.fftconvolve(d,np.hanning(9600)/np.hanning(9600).sum(),'same').clip(0,1); r=lambda x:np.sqrt((x**2).mean()); k=np.sqrt((V[np.abs(V)>.02]**2).mean())
x=V/k*.17+B/r(B)*.055*10**(-8*d/20)+E*10**(-10*d/20)*.6+Mt*10**(-5*d/20)*.75; x=np.tanh(x*1.2)/1.2; a=int(.35*SR); x[-a:]*=np.linspace(1,0,a)
o=wave.open('cad/col.wav','wb'); o.setnchannels(1); o.setsampwidth(2); o.setframerate(SR); o.writeframes((np.clip(x*.5,-1,1)*32767).astype(np.int16).tobytes()); o.close()
tt=[t for t,_ in C]; print('FINE',F,'passi/min',[round(60/np.median([b-a for (a,p),(b,s) in zip(C,C[1:]) if p==s==q])) for q in (0,1)],'salti',[(round(a,2),round(b-a,2)) for a,b in zip(tt,tt[1:]) if not .32<b-a<.38])
