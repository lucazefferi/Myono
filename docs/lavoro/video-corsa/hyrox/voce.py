# voce provvisoria e gratuita (Kokoro) del reel Hyrox: serve a vedere i tempi. Giulio solo quando Davide ordina il doppiaggio
import json,numpy as np,wave,os
Q=os.path.dirname(os.path.abspath(__file__))+'/'; from kokoro_onnx import Kokoro; V=Q+'../../voce/'; Kk=Kokoro(V+'kokoro.onnx',V+'voices.bin'); SR=48000
inv=lambda x,n=960:np.sqrt(np.convolve(x**2,np.ones(n)/n,'same'))
L=dict(a="Stai rovinando il tuo Àirox, e non è colpa dello sled pusc. Chi chiude un Àirox sotto l'ora, in media stacca gli altri di un minuto e mezzo sullo sled pusc.",b='Trentotto secondi sul ròuin.',c='Più di due minuti sui sèndbeg lanciz.',d='Più di tre sui wool bòls.',e='Miòno è in beta gratuita, link in bio.',f="Ma c'è un punto dove il distacco è più grande di tutti questi messi insieme.",g='La corsa: dieci minuti.',h='Ma correre di più non basta: devi saper correre con le gambe già cotte.',i='Mandalo a chi si allena solo sullo sled pusc.')
PR=dict(a=.25,b=.45,c=.45,d=.45,e=.45,f=.3,g=.5,h=.5,i=.5); t=0; T={}; W={}
for k,s in L.items():
    ys=[]; w=[]; n=0
    for p in s.replace(', ',',|').replace(': ',':|').replace('. ','.|').split('|'):
        y,sr=Kk.create(p,voice='im_nicola',speed=1.08,lang='it'); y=np.interp(np.arange(int(len(y)*SR/sr))*sr/SR,np.arange(len(y)),y); e=inv(y); q=np.flatnonzero(e>e.max()*.03); y=y[max(0,q[0]-1400):q[-1]+3000]; l=[len(x)+1.5 for x in p.split()]; w+=[(n+len(y)*sum(l[:i])/sum(l))/SR for i in range(len(l))]; g=int((.30 if p.endswith('.') else .13)*SR); ys+=[y,np.zeros(g)]; n+=len(y)+g
    y=np.concatenate(ys[:-1]); y=y/np.sqrt((y[np.abs(y)>.02]**2).mean())*.12; o=wave.open(Q+f'voci/{k}.wav','wb'); o.setnchannels(1); o.setsampwidth(2); o.setframerate(SR); o.writeframes((np.clip(y,-1,1)*32767).astype(np.int16).tobytes()); o.close()
    a=round(t+PR[k],3); t=round(a+len(y)/SR,3); T[k]=[a,t]; W[k]=[round(a+v,3) for v in w]
json.dump(dict(T=T,W=W,FINE=round(t+.55,2)),open(Q+'tempi.json','w')); print(T,'FINE',t+.55); print({k:len(v) for k,v in W.items()})
