# la base: composta qui, nessun campione altrui. Ogni sezione riparte sul suo stacco
import json,wave,numpy as np
SR=48000; J=json.load(open('web/dati/tempi.json')); T=J['T']; W=J['W']; F=J['FINE']; N=int((F+.2)*SR); rg=np.random.default_rng(4); hz=lambda n:440*2**((n-69)/12)
def filtra(x,lo=None,hi=None,k=2):
    X=np.fft.rfft(x,axis=0); f=np.fft.rfftfreq(len(x),1/SR); g=np.ones(len(f))
    if lo: g*=1/np.sqrt(1+(lo/np.maximum(f,1e-3))**(2*k))
    if hi: g*=1/np.sqrt(1+(f/hi)**(2*k))
    return np.fft.irfft(X*(g if x.ndim==1 else g[:,None]),len(x),axis=0)
t_=lambda d:np.arange(int(d*SR))/SR
def cassa(): t=t_(.34); f=46+118*np.exp(-t*34); return np.tanh(np.sin(2*np.pi*np.cumsum(f)/SR)*np.exp(-t*9)*3.2)*.9+filtra(rg.normal(0,1,len(t)),1800,6000)*np.exp(-t*260)*.5
def basso(n,d): t=t_(d); f=hz(n)*(1+.5*np.exp(-t*60)); x=np.sin(2*np.pi*np.cumsum(f)/SR); e=np.minimum(1,t/.004)*np.minimum(1,(d-t)/.03)*np.exp(-t*1.6); return filtra(np.tanh(x*3.4*e),30,1800)*.62
def mani(): t=t_(.22); e=sum(np.where(t>=q,np.exp(-(t-q)*(300 if q<.02 else 26)),0) for q in (0,.009,.018)); return filtra(rg.normal(0,1,len(t)),900,5200)*e*1.3
def piatto(d=.045): t=t_(d*2.4); return filtra(rg.normal(0,1,len(t)),7800,None)*np.exp(-t/d*2.6)*.9
def campana(n,d=.24): t=t_(d); f=hz(n); q=lambda f:np.sign(np.sin(2*np.pi*f*t))*.5+np.sin(2*np.pi*f*t)*.5; x=(q(f)+.8*q(f*1.504))*np.exp(-t*15)*np.minimum(1,t/.001); return np.tanh(filtra(x,420,5200)*1.7)*.62
def pizzica(n,d=.30,br=2600): t=t_(d); f=hz(n); x=sum(((2*((t*f*k_)%1)-1)) for k_ in (1,1.004)); return filtra(x,120,br)*np.exp(-t*11)*np.minimum(1,t/.002)*.42
def corda(n,d=.22): t=t_(d); f=hz(n); return sum(np.sin(2*np.pi*f*k*t)*np.exp(-t*(16+7*k))/k**1.2 for k in range(1,8))*np.minimum(1,t/.0012)*.7
def tappeto(ns,d,br=900): t=t_(d); x=sum(((2*((t*hz(n)*(1+q))%1)-1)) for n in ns for q in (-.004,.0035)); return filtra(x,90,br)*np.minimum(1,t/.35)*np.minimum(1,(d-t)/.25)*.09
B=np.zeros((N,2)); TAMB=np.zeros((N,2))
def metti(x,t,g=1,pan=0,dove=None):
    dove=B if dove is None else dove; i=int(t*SR); 
    if i<0 or i>=N: return
    m=min(len(x),N-i); dove[i:i+m]+=x[:m,None]*g*np.array([np.sqrt(.5-pan/2),np.sqrt(.5+pan/2)])*1.414
RIFF=[[(0,77),(3,77),(6,80),(8,77),(10,84),(12,82),(14,80)],[(0,77),(3,77),(6,80),(8,75),(10,77),(12,80),(14,82)]]; ROOT=[41,41,37,39]
def pieno(a,b,g=1,camp=True,bpm=140,mel=1):
    p=60/bpm/4; k=0
    while a+k*p<b-.01:
        t=a+k*p; s=k%16; bar=k//16; r=ROOT[(bar//2)%4]
        if s in (0,6,10): metti(CA,t,.92*g,dove=TAMB); metti(basso(r-12 if s else r-12,min(p*5,b-t)),t,.80*g)
        if s in (4,12): metti(MA,t,.55*g,.05,TAMB)
        metti(PC,t,(.20 if s%4==2 else .11)*g*(.8+.4*rg.random()),.25*(-1)**k,TAMB)
        if s in (13,15) and bar%2: metti(PC,t+p/2,.14*g,-.2,TAMB)
        if camp:
            for q,n in RIFF[bar%2]:
                if q==s: metti(campana(n-12+(0 if (bar//2)%4==0 else {1:0,2:-4,3:-2}[(bar//2)%4])),t,.50*g*mel,-.12)
        k+=1
CA,MA,PC=cassa(),mani(),piatto()
def scienza(a,b,g=1,bpm=112,acc=((53,60,65,68),(49,56,65,68),(56,60,63,68),(51,58,63,67)),bat=True,su=0):
    p=60/bpm/4; k=0
    while a+k*p<b-.01:
        t=a+k*p; s=k%16; bar=k//16; ch=acc[(bar//1)%len(acc)]
        if s==0: d=min(16*p,b-t); metti(tappeto(ch,d),t,1.0*g,-.1); metti(basso(ch[0]-24 if ch[0]>50 else ch[0]-12,min(p*7,b-t)),t,.42*g)
        if s in (8,11): metti(basso(ch[0]-24,min(p*2.6,b-t)),t,.30*g)
        n=ch[(k*3)%4]+12*((k//4)%2)+su; metti(pizzica(n+12),t,(.34 if s%4==0 else .20)*g,.35*np.sin(k*1.7))
        if bat:
            if s in (0,8): metti(CA,t,.46*g,dove=TAMB)
            if s==4 or s==12: metti(MA,t,.17*g,.1,TAMB)
            if s%2==0: metti(PC,t,.09*g,.3*(-1)**(k//2),TAMB)
        k+=1
g=lambda k:T[k][0]; X=dict(tri=g('04')-.16,seg=g('03')-.16,tut=g('08')-.14,meta=g('09')-.312,ser=g('11')-.14,mul=g('13a')-.05,ter=g('14')-.16,tav=W['14'][9]-.06,cre=g('15a')-.16,pas=g('17a')-.16,res=g('17b')-.02)
pieno(.0,X['tri'],1.0); scienza(X['tri'],X['tut'],.95,bpm=112); scienza(X['seg'],W['03'][9]-.05,.75,bpm=118)
pieno(X['tut'],X['seg'],.70,camp=False); pieno(X['meta'],X['ser'],.62,camp=False); r=t_(X['ser']-X['meta']); u=np.linspace(0,1,len(r)); metti(filtra(rg.normal(0,1,len(r)),600,5000)*u**3*.30,X['meta'],.8)
pieno(X['ser'],X['mul'],.66,camp=False); scienza(X['mul'],X['ter'],1.0,bpm=124,acc=((56,60,63,68),(51,58,63,67),(53,60,65,68),(49,56,61,65)))
pieno(X['ter'],X['tav'],.55,camp=False); p=.19; [metti(corda(n+12),X['tav']+.10+k*p,.55,.2*(-1)**k) for k,n in enumerate((53,0,56,60,0,56,53)) if n and X['tav']+k*p<X['cre']-.1]
scienza(X['cre'],g('16a')-.1,.85,bpm=116,bat=False); scienza(g('16a')-.1,X['pas'],1.0,bpm=116)
p=.17; [metti(corda(n+12),X['pas']+.02+k*p,.55,.2*(-1)**k) for k,n in enumerate((53,0,60,0,56,0,60,0,53,55,56,58,60,0,0,60,0)) if n and X['pas']+k*p<W['17a'][7]+.45]
pieno(X['res'],F+.1,1.0)
x=B+TAMB*.92; h=int(.7*SR); ir=np.stack([filtra(rg.normal(0,1,h)*np.exp(-np.arange(h)/SR/.14),300,5000) for _ in (0,1)],1); ir/=np.sqrt((ir**2).sum(0)); L=N+h; w=np.stack([np.fft.irfft(np.fft.rfft(filtra(B,250)[:,c],L)*np.fft.rfft(ir[:,c],L),L)[:N] for c in (0,1)],1); x=x+w*.20; e=int(.55*SR); q=int(F*SR); x[q-e:q]*=np.linspace(1,0,e)[:,None]; x[q:]=0
x=np.tanh(x*.75)/.75; x/=np.abs(x).max()/.8; f=wave.open('musica.wav','wb'); f.setnchannels(2); f.setsampwidth(2); f.setframerate(SR); f.writeframes((x*32767).astype(np.int16).tobytes()); f.close(); print('musica %.1f s'%(len(x)/SR),{k:round(v,1) for k,v in X.items()})
