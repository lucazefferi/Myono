import sys,json,re,wave,difflib,unicodedata,glob,numpy as np,scipy.signal as sg
from kokoro_onnx import Kokoro
import sherpa_onnx
V='/tmp/claude-0/s/063697067104/scratchpad/voce/'; K=Kokoro(V+'kokoro.onnx',V+'voices.bin'); st=K.get_voice_style('im_nicola')*.72+K.get_voice_style('am_onyx')*.28
d=glob.glob(V+'sherpa-onnx-nemo-parakeet*')[0]+'/'; R=sherpa_onnx.OfflineRecognizer.from_transducer(encoder=d+'encoder.int8.onnx',decoder=d+'decoder.int8.onnx',joiner=d+'joiner.int8.onnx',tokens=d+'tokens.txt',num_threads=4,model_type='nemo_transducer')
L=[('h1',"Se fai le alzate laterali così,"),('h2',"le tue spalle non cresceranno mai."),('s1',"Seguici, e le correggiamo adesso."),
('a1',"Primo: lo slancio."),('a2',"Se dondoli, il peso è troppo."),('a3',"Scendi di carico, e tieni fermo il busto."),
('b1',"Secondo: le spalle verso le orecchie."),('b2',"Così entra il trapezio."),('b3',"Tienile basse, e allontana i manubri dal corpo."),
('c1',"Terzo: le mani più in alto dei gomiti."),('c2',"Gomiti appena flessi, e sali fino all'altezza delle spalle."),('d1',"Poi scendi lento, senza lasciarli cadere."),
('f1',"Su Miòno le trovi nella tua scheda: serie, recuperi ed esecuzione."),('f2',"Siamo in beta: link in bio.")]
N=lambda s:re.sub(r'[^a-z0-9]','',unicodedata.normalize('NFD',s.lower()).encode('ascii','ignore').decode()); SR=24000; D={};W={}
for k,s in L:
    f=K.tokenizer.phonemize(s,'it').replace('mjˈɔno','miˈɔno'); x,_=K.create(f,voice=st,speed=1.15,is_phonemes=True); e=np.sqrt(np.convolve(x**2,np.ones(240)/240,'same')); q=np.flatnonzero(e>e.max()*.02); x=x[max(0,q[0]-200):min(len(x),q[-1]+900)]; x=x/np.sqrt(np.mean(x[np.abs(x)>.02]**2))*.12
    w=wave.open(f'voci/{k}.wav','wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((np.clip(x,-1,1)*32767).astype(np.int16).tobytes()); w.close(); dur=len(x)/SR
    y=np.r_[np.zeros(6400),sg.resample_poly(x,2,3),np.zeros(6400)].astype(np.float32); z=R.create_stream(); z.accept_waveform(16000,y); R.decode_stream(z); r=z.result; WR=[]
    for tk,t in zip(r.tokens,r.timestamps):
        if tk.startswith((' ','▁')) or not WR: WR.append([tk.strip(' ▁'),t-.4])
        else: WR[-1][0]+=tk
    P=s.split(); T=[None]*len(P)
    for i,j,n in difflib.SequenceMatcher(None,[N(p) for p in P],[N(a) for a,_ in WR],False).get_matching_blocks():
        for g in range(n): T[i+g]=max(0,float(WR[j+g][1]))
    T[0]=0.; c=np.cumsum([0]+[len(p)+1.5 for p in P]); c=c/c[-1]*dur; kn=[i for i in range(len(P)) if T[i] is not None]; T=[T[i] if T[i] is not None else float(np.interp(c[i],[c[g] for g in kn]+[dur],[T[g] for g in kn]+[dur])) for i in range(len(P))]
    D[k]=dict(testo=s,dur=round(dur,3)); W[k]=[round(v,3) for v in T]; print(k,round(dur,2),r.text,'| persi',[P[i] for i in range(len(P)) if i not in kn],W[k])
json.dump(D,open('voci/durate.json','w'),ensure_ascii=False); json.dump(W,open('voci/parole.json','w')); print('totale',round(sum(v['dur'] for v in D.values()),1),'parole',sum(len(v['testo'].split()) for v in D.values()))
