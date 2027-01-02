# voce provvisoria e gratuita (Kokoro) del reel Hyrox: serve a vedere i tempi. Giulio solo quando Davide ordina il doppiaggio
import json,numpy as np,wave,os
Q=os.path.dirname(os.path.abspath(__file__))+'/'; from kokoro_onnx import Kokoro; V=Q+'../../voce/'; Kk=Kokoro(V+'kokoro.onnx',V+'voices.bin'); SR=48000
inv=lambda x,n=960:np.sqrt(np.convolve(x**2,np.ones(n)/n,'same'))
L=dict(a="Stai rovinando il tuo Àirox, e non è colpa della slitta. Ecco quanto stacca gli altri chi chiude sotto l'ora.",b='Vogatore: trentotto secondi.',s='Slitta: un minuto e mezzo.',c='Affondi: più di due minuti.',d='Wool bòl: più di tre.',e='Miòno è in beta gratuita, link in bio.',f='Ma il distacco più grande',g='è la corsa: dieci minuti.',h='Allenati a correre dopo le stazioni, con le gambe già cotte.',i='Mandalo a chi fa solo slitta.')
PR=dict(a=.2,b=.17,s=.17,c=.17,d=.17,e=.17,f=.17,g=.03,h=.2,i=.2); t=0; T={}; W={}
for k,s in L.items():
    ys=[]; w=[]; n=0
    for p in s.replace(', ',',|').replace(': ',':|').replace('. ','.|').split('|'):
        y,sr=Kk.create(p,voice='im_nicola',speed=1.08,lang='it'); y=np.interp(np.arange(int(len(y)*SR/sr))*sr/SR,np.arange(len(y)),y); e=inv(y); q=np.flatnonzero(e>e.max()*.03); y=y[max(0,q[0]-1400):q[-1]+3000]; l=[len(x)+1.5 for x in p.split()]; w+=[(n+len(y)*sum(l[:i])/sum(l))/SR for i in range(len(l))]; g=int((.30 if p.endswith('.') else .13)*SR); ys+=[y,np.zeros(g)]; n+=len(y)+g
    y=np.concatenate(ys[:-1]); y=y/np.sqrt((y[np.abs(y)>.02]**2).mean())*.12; o=wave.open(Q+f'voci/{k}.wav','wb'); o.setnchannels(1); o.setsampwidth(2); o.setframerate(SR); o.writeframes((np.clip(y,-1,1)*32767).astype(np.int16).tobytes()); o.close()
    a=round(t+PR[k],3); t=round(a+len(y)/SR,3); T[k]=[a,t]; W[k]=[round(a+v,3) for v in w]
json.dump(dict(T=T,W=W,FINE=round(t+1.2,2)),open(Q+'tempi.json','w')); print(T,'FINE',t+1.2); print({k:len(v) for k,v in W.items()})
