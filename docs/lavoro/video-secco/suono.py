# voce provvisoria + effetti (la nostra raccolta e qualcuno fatto qui) + musica -> colonna.wav
import json,wave,subprocess,os,sys,numpy as np
from musica import filtra,SR,hz,rg
import scipy.signal as sg
J=json.load(open('web/dati/tempi.json')); T,W,FN=J['T'],J['W'],J['FINE']; N=int((FN+.2)*SR); w=lambda k,i:W[k][i]; g=lambda k:T[k][0]
Z=['effetti/']; E=np.zeros((N,2)); V=np.zeros((N,2)); REG=[]
def camp(n,da=0,a=9,pitch=1.0):
    p=next(z+n+'.mp3' for z in Z if os.path.exists(z+n+'.mp3')); f=(f'rubberband=pitch={pitch}:pitchq=quality,' if abs(pitch-1)>.004 else '')+'aresample=48000'
    return np.frombuffer(subprocess.run(['ffmpeg','-v','error','-ss',str(da),'-to',str(a),'-i',p,'-af',f,'-ac','2','-f','f32le','-'],capture_output=True).stdout,np.float32).reshape(-1,2).astype(float)
def metti(n,x,t,liv,fi=.002,fo=.04,dura=None,pan=0):
    x=np.stack([x,x],1) if x.ndim==1 else x.copy(); x=x[:int(dura*SR)] if dura else x; r=np.arange(len(x))/SR; x=x*(np.minimum(1,r/fi)*np.minimum(1,(len(x)/SR-r)/fo))[:,None]; m=x.mean(1); e=np.sqrt(np.convolve(m**2,np.ones(1200)/1200,'same')).max(); x=x*10**(liv/20)/max(e,1e-6); x=x*np.array([min(1,1-pan),min(1,1+pan)]); i=int(t*SR); a=max(0,-i); i=max(0,i); k=min(len(x)-a,N-i)
    if k>0: E[i:i+k]+=x[a:a+k]; REG.append((round(t,2),n))
ts=lambda d:np.arange(int(d*SR))/SR
def ferro(f=420,d=.55,secco=1): t=ts(d); x=sum(a*np.sin(2*np.pi*f*r*t+r)*np.exp(-t*k*secco) for r,a,k in ((1,1,9),(2.32,.7,12),(3.9,.5,17),(5.41,.36,24),(7.9,.22,34))); return x*np.minimum(1,t/.0008)+filtra(rg.normal(0,1,len(t)),200,2600)*np.exp(-t*95)*1.3
def tonfo(): t=ts(.25); return np.sin(2*np.pi*np.cumsum(70+60*np.exp(-t*50))/SR)*np.exp(-t*18)+filtra(rg.normal(0,1,len(t)),120,900)*np.exp(-t*60)*.9
def legno(f=900): t=ts(.10); return (np.sin(2*np.pi*f*t)*np.exp(-t*55)+.6*np.sin(2*np.pi*f*2.71*t)*np.exp(-t*90))*np.minimum(1,t/.0006)+filtra(rg.normal(0,1,len(t)),1500,6000)*np.exp(-t*220)*.35
def tic(f=2600): t=ts(.03); return np.sin(2*np.pi*f*t)*np.exp(-t*190)
def elastico(d,f0=140,f1=520): t=ts(d); u=t/d; f=f0*(f1/f0)**(u**1.3)*(1+.018*np.sin(2*np.pi*11*t)); x=2*((np.cumsum(f)/SR)%1)-1; return filtra(x,160,2200)*(.35+.65*u)*(.7+.3*np.sin(2*np.pi*23*t))
def cip(f=3600): t=ts(.11); u=t/.11; return np.sin(2*np.pi*np.cumsum(f*(1+.35*np.sin(u*np.pi)))/SR)*np.sin(np.pi*u)**.7
def ali(): t=ts(.55); return filtra(rg.normal(0,1,len(t)),300,2600)*(.5+.5*np.sin(2*np.pi*19*t))**2*np.sin(np.pi*t/.55)
def sfrec(d=.30,a=300,b=3000): t=ts(d); return filtra(rg.normal(0,1,len(t)),a,b)*np.sin(np.pi*t/d)**2
def no(): t=ts(.42); x=sum(np.sign(np.sin(2*np.pi*f*t)) for f in (131,139)); return filtra(x,90,1500)*np.where((t<.16)|(t>.22),1,0)*np.minimum(1,(.42-t)/.02)
# 1 il gancio
metti('sale',sfrec(.34),.02,-19); metti('ossa',camp('scrocchio-1'),.30,-13); a=g('01b'); metti('dalle gambe in su',sfrec(1.0,200,2400),a+.05,-21); metti('ossa',camp('scricchiolio-1',.05,.6),a+.25,-23); m=w('01b',3); metti('IMPATTO',camp('impatto-2'),m-.02,-12,fo=.5,dura=.9); metti('botto',camp('mazza-1'),m-.02,-14); metti('mandibola',camp('scricchiolio-1',.05,.5),T['01b'][1]-.03,-21)
# 2
e3,en=w('02',2),w('02',9); [metti('errore %d'%(i+1),camp('plop-1',0,.3,(1,1.14,1.30)[i]),e3+i*.13,-14.5) for i in range(3)]; metti('carica',camp('carica-1'),en-.10,-16,dura=.9,fo=.3); metti('si gonfia',elastico(.32,110,420),en-.04,-17,fo=.06); metti('ENORME',camp('impatto-1'),en+.04,-11,fo=.4,dura=.9); metti('muscoli',camp('aura-1',0,1.0),en,-21,fo=.4)
# 3
s=w('03',5)+.26; metti('stacco',sfrec(.22,400,3200),g('03')-.24,-19); metti('dito',sfrec(.20,500,3500),s-.20,-29); metti('CLIC',camp('interruttore-2'),s-.01,-20); metti('ding',camp('ding-1'),s+.03,-26,dura=.9,fo=.4); metti('coriandoli',camp('coriandoli-1'),s+.10,-32,dura=.9,fo=.3); o=w('03',9)-.05
for k in range(7): metti('ragnatela',tic(1300+k*210),o+.02+k*.055,-23,pan=.5*(-1)**k)
metti('ragno',elastico(.6,900,420),o+.10,-30,fi=.03,fo=.1); metti('grillo',camp('grillo-1'),o+.45,-23,dura=.9,fo=.2)
# 4 lo squat
a=g('04')-.16; metti('stacco',sfrec(.30,200,2400),a-.12,-19); mz,sc,al2=g('05'),w('06',5),w('06',10); k=0
while True:
    t=a-.25+(np.pi+2*np.pi*k)/7.4; k+=1
    if t>mz-.05: break
    if t>a: metti('ferro',ferro(620,.30),t,-22); metti('sotto',tonfo(),t,-19)
metti('gluteo',camp('luccichio-1'),mz+.05,-24,dura=.8,fo=.3); metti('etichetta',camp('plop-1',0,.3,1.3),mz+.22,-20); metti('angolo',tic(1900),mz+.10,-22); al=w('05',7); metti('giu',elastico(.42,130,480),al-.15,-20,fi=.04,fo=.05); metti('ALLUNGATO',tonfo(),al+.28,-12); metti('ding',camp('ding-1',pitch=1.12),al+.30,-18,dura=.7,fo=.3); metti('risale',sfrec(.6,200,1600),g('06'),-25); metti('SCENDE',elastico(al2+.05-sc,130,480),sc-.10,-20,fi=.05,fo=.05)
for k in range(8): metti('gradi',tic(1700+k*150),sc+(al2-sc)*(k+1)/8.5,-26)
metti('IN FONDO',tonfo(),al2,-12); metti('ferro',ferro(560,.45),al2,-20); st=g('07')-.10; metti('grafico',sfrec(.3),st-.05,-21); cre,q=w('07',9),w('07',10); metti('barra 1',elastico(.6,160,230),cre-.25,-28,fo=.1); metti('barra 2',elastico(.8,180,640),cre+.02,-24,fo=.1); metti('x3',camp('mazza-1'),q-.05,-13); metti('ding',camp('ding-1'),q-.02,-17,dura=.8,fo=.4)
# 5 petto, schiena, braccia
for k,(t,pi_) in enumerate(((w('08',3),1),(w('08',4)-.05,1.12),(w('08',6)-.12,1.26))): metti('stacco',sfrec(.2,400,3000),t-.10,-20); metti('muscolo',camp('impatto-1',pitch=pi_),t,-14.5,dura=.6,fo=.25)
metti('movimento completo',camp('plop-1',0,.3,1.2),w('08',3)-.08,-20)
# 6 i dischi e il bidone
a=g('09')-.312
for i in range(20): metti('disco',ferro(300+i*17,.40),a+.10+i*.085+.21,-24+i*.12,pan=.25*(-1)**i)
me=w('09',7); metti('si allarga',sfrec(.6,150,1500),me-.55,-22)
for k in range(10): metti('vola',sfrec(.22,300,2200),me+k*.075,-26); metti('NEL BIDONE',ferro(150+18*(k%4),.35,1.5),me+k*.075+.60,-16.5,pan=.3); metti('tonfo',tonfo(),me+k*.075+.60,-18,pan=.3)
sp=w('10',3); metti('TIMBRO',camp('slam-3'),sp-.02,-9.5,dura=.8,fo=.3); metti('timbro',camp('mazza-1'),sp-.02,-13)
# 8 le serie
a=g('11')-.14
for i in range(20): metti('disco',ferro(300+i*17,.42),a+.05+i*.095+.19,-20,pan=.25*(-1)**i)
dc=w('11',11)-.05; metti('diventano grigi',camp('spegni-1'),dc,-15,dura=.9,fo=.3); [metti('grigio',tic(900-k*50),dc+k*.05,-23) for k in range(10)]
stz=w('11',17); metti('FATICA',camp('affanno-1',0,1.2),stz-.05,-17,fi=.05,fo=.3); metti('fatica',tonfo(),stz-.03,-13); mm=g('13a'); metti('si allarga',sfrec(.7,150,1500),mm,-21); mu=w('13a',3); metti('settimana',camp('luccichio-1'),mu-.05,-23,dura=.7,fo=.3); dv,con=w('13b',2),w('13b',8)
for k in range(10): metti('vola',sfrec(.22,400,2600),dv-.05+k*.05+.05,-27); metti('conta',ferro(390*2**([0,2,4,7,9,12,14,16,19,21][k]/12),.6),dv-.05+k*.05+.42,-22.5,pan=.3)
metti('CONTANO TUTTE',camp('luccichio-2'),con,-18,dura=1.0,fo=.5); metti('ding',camp('ding-1',pitch=1.19),con,-19,dura=.9,fo=.5)
# 9 non in palestra: a tavola
a=g('14')-.16; metti('stacco',sfrec(.3),a-.12,-20); metti('ferro',ferro(560,.4),a+.10,-20); metti('SBAGLIATO',no(),w('14',4)-.05,-15.5); tv=w('14',9)-.06; metti('stacco',sfrec(.22,400,3200),tv-.12,-17); metti('posate',camp('forchetta-1'),tv+.05,-17,dura=.9,fo=.3); [metti('pisello',camp('plop-1',0,.25,1.4+.2*k),tv+.45+k*.12,-17) for k in range(3)]
# 10 la crescita
a=g('15a')-.16; metti('dentro la fibra',sfrec(.6,120,1600),a-.25,-17); mat,n0,c=w('15b',3),w('16a',0),w('16b',3); metti('mattoni',camp('luccichio-1'),mat,-22,dura=1.0,fo=.4)
for k in range(46): t=mat+.1+k*(g('17a')-.4-mat)/46; metti('mattone',tic(1500+(k*37%9)*140),t,-31+2*np.sin(k),pan=.5*np.sin(k*2.1))
metti('1,6',camp('plop-1',0,.3,.9),n0,-15); metti('1,6',tonfo(),n0,-15); [metti('conto',tic(1800+k*70),c+k*.036,-22) for k in range(14)]; metti('112',camp('ding-2'),c+.48,-15.5,dura=1.1,fo=.5); metti('112',camp('impatto-1'),c+.46,-16,dura=.7,fo=.3)
# 11 il passerotto
be,pa,re=w('17a',4),w('17a',7),g('17b')-.02; metti('ali',ali(),be+.05,-20); [metti('cip',cip(3500+k*260),be+.62+k*.13,-22) for k in range(2)]; k=0
while pa-.15+(np.pi/2+2*np.pi*k)/21<re-.05: metti('TOC',legno(760),pa-.15+(np.pi/2+2*np.pi*k)/21,-12.5); k+=1
metti('RESTI COSI',camp('impatto-2'),re,-8.5,fo=.5,dura=1.2); metti('botto',camp('mazza-1'),re,-12); metti('mandibola',camp('scricchiolio-1',.05,.5),re+.08,-19); [metti('cip',cip(3300+k_*300),re+.62+k_*.12,-23) for k_ in range(3)]; pt=w('18',6); metti('petto',elastico(.28,120,400),pt-.05,-24,fo=.05); metti('petto',camp('impatto-1'),pt+.10,-18,dura=.8,fo=.3); metti('petto',camp('aura-1',0,1.0),T['18'][1]-.02,-24,fi=.06,fo=.4); en_=T['18'][1]-.37; metti('segui',camp('plop-1',0,.3,1.1),en_,-22); metti('ding',camp('ding-1'),en_+.40,-19,dura=.9,fo=.4)
# la voce
for k in T:
    f=wave.open(f'voci/{k}.wav'); x=np.frombuffer(f.readframes(f.getnframes()),np.int16)/32768; x=sg.resample_poly(x,2,1) if f.getframerate()==24000 else x; x=filtra(x,52); x=x+.24*filtra(x,2200,7000)+.10*np.tanh(filtra(x,60,220)*6)/6; e=np.sqrt(sg.lfilter([.0012],[1,-.9988],x**2)+1e-9); x=x*np.minimum(1,(.10/np.maximum(e,.02))**.45); r=np.sqrt(np.mean(x[np.abs(x)>.02]**2)); x=x*.150*{'03':1.34,'09':1.08,'13b':1.10,'16b':1.10,'17b':1.12}.get(k,1)/r; x=x+(.22*filtra(x,1500,6000) if k=='03' else 0); i=int(T[k][0]*SR); n=min(len(x),N-i); V[i:i+n]+=x[:n,None]
h=int(.35*SR); ir=filtra(rg.normal(0,1,h)*np.exp(-np.arange(h)/SR/.07),300,5000); ir/=np.sqrt((ir**2).sum()); wave_=wave.open('voce-sola.wav','wb'); wave_.setnchannels(1); wave_.setsampwidth(2); wave_.setframerate(SR); wave_.writeframes((np.clip(V.mean(1),-1,1)*32767).astype(np.int16).tobytes()); wave_.close(); V=V+.055*np.stack([sg.fftconvolve(V[:,0],np.roll(ir,q*31))[:N] for q in (0,1)],1)
f=wave.open('musica.wav'); M=np.frombuffer(f.readframes(f.getnframes()),np.int16).reshape(-1,2)/32768; M=np.pad(M,((0,max(0,N-len(M))),(0,0)))[:N]
v=np.sqrt(sg.fftconvolve(V.mean(1)**2,np.ones(2400)/2400,'same').clip(0)); d=np.clip(v/.05,0,1); d=np.maximum.accumulate(d[::-1].reshape(-1)[::-1]*0+d) if False else sg.fftconvolve(np.maximum(d,np.roll(d,-3600)),np.hanning(9600)/np.hanning(9600).sum(),'same').clip(0,1)
LM=float(os.environ.get('LM','.25')); M=M*LM; Mb=filtra(M,None,190); M=(M-Mb)*(10**(-6.0*d/20))[:,None]+Mb*(10**(-10.5*d/20))[:,None]; E*=(10**(-2.2*d/20))[:,None]; x=V+E*.92+M; x=x-filtra(x,None,30); pk=np.abs(x).max(); x=np.where(np.abs(x)>.6,np.sign(x)*(.6+.32*np.tanh((np.abs(x)-.6)/.32)),x)
f=wave.open('colonna.wav','wb'); f.setnchannels(2); f.setsampwidth(2); f.setframerate(SR); f.writeframes((x*32767).astype(np.int16).tobytes()); f.close()
q=lambda y:10*np.log10(np.mean(filtra(y.mean(1),350,7000)[v>.03]**2)+1e-12); print(len(REG),'effetti, picco %.2f'%pk,'| sul parlato, come sente un telefono: voce %.1f  musica %.1f  effetti %.1f dB'%(q(V),q(M),q(E)))
