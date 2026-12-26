# la frase 03 presa dalla lettura A-5, stirata a tratti perche' le parole cadano dove le immagini le aspettano
import json,re,subprocess,wave,numpy as np,sys; SR=48000
f=sys.argv[1]; T=json.load(open(f.replace('.mp3','.tempi.json'))); tx=''.join(T['c']); lo=re.sub(r'\[[^\]]*\]',lambda m:' '*len(m.group()),tx).lower(); i=lo.index('ma prima'); P=[]
for w in 'ma prima seguici o resterai un secco a vita'.split(): j=lo.index(w,i); P.append((w,T['a'][j],T['b'][j+len(w)-1])); i=j+len(w)
J=json.load(open('web/dati/tempi.json')); a0,b0=J['T']['03']; W=[x-a0 for x in J['W']['03']]; dur=b0-a0; print('nuova',[(w,round(a-P[0][1],2)) for w,a,_ in P],'fine %.2f'%(P[-1][2]-P[0][1])); print('attese',[round(x,2) for x in W],'fine %.2f'%dur)
x=np.frombuffer(subprocess.run(['ffmpeg','-v','error','-i',f,'-ac','1','-ar',str(SR),'-f','f32le','-'],capture_output=True).stdout,np.float32).astype(float); s0=P[0][1]-.085
def pezzo(a,b,d):
    y=x[int(a*SR):int(b*SR)]; v=(b-a)/d; r=subprocess.run(['ffmpeg','-v','error','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-af',f'rubberband=tempo={v:.4f}:pitchq=quality:transients=smooth','-f','f32le','-'],input=y.astype(np.float32).tobytes(),capture_output=True); z=np.frombuffer(r.stdout,np.float32).astype(float); n=int(d*SR); print('  tratto %.2f-%.2f velocita %.2f'%(a,b,v)); return np.pad(z,(0,max(0,n-len(z))))[:n]
ia=P[3][1]-.02; za=pezzo(s0,ia,W[3]-.02); zb=pezzo(ia,P[-1][2]+.10,dur-W[3]+.02); k=int(.012*SR); za[-k:]*=np.linspace(1,0,k); zb[:k]*=np.linspace(0,1,k); z=np.concatenate([za,zb]); z=z/np.abs(z).max()*.89; r=int(.006*SR); z[:r]*=np.linspace(0,1,r); z[-int(.03*SR):]*=np.linspace(1,0,int(.03*SR))
w=wave.open('voci/03.wav','wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((z*32767).astype(np.int16).tobytes()); w.close(); print('durata %.2f'%(len(z)/SR))
