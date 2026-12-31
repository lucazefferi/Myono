# reel «164 o 180?»: tre frasi nuove di Giulio in una richiesta sola, le altre riprese dal reel sulle ginocchia
import json,subprocess,numpy as np,wave,sys,os,shutil
Q=os.path.dirname(os.path.abspath(__file__))+'/'; sys.path.insert(0,Q+'../eleven')
from leggi import di,REGIA
SR=48000; L=[('h1','Corri con questo ritmo?'),('b1','Cadenza bassa.'),('x1','Mandalo a chi sbaglia la cadenza.')]
f,T,cr=di(REGIA+' '.join(t for _,t in L),'cadenza-nuove'); print('crediti',cr)
x=np.frombuffer(subprocess.run(['ffmpeg','-v','error','-i',f,'-ac','1','-ar',str(SR),'-f','f32le','-'],capture_output=True).stdout,np.float32); s=''.join(T['c']); env=np.sqrt(np.convolve(x**2,np.ones(960)/960,'same')); so=env.max()*.022
J=[];i=0
for k,t in L: j=s.index(t,i); J.append((k,t,j)); i=j+len(t)
tg=[0.]
for k,t,j in J[1:]: e=T['a'][j]; a,b=int((e-.5)*SR),int((e+.06)*SR); m=np.convolve(env[a:b],np.ones(2400)/2400,'same'); c=2400+int(np.argmin(m[2400:-2400])); tg.append((a+c)/SR); print(k,'taglio %.2f livello %.4f'%(tg[-1],m[c]),'inizio dichiarato',round(e,2))
tg.append(len(x)/SR); W={}; D={}; rm=lambda v:np.sqrt((v[np.abs(v)>.02]**2).mean()); g=wave.open(Q+'../voci/b2.wav'); rif=rm(np.frombuffer(g.readframes(g.getnframes()),np.int16)/32768)
for n,(k,t,j) in enumerate(J):
    a,b=int(tg[n]*SR),int(tg[n+1]*SR); q=np.flatnonzero(env[a:b]>so); a0=max(a,a+q[0]-int(.03*SR)); b0=min(b,a+q[-1]+int(.09*SR)); y=x[a0:b0].copy(); y*=rif/rm(y); r=int(.012*SR); y[:r]*=np.linspace(0,1,r); y[-3*r:]*=np.linspace(1,0,3*r)
    g=wave.open(Q+f'voci/{k}.wav','wb'); g.setnchannels(1); g.setsampwidth(2); g.setframerate(SR); g.writeframes((np.clip(y,-1,1)*32767).astype(np.int16).tobytes()); g.close(); c=j; w=[]
    for p in t.split(): c=s.index(p,c); w.append(round(max(0,T['a'][c]-a0/SR),3)); c+=len(p)
    w[0]=0.; W[k]=w; D[k]=dict(testo=t,dur=round(len(y)/SR,3))
t='Corri a questo ritmo?'; f2,T2,cr=di(REGIA+t,'cadenza-h1'); print('rifatta h1, crediti',cr)     # la domanda, ridoppiata da sola (Davide)
z=np.frombuffer(subprocess.run(['ffmpeg','-v','error','-i',f2,'-ac','1','-ar',str(SR),'-f','f32le','-'],capture_output=True).stdout,np.float32); e2=np.sqrt(np.convolve(z**2,np.ones(960)/960,'same')); q=np.flatnonzero(e2>e2.max()*.022); a0=max(0,q[0]-int(.03*SR)); y=z[a0:q[-1]+int(.09*SR)].copy(); y*=rif/rm(y); r=int(.012*SR); y[:r]*=np.linspace(0,1,r); y[-3*r:]*=np.linspace(1,0,3*r)
g=wave.open(Q+'voci/h1.wav','wb'); g.setnchannels(1); g.setsampwidth(2); g.setframerate(SR); g.writeframes((np.clip(y,-1,1)*32767).astype(np.int16).tobytes()); g.close(); s2=''.join(T2['c']); c=s2.index(t); w=[]
for p in t.split(): c=s2.index(p,c); w.append(round(float(max(0,T2['a'][c]-a0/SR)),3)); c+=len(p)
w[0]=0.; W['h1']=w; D['h1']=dict(testo=t,dur=round(len(y)/SR,3))
o=json.load(open(Q+'../voci/durate.json')); ow=json.load(open(Q+'../voci/parole.json'))
for k in ('b2','b3','f2'): shutil.copy(Q+f'../voci/{k}.wav',Q+f'voci/{k}.wav'); D[k]=o[k]; W[k]=ow[k]
PR=dict(h1=.75,b1=.45,b2=.30,b3=.40,x1=.75,f2=.45); PR['b1']=round(2.419-PR['h1']-D['h1']['dur'],3); print('pausa dopo la domanda',PR['b1']); t=0; Z={}      # il resto del reel resta dov'era
for k in ('h1','b1','b2','b3','x1','f2'): a=round(t+PR[k],3); t=round(a+D[k]['dur'],3); Z[k]=[a,t]
json.dump(dict(T=Z,W={k:[round(Z[k][0]+v,3) for v in W[k]] for k in Z},P={k:D[k]['testo'].split() for k in Z},FINE=round(t+1.3,2)),open(Q+'tempi2.json','w'),ensure_ascii=False,indent=0); print(Z,'FINE',t+1.3); print({k:W[k] for k in ('h1','b1','x1')})
