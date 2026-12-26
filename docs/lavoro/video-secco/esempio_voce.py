# «Ad esempio nello squat, piu' scendi, piu' i glutei si allungano» (Davide, 26/12: non «E nello squat»). Le prime parole sono una lettura nuova, abbassata di 3,5 semitoni
# con abbassa.py; il resto e' la frase di prima. Volume e timbro si pareggiano sulle frasi vicine. 
import json,os,subprocess,wave,numpy as np; SR=48000; VEL=1.0; PIU=.972; PAUSA=.07
def leggi(p,fil='anull'): return np.frombuffer(subprocess.run(['ffmpeg','-v','error','-i',p,'-af',fil,'-ac','1','-ar',str(SR),'-f','f32le','-'],capture_output=True).stdout,np.float32).astype(float)
J=json.load(open('voci/durate.json')); v=leggi('voci/06.wav')
if J['06']['testo'].startswith('E nello'):
    g=leggi('eleven/grezzi/ad-esempio-nello-squat.flac'); s=lambda a,b,x:x[int(a*SR):int(b*SR)].copy(); k=int(.006*SR); f=lambda x:(x.__setitem__(slice(0,k),x[:k]*np.linspace(0,1,k)),x.__setitem__(slice(-k,None),x[-k:]*np.linspace(1,0,k)),x)[2]
    n=np.concatenate([f(s(.02,.775,g)),np.zeros(int(.075*SR)),f(s(.895,1.80,g))]); w=wave.open('voci/_e.wav','wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((n/np.abs(n).max()*.9*32767).astype(np.int16).tobytes()); w.close(); n=leggi('voci/_e.wav'); os.remove('voci/_e.wav')
    # timbro: spettro medio delle frasi vicine contro quello delle parole nuove, a bande larghe, al massimo 5 dB
    def spettro(x): m=4096; q=[x[i:i+m]*np.hanning(m) for i in range(0,len(x)-m,m//2)]; e=np.array([(y**2).mean() for y in q]); return np.mean([np.abs(np.fft.rfft(y))**2 for y,z in zip(q,e) if z>e.max()*.05],0)
    B=np.concatenate([leggi(f'voci/{i}.wav') for i in ('05','06','07')]); fr=np.fft.rfftfreq(4096,1/SR); a,b=spettro(n),spettro(B); C=np.geomspace(90,9000,22); G=np.array([10*np.log10(b[(fr>c/1.26)&(fr<c*1.26)].mean()/a[(fr>c/1.26)&(fr<c*1.26)].mean()) for c in C]); G-=np.median(G[(C>200)&(C<4000)]); G=np.clip(G,-5,5); X=np.fft.rfft(n); F=np.fft.rfftfreq(len(n),1/SR); n=np.fft.irfft(X*10**(np.interp(np.log(np.maximum(F,1)),np.log(C),G)/20),len(n)); print('timbro, correzioni in dB:',G.round(1).tolist())
    vol=lambda x:np.sqrt(np.mean(np.sort((x**2).reshape(-1))[-int(len(x)*.5):])); n*=vol(v[:int(.83*SR)])/vol(n)
    coda=f(s(PIU,len(v)/SR,v)); pausa=PAUSA; y=np.concatenate([n,np.zeros(int(round(pausa*SR))),coda]); y=y/np.abs(y).max()*.89
    w=wave.open('voci/06.wav','wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((y*32767).astype(np.int16).tobytes()); w.close(); d=len(n)/SR+pausa-PIU; J['06']=dict(testo='Ad esempio nello squat, più scendi, più i glutei si allungano.',dur=round(len(y)/SR,3)); json.dump(J,open('voci/durate.json','w'),ensure_ascii=False,indent=0); print('parole nuove %.2f s, pausa %.2f s, frase %.3f s'%(len(n)/SR,pausa,len(y)/SR))
    t=lambda q:round((q-.02-(.045 if q>.8 else 0))/VEL,3)
    for i in range(3):
        p=f'voci/parole{i}.json'
        if not os.path.exists(p): continue
        Q=json.load(open(p))
        if '06' in Q: Q['06']=[0.0,t(.20),t(.91),t(1.24)]+[round(q+d,3) for q in Q['06'][3:]]; json.dump(Q,open(p,'w')); print(Q['06'])
