# le frasi dei reel corti, tagliate da quelle gia' pagate di «Secco»: niente crediti. Prima si rifanno le voci di «Secco» (README, passo 5)
import os,wave,json,sys,numpy as np; os.makedirs("voci",exist_ok=True); SR=48000; V='../voci/'
def leggi(p): w=wave.open(p); assert w.getframerate()==SR; return np.frombuffer(w.readframes(w.getnframes()),np.int16).astype(float)/32768
def scrivi(p,x): w=wave.open(p,'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((np.clip(x,-1,1)*32767).astype(np.int16).tobytes()); w.close()
P={}; [P.update(json.load(open(f'{V}parole{i}.json'))) for i in range(3)]
def muto(x,a,b):   # il punto piu' muto fra a e b (secondi)
    e=np.convolve(x**2,np.ones(480)/480,'same'); i,j=int(a*SR),int(b*SR); return (i+int(np.argmin(e[i:j])))/SR
def taglia(k,parola,nuovo,da,a,prima=.012):
    x=leggi(V+k+'.wav'); c=muto(x,P[k][parola]+da,P[k][parola]+a); y=x[int(c*SR):].copy(); e=np.sqrt(np.convolve(y**2,np.ones(240)/240,'same')); s=max(0,np.flatnonzero(e>.006)[0]-int(prima*SR)); y=y[s:]; r=int(.006*SR); y[:r]*=np.linspace(0,1,r); y=y/np.abs(y).max()*.89; scrivi(f'voci/{nuovo}.wav',y); ini=c+s/SR; W=[0.0]+[round(p-ini,2) for p in P[k][parola+1:]]; print(nuovo,'da',k,'taglio a %.2f (parola a %.2f)'%(ini,P[k][parola]),'durata %.2f'%(len(y)/SR),W); return dict(dur=round(len(y)/SR,3),parole=W)
D={}; D['04b']=taglia('04',2,'04b',-.22,.04); D['10b']=taglia('10',2,'10b',-.22,.04); D['03b']=taglia('03',5,'03b',-.16,.03); json.dump(D,open('voci/tagli.json','w'))
