# «Ma prima di andare avanti, seguici... o resterai un secco a vita» (lettura F-5): tre pezzi di parlato, pause accorciate, un po' piu' svelta
import json,os,re,subprocess,wave,numpy as np,sys; SR=48000; VEL=float(sys.argv[1]) if len(sys.argv)>1 else 1.12; PAUSE=(.13,.17)
f='eleven/grezzi/0546b6ed10b2.mp3'; x=np.frombuffer(subprocess.run(['ffmpeg','-v','error','-i',f,'-ac','1','-ar',str(SR),'-f','f32le','-'],capture_output=True).stdout,np.float32).astype(float)
e=np.sqrt(np.convolve(x**2,np.ones(480)/480,'same')); so=.0045
def voce(a,b): k=np.flatnonzero(e[int(a*SR):int(b*SR)]>so); return a+k[0]/SR-.012,a+k[-1]/SR+.035     # dove comincia e finisce davvero il parlato
Z=[voce(.08,1.72),voce(1.66,2.66),voce(2.66,4.70)]; print('pezzi',[(round(a,3),round(b,3)) for a,b in Z])
T=json.load(open(f.replace('.mp3','.tempi.json'))); tx=''.join(T['c']); lo=re.sub(r'\[[^\]]*\]',lambda m:' '*len(m.group()),tx).lower(); i=0; P=[]
for w in 'ma prima di andare avanti seguici o resterai un secco a vita'.split(): j=lo.index(w,i); P.append((w,T['a'][j])); i=j+len(w)
out=[];W=[];t=0; k=int(.008*SR)
for n,(a,b) in enumerate(Z):
    y=x[int(a*SR):int(b*SR)].copy(); y[:k]*=np.linspace(0,1,k); y[-k*3:]*=np.linspace(1,0,k*3); idx={0:range(0,5),1:range(5,6),2:range(6,12)}[n]; W+=[round((t+max(0,P[q][1]-a))/VEL,2) if q!=idx[0] else round(t/VEL,2) for q in idx]; out.append(y); t+=b-a
    if n<2: out.append(np.zeros(int(PAUSE[n]*SR))); t+=PAUSE[n]
y=np.concatenate(out); r=subprocess.run(['ffmpeg','-v','error','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-af',f'rubberband=tempo={VEL:.4f}:pitchq=quality:transients=smooth','-f','f32le','-'],input=y.astype(np.float32).tobytes(),capture_output=True); z=np.frombuffer(r.stdout,np.float32).astype(float)[:int(t/VEL*SR)]
z=z/np.abs(z).max()*.89; q=int(.02*SR); z[-q:]*=np.linspace(1,0,q); w=wave.open('voci/03.wav','wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((z*32767).astype(np.int16).tobytes()); w.close()
D=json.load(open('voci/durate.json')); D['03']=dict(testo='Ma prima di andare avanti, SEGUICI... o resterai un secco a VITA.',dur=round(len(z)/SR,3)); json.dump(D,open('voci/durate.json','w'),ensure_ascii=False,indent=0)
for n in range(3):
    p=f'voci/parole{n}.json'
    if not os.path.exists(p): continue
    J=json.load(open(p))
    if '03' in J: J['03']=[float(v) for v in W]; json.dump(J,open(p,'w'))
print('durata %.2f'%(len(z)/SR),'parole',[(p_[0],float(v)) for p_,v in zip(P,W)])
