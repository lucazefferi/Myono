# dalla lettura intera alle singole frasi: tagli nei silenzi, tempi delle parole da ElevenLabs
import json,subprocess,numpy as np,wave,sys,os
Q=os.path.dirname(os.path.abspath(__file__))+'/'; sys.path.insert(0,Q)
from leggi import di,REGIA,L
f,T,_=di(REGIA+' '.join(t for _,t in L),'giulio'); SR=48000; x=np.frombuffer(subprocess.run(['ffmpeg','-v','error','-i',f,'-ac','1','-ar',str(SR),'-f','f32le','-'],capture_output=True).stdout,np.float32); s=''.join(T['c']); i=0; J=[]
for k,t in L: j=s.index(t,i); J.append((k,t,j)); i=j+len(t)
env=np.sqrt(np.convolve(x**2,np.ones(960)/960,'same')); so=env.max()*.022; D={}; W={}; tagli=[0.]
for (k,t,j),(k2,t2,j2) in zip(J,J[1:]):    # il punto piu' silenzioso attorno al passaggio
    e=T['a'][j2]; a,b=int((e-.45)*SR),int((e+.22)*SR); m=np.convolve(env[a:b],np.ones(2400)/2400,'same'); tagli.append((a+2400+int(np.argmin(m[2400:-2400])))/SR)
tagli.append(len(x)/SR)
for n,(k,t,j) in enumerate(J):
    a,b=int(tagli[n]*SR),int(tagli[n+1]*SR); q=np.flatnonzero(env[a:b]>so); a0=max(a,a+q[0]-int(.03*SR)); b0=min(b,a+q[-1]+int(.09*SR)); y=x[a0:b0].copy(); r=int(.012*SR); y[:r]*=np.linspace(0,1,r); y[-r*3:]*=np.linspace(1,0,r*3); g=wave.open(Q+f'../voci/{k}.wav','wb'); g.setnchannels(1); g.setsampwidth(2); g.setframerate(SR); g.writeframes((np.clip(y,-1,1)*32767).astype(np.int16).tobytes()); g.close()
    P=t.split(); c=j; w=[]
    for p in P: c=s.index(p,c); w.append(round(max(0,T['a'][c]-a0/SR),3)); c+=len(p)
    w[0]=0.; D[k]=dict(testo=t,dur=round(len(y)/SR,3)); W[k]=w; print(k,D[k]['dur'],'taglio %.2f'%tagli[n],'silenzio %.4f'%env[int(tagli[n]*SR)] if n else '',w)
json.dump(D,open(Q+'../voci/durate.json','w'),ensure_ascii=False); json.dump(W,open(Q+'../voci/parole.json','w')); print('totale',round(sum(v['dur'] for v in D.values()),1),'picco',round(float(np.abs(x).max()),2))
