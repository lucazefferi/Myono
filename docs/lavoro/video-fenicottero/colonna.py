# Fenicottero, colonna sonora rifatta da capo: musica sintetizzata dalla nostra partitura, effetti, voce. Nessun pezzo di musica preso dal video
import json,os,subprocess,numpy as np,scipy.signal as sg,soundfile as sf
from piano7 import *
from piano10 import E as EV,N as NT,D
json.dump(dict(T={},W={},FINE=FINE),open('/tmp/tempi-vuoto.json','w')); src=open('../tre/musica.py').read().split("g=lambda k:T[k][0]; X=")[0].replace('web/dati/tempi.json','/tmp/tempi-vuoto.json'); BT_=BT; ns={}; exec(src,ns); pieno,filtra,rg,SR,N,B,TAMB=[ns[k] for k in ('pieno','filtra','rg','SR','N','B','TAMB')]
s=lambda t:int(round(t*SR)); ts=lambda d:np.arange(int(d*SR))/SR; X=sf.read('src.wav',always_2d=True)[0]; GU=.5*10**(7.5/20)   # quanto il video finito e' piu' forte del mix di partenza
# --- voce: le frasi buone del doppiaggio originale (isolate) e quelle ridoppiate. Fuori dalle frasi e' muta davvero
vo=sg.resample_poly(sf.read('sep/s0.wav',always_2d=True)[0].mean(1),160,147)/GU; V=np.zeros(N); PAR=[]
def frase(x,a,b,t,pre=.05,post=.10,g=1.):
    y=x[max(0,s(a-pre)):s(b+post)].copy()*g; i=s(min(pre,a)*.8); j=s(post*.9); y[:i]*=np.sin(np.linspace(0,np.pi/2,i))**2; y[-j:]*=np.cos(np.linspace(0,np.pi/2,j))**2; k=s(t)-s(min(pre,a)); V[k:k+len(y)]+=y; PAR.append((t,t+b-a))
for a,b in ((6.08,7.42),(7.70,9.36),(9.68,14.94),(15.22,18.30),(18.50,19.34),(19.60,21.20),(28.32,30.0),(30.28,32.56),(32.74,35.52),(35.90,39.06),(39.32,41.16),(41.42,42.12)): 
    # le pause aggiunte cadono fra una frase e l'altra: si controlla che nessuna frase le attraversi
    t=NT(a); assert abs(NT(b)-t-(b-a))<.02,(a,b,NT(a),NT(b)); frase(vo,a,b,t)
VR=np.percentile(np.abs(vo[s(1.7):s(3.1)]),97)
for f,a,b,t in (('h3-48.wav',.09,3.64,H3+.09),('l1-48.wav',2.40,4.44,L1+.04),('p34-48.wav',.17,3.98,P3+.17),('p34-48.wav',4.36,7.0,P4+4.36)):
    x=sf.read(f)[0]; y=x[s(a):s(b)]; frase(x,a,b,t,pre=.03,g=VR*.96/np.percentile(np.abs(y),97))
# --- musica: una traccia sola, sempre sulla stessa griglia di battiti da quando cade (3,39) alla fine
q=lambda x:3.39+round((x-3.39)/BT_)*BT_; TZ=L1+.26; ap=NT(41.355); fv=NT(41.0)
for a,b,g,c in ((3.39,q(TZ-.40),1.0,True),(q(TZ),q(EV['q1']),.95,True),(q(EV['q1']),q(EV['nu']),.80,False),(q(EV['nu']),q(NT(17.895)),1.0,True),(q(NT(17.895)),q(TN),.80,False),(q(TN),q(FB),.98,True),(q(FB),q(D(46.0)),.82,False),(q(D(46.0)),q(fv),.98,True),(q(ap),FINE+.1,1.0,True)): pieno(a,b,g,camp=c,bpm=138); print('musica %.2f-%.2f'%(a,b),'con melodia' if c else '')
M=B+TAMB*.92; M=np.tanh(M*.75)/.75; M/=np.abs(M).max()/.8
# --- effetti
E=np.zeros((N,2)); MEM={}
def camp(n,da=0,a=9,p=1.):
    k=(n,da,a,p)
    if k not in MEM: MEM[k]=np.frombuffer(subprocess.run(['ffmpeg','-v','error','-ss',str(da),'-to',str(a),'-i','../tre/effetti/'+n+'.mp3','-af',(f'rubberband=pitch={p},' if p!=1 else '')+'aresample=48000','-ac','2','-f','f32le','-'],capture_output=True).stdout,np.float32).reshape(-1,2).astype(float); assert len(MEM[k]),n
    return MEM[k]
def eff(x,t,liv,dura=None,fo=.06,pan=0):
    x=np.stack([x,x],1) if x.ndim==1 else x.copy(); x=x[:int(dura*SR)] if dura else x; r=np.arange(len(x))/SR; x=x*np.minimum(1,(len(x)/SR-r)/fo)[:,None]; m=x.mean(1); e=np.sqrt(np.convolve(m**2,np.ones(1200)/1200,'same')).max(); x=x*10**(liv/20)/max(e,1e-6)*np.array([min(1,1-pan),min(1,1+pan)]); i=max(0,s(t)); n=min(len(x),N-i); E[i:i+n]+=x[:n]
sub=lambda f0,f1,d:(lambda t:np.sin(2*np.pi*np.cumsum(f0+(f1-f0)*(t/d)**.5)/SR)*np.exp(-t*4.2)*np.minimum(1,t/.004))(ts(d)); sale=lambda d:filtra(rg.normal(0,1,int(d*SR)),300,4200)*(ts(d)/d)**2.2; sof=lambda d=.26,a=350,b=3200:filtra(rg.normal(0,1,int(d*SR)),a,b)*np.sin(np.pi*ts(d)/d)**2; tic=lambda f:np.sin(2*np.pi*f*ts(.03))*np.exp(-ts(.03)*190)
ferro=lambda f=420,d=.55:(lambda t:sum(a*np.sin(2*np.pi*f*r*t+r)*np.exp(-t*k) for r,a,k in ((1,1,9),(2.32,.7,12),(3.9,.5,17),(5.41,.36,24)))*np.minimum(1,t/.0008)+filtra(rg.normal(0,1,len(t)),200,2600)*np.exp(-t*95)*1.3)(ts(d)); clic=lambda:np.sin(2*np.pi*1900*ts(.05))*np.exp(-ts(.05)*110)+filtra(rg.normal(0,1,int(.05*SR)),2000,8000)*np.exp(-ts(.05)*260); luce=lambda d=1.2:sum(np.sin(2*np.pi*f*ts(d))*np.exp(-ts(d)*4)*a for f,a in ((660,.5),(990,.35),(1320,.2)))*np.minimum(1,ts(d)/.05); passo=lambda:filtra(rg.normal(0,1,int(.13*SR)),160,1500)*np.exp(-ts(.13)*46)+np.sin(2*np.pi*np.cumsum(58+70*np.exp(-ts(.13)*60))/SR)*np.exp(-ts(.13)*30)*.8
ding=lambda t,p=1.,l=-18:eff(camp('ding-1',0,9,p),t,l,.8,.4); plop=lambda t,p=1.,l=-16:eff(camp('plop-1',0,.35,p),t,l,.3); passa=lambda t:(eff(sof(.30),t-.15,-17),eff(sub(80,46,.25),t,-19)); giro=lambda t,d,l=-21:eff(sof(d,300,2600),t,l); croce=lambda t:(eff(camp('slam-3'),t,-11,.6,.3),eff(sub(95,42,.35),t,-13)); botto=lambda t,g=0:(eff(sale(.40),t-.42,-19+g),eff(camp('impatto-2'),t,-10+g,.9,.4),eff(sub(110,38,.7),t,-10+g/2),ding(t+.03,1.1,-19)); cresce=lambda t:(eff(sale(.20),t-.20,-18),eff(camp('impatto-1'),t,-11,.7,.4),eff(sub(70,120,.35),t,-12),ding(t+.10,1.25,-17))
passa(3.735); eff(sale(.30),4.13,-18); ding(4.43,1.1,-22); giro(H3+2.30,.8,-18); eff(luce(),H3+3.05,-16); eff(sub(70,120,.5),H3+3.05,-14)
passa(FA); eff(sale(.40),TZ-.42,-17); eff(camp('impatto-2'),TZ,-9,1.0,.4); eff(sub(110,36,.9),TZ,-9)
passa(EV['fem']); giro(EV['q1'],.8); passa(EV['squat']); eff(ferro(),EV['squat']+.12,-20); eff(sub(90,36,.6),EV['no'],-12)
passa(EV['curl']); giro(EV['curl']+.14,.8,-20); eff(ferro(460),EV['curl']+.95,-21); giro(EV['al'],.6); botto(EV['nu'],-7)
s1=NT(15.375); passa(EV['seg']); cresce(s1+.06); eff(clic(),NT(16.04)+.02,-14); ding(NT(16.04)+.06,1.15,-20); plop(NT(16.42),1.,-19)
passa(EV['polp']); eff(ferro(),EV['cu']+.05,-21); passa(EV['nosed']); croce(EV['no2']+.10)
passa(EV['gem']); giro(P3+.16,1.0); eff(sub(80,38,.5),P3+3.24,-14); passa(EV['calf']); botto(TN,-3)
passa(FB); passa(EV['ext']); croce(EV['leg']); giro(EV['sc'],.95); eff(camp('impatto-1'),EV['sc']+.92,-13,.7,.4); eff(sub(100,40,.5),EV['sc']+.92,-13); giro(EV['eal']-.05,.5); eff(ferro(440),EV['cr']+.9,-21)
passa(EV['trucco']); eff(sale(.5),EV['colpo']-.52,-20); eff(camp('impatto-1'),EV['colpo'],-12,.8,.4); eff(sub(100,38,.7),EV['colpo'],-12)
fe=EV['fine']; passa(fe); cresce(fe+.18); [eff(passo(),fe+.62+.17*j,-18-j,pan=.35-.08*j) for j in range(4)]; plop(ap+.12,.9,-17); ding(NT(42.2),1.,-15)
# --- insieme: la musica si abbassa sotto la voce e torna su nelle pause
d=np.clip(np.sqrt(sg.fftconvolve(V**2,np.ones(2400)/2400,'same').clip(0))/.05,0,1); d=sg.fftconvolve(d,np.hanning(9600)/np.hanning(9600).sum(),'same').clip(0,1)
x=(V[:,None]+E*(10**(-2.5*d/20))[:,None]*.9+M*.48*(10**(-7*d/20))[:,None])*GU
a=s(.45); z=s(FINE); x[z-a:z]*=np.linspace(1,0,a)[:,None]; x=x[:z]
# il gancio (0-3,5 s) e' quello originale, mai tagliato: si passa al nuovo prima del fruscio, sulla stessa musica
c=s(3.50); n=s(.05); r=np.linspace(0,np.pi/2,n)[:,None]; Y=np.vstack([X[:c],X[c:c+n]*np.cos(r)+x[c:c+n]*np.sin(r),x[c+n:]]); sf.write('mix.wav',Y,SR,subtype='FLOAT'); sf.write('voce.wav',V*GU,SR,subtype='FLOAT'); json.dump(sorted(PAR),open('parla.json','w'))
