# «Puoi fare ripetizioni perfette...» senza il «Ma» davanti: due «Ma» di fila stonavano (Davide, 26/12). Si taglia nella chiusura della P e se ne rinforza lo scoppio
import json,os,wave,numpy as np; SR=48000; TAGLIO=.202; SCOPPIO=.232; G=3.0
w=wave.open('voci/09.wav'); x=np.frombuffer(w.readframes(w.getnframes()),np.int16).astype(float)/32768; J=json.load(open('voci/durate.json'))
if J['09']['testo'].startswith('Ma '):
    t=np.arange(len(x))/SR; x=x*(1+(G-1)*np.exp(-((t-SCOPPIO)/.011)**2)); y=x[int(TAGLIO*SR):].copy(); k=int(.004*SR); y[:k]*=np.linspace(0,1,k); y=y/np.abs(y).max()*.89
    w=wave.open('voci/09.wav','wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((y*32767).astype(np.int16).tobytes()); w.close(); J['09']=dict(testo='P'+J['09']['testo'][4:],dur=round(len(y)/SR,3)); json.dump(J,open('voci/durate.json','w'),ensure_ascii=False,indent=0)
    for n in range(3):
        p=f'voci/parole{n}.json'
        if not os.path.exists(p): continue
        Q=json.load(open(p))
        if '09' in Q: Q['09']=[0.0]+[round(v-TAGLIO,3) for v in Q['09'][2:]]; json.dump(Q,open(p,'w'))
print(J['09'])
