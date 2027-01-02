# voce provvisoria e gratuita (Kokoro) del secondo reel Hyrox (rotto.py): serve a vedere i tempi. Giulio solo quando Davide ordina il doppiaggio
import json,numpy as np,wave,os
Q=os.path.dirname(os.path.abspath(__file__))+'/'; from kokoro_onnx import Kokoro; V=Q+'../../voce/'; Kk=Kokoro(V+'kokoro.onnx',V+'voices.bin'); SR=48000
inv=lambda x,n=960:np.sqrt(np.convolve(x**2,np.ones(n)/n,'same'))
L=dict(a='Stai rovinando il tuo Àirox, se alleni forza e corsa in giorni separati.',b='Spingere la slitta da riposato è facile.',c='Farlo dopo un chilometro di corsa è un altro sport.',d='Spesso non ti manca la forza:',e='non sai correre da stanco.',f='Una volta a settimana:',g='un chilometro a ritmo gara,',h='cinquanta affondi o trenta bèrpis,',i='e un altro chilometro, senza recupero.',j='Salvalo, e tagga il tuo compagno di Àirox.')
PR=dict(a=.2,b=.25,c=.25,d=.3,e=.15,f=.3,g=.15,h=.18,i=.18,j=.3); t=0; T={}; W={}
for k,s in L.items():
    ys=[]; w=[]; n=0
    for p in s.replace(', ',',|').replace(': ',':|').replace('? ','?|').replace('. ','.|').split('|'):
        y,sr=Kk.create(p,voice='im_nicola',speed=1.08,lang='it'); y=np.interp(np.arange(int(len(y)*SR/sr))*sr/SR,np.arange(len(y)),y); e=inv(y); q=np.flatnonzero(e>e.max()*.03); y=y[max(0,q[0]-1400):q[-1]+3000]; l=[len(x)+1.5 for x in p.split()]; w+=[(n+len(y)*sum(l[:i])/sum(l))/SR for i in range(len(l))]; g=int((.30 if p.endswith('.') else .13)*SR); ys+=[y,np.zeros(g)]; n+=len(y)+g
    y=np.concatenate(ys[:-1]); y=y/np.sqrt((y[np.abs(y)>.02]**2).mean())*.12; o=wave.open(Q+f'voci_r/{k}.wav','wb'); o.setnchannels(1); o.setsampwidth(2); o.setframerate(SR); o.writeframes((np.clip(y,-1,1)*32767).astype(np.int16).tobytes()); o.close()
    a=round(t+PR[k],3); t=round(a+len(y)/SR,3); T[k]=[a,t]; W[k]=[round(a+v,3) for v in w]
json.dump(dict(T=T,W=W,FINE=round(t+1.2,2)),open(Q+'tempi_r.json','w')); print(T,'FINE',t+1.2); print({k:len(v) for k,v in W.items()})
