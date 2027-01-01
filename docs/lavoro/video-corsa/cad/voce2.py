# reel «164 o 180?»: il titolo da solo, deciso ma non allarmato; tutto il resto letto in una volta, diretto e senza accondiscendenza (Davide). Le richieste gia' fatte non si ripagano
import json,subprocess,numpy as np,wave,sys,os
Q=os.path.dirname(os.path.abspath(__file__))+'/'; sys.path.insert(0,Q+'../eleven')
from leggi import di
SR=48000; W={}; D={}; rm=lambda v:np.sqrt((v[np.abs(v)>.02]**2).mean()); inv=lambda x,n=960:np.sqrt(np.convolve(x**2,np.ones(n)/n,'same'))
def audio(f): return np.frombuffer(subprocess.run(['ffmpeg','-v','error','-i',f,'-ac','1','-ar',str(SR),'-f','f32le','-'],capture_output=True).stdout,np.float32).copy()
def scrivi(k,t,y,w): r=int(.012*SR); y=y.copy(); y[:r]*=np.linspace(0,1,r); y[-3*r:]*=np.linspace(1,0,3*r); g=wave.open(Q+f'voci/{k}.wav','wb'); g.setnchannels(1); g.setsampwidth(2); g.setframerate(SR); g.writeframes((np.clip(y,-1,1)*32767).astype(np.int16).tobytes()); g.close(); D[k]=dict(testo=t,dur=round(len(y)/SR,3)); W[k]=[round(float(max(0,v)),3) for v in w]; W[k][0]=0.; print(k,D[k]['dur'],W[k])
g=wave.open(Q+'../voci/b2.wav'); rif=rm(np.frombuffer(g.readframes(g.getnframes()),np.int16)/32768); g.close()
def parole(s,T,t,j):
    w=[]
    for p in t.split(): j=s.index(p,j); w.append(T['a'][j]); j+=len(p)
    return w
t='Stai correndo male.'; f,T,cr=di("[calm, informative, neutral explanation] "+t,'cadenza-h1'); print('titolo, crediti',cr); z=audio(f); e=inv(z); q=np.flatnonzero(e>e.max()*.022); a=max(0,q[0]-int(.03*SR)); y=z[a:q[-1]+int(.09*SR)]; s=''.join(T['c']); scrivi('h1',t,y*rif/rm(y)*1.0,[v-a/SR for v in parole(s,T,t,s.index(t))])
L=[('b2','Se la cadenza è troppo bassa, il piede resta più tempo a terra, e il ginocchio si carica di più.'),('b3','Alla stessa velocità, aumenta la cadenza: passi più corti, contatto più breve,'),('b4','meno carico, e le ginocchia ringraziano.'),('x1','Mandalo a chi sbaglia la cadenza.'),('f2','Miòno è in beta gratuita, link in bio.')]
f,T,cr=di("[direct, confident, matter-of-fact, firm] "+' '.join(t for _,t in L),'cadenza-diretta'); print('resto, crediti',cr); z=audio(f); z*=rif/rm(z); e=inv(z); so=e.max()*.022; s=''.join(T['c']); j=0; P=[]
for k,t in L: j=s.index(t,j); P.append((k,t,j,parole(s,T,t,j))); j+=len(t)
def buco(x,prima=.45,dopo=.06): a,b=int((x-prima)*SR),int((x+dopo)*SR); m=np.convolve(e[a:b],np.ones(1200)/1200,'same')[1200:-1200]; i=a+1200+int(np.argmin(m)); print('  taglio %.2f (parola a %.2f) livello %.4f, voce %.3f'%(i/SR,x,m.min(),e.max())); return i
tg=[0]+[buco(p[3][0],.22 if p[0]=='b4' else .45) for p in P[1:]]+[len(z)]
for n,(k,t,j,w) in enumerate(P):
    a,b=tg[n],tg[n+1]; q=a+np.flatnonzero(e[a:b]>so); a0=a if k=='b4' else max(a,q[0]-int(.03*SR)); b0=b if k=='b3' else min(b,q[-1]+int(.09*SR)); y=z[a0:b0]; w=[v-a0/SR for v in w]
    if k=='b3':         # ci si ferma a «cadenza»: li' il ritmo passa a 180
        c=buco(P[n][3][6],.3)-a0; y=y[:c]; y=y[:np.flatnonzero(inv(y)>so)[-1]+int(.09*SR)]; w=w[:6]; t=' '.join(t.split()[:6])      # passi, contatto e carico non si dicono piu': compaiono insieme a schermo, e il reel si accorcia (Davide)
    scrivi(k,t,y,w)
# titolo, articolazioni, tendini e rapporto verticale in una lettura sola, cosi' il tono e' lo stesso (doppiata su ordine di Davide). Una frase nuova: prima la voce provvisoria (voce2-v17.py), poi si aspetta l'ordine
L2=[('h1','Stai correndo male.'),('b2','Se la cadenza è troppo bassa, il piede resta più tempo a terra, e le articolazioni si sovraccaricano.'),('b4','Ginocchia, polpacci e tendini ringraziano.'),('b5','Diminuisce anche il rapporto verticale, e la corsa può diventare più efficiente.')]
f,T,cr=di("[direct, confident, matter-of-fact, firm] "+' '.join(t for _,t in L2),'cadenza-tutta'); print('tutta, crediti',cr); z=audio(f); z*=rif/rm(z); e=inv(z); so=e.max()*.022; s=''.join(T['c']); j=0; P=[]
for k,t in L2: j=s.index(t,j); P.append((k,t,parole(s,T,t,j))); j+=len(t)
tg=[0]+[buco(p[2][0]) for p in P[1:]]+[len(z)]
for n,(k,t,w) in enumerate(P): a,b=tg[n],tg[n+1]; q=a+np.flatnonzero(e[a:b]>so); a0=max(a,q[0]-int(.03*SR)); scrivi(k,t,z[a0:min(b,q[-1]+int(.09*SR))],[v-a0/SR for v in w])
# «e la corsa guadagna efficienza»: la frase intera, ridoppiata da sola su ordine di Davide
t='Diminuisce anche il rapporto verticale, e la corsa guadagna efficienza.'; f,T,cr=di("[direct, confident, matter-of-fact, firm] "+t,'cadenza-b5'); print('b5, crediti',cr); z=audio(f); z*=rif/rm(z); e=inv(z); q=np.flatnonzero(e>e.max()*.022); a0=max(0,q[0]-int(.03*SR)); s=''.join(T['c']); scrivi('b5',t,z[a0:q[-1]+int(.09*SR)],[v-a0/SR for v in parole(s,T,t,s.index(t))])
PR=dict(h1=.30,b2=.38,b3=.40,b4=1.05,b5=.35,x1=.75,f2=.45); t=0; Z={}
for k in PR: a=round(t+PR[k],3); t=round(a+D[k]['dur'],3); Z[k]=[a,t]
json.dump(dict(T=Z,W={k:[round(Z[k][0]+v,3) for v in W[k]] for k in Z},P={k:D[k]['testo'].split() for k in Z},FINE=round(t+1.3,2)),open(Q+'tempi2.json','w'),ensure_ascii=False,indent=0); print(Z,'FINE',t+1.3)
