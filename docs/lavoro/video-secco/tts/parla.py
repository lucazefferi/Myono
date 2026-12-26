# Kokoro in italiano: testo -> onda a 24 kHz. voce = {'im_nicola':.8,'am_onyx':.2}
import os,numpy as np,json,re,onnxruntime as ort
from phonemizer.backend.espeak.wrapper import EspeakWrapper
import espeakng_loader,phonemizer
EspeakWrapper.set_library(espeakng_loader.get_library_path()); EspeakWrapper.set_data_path(espeakng_loader.get_data_path())
B=os.path.dirname(os.path.abspath(__file__))+'/'
VOC=json.load(open(B+'scarica/kokoro_onnx/kokoro_onnx/config.json'))['vocab']
IT=phonemizer.backend.EspeakBackend(language='it',preserve_punctuation=True,with_stress=True,tie='^',language_switch='remove-flags')
E2M=sorted({'a^ɪ':'I','a^ʊ':'W','d^z':'ʣ','d^ʒ':'ʤ','e^ɪ':'A','o^ʊ':'O','ə^ʊ':'Q','s^s':'S','t^s':'ʦ','t^ʃ':'ʧ','ɔ^ɪ':'Y'}.items())
o=ort.SessionOptions(); o.intra_op_num_threads=2; o.log_severity_level=3; S=ort.InferenceSession(B+'kokoro.onnx',o,providers=['CPUExecutionProvider'])
V={}
def stile(v,n):
    out=0; tot=sum(v.values())
    for k,p in v.items():
        if k not in V: V[k]=np.fromfile(B+f'scarica/kokoro-js/voices/{k}.bin',np.float32).reshape(-1,256)
        out=out+V[k][min(n,len(V[k])-1)]*(p/tot)
    return out[None].astype(np.float32)
def fonemi(t):
    p=IT.phonemize([t])[0].strip()
    for a,b in E2M: p=p.replace(a,b)
    return p.replace('^','').replace('-','')
def parla(t,voce,vel=1.0,fon=None):
    p=fon or fonemi(t); ids=[VOC[c] for c in p if c in VOC]; persi={c for c in p if c not in VOC}
    if persi: print('  fonemi ignoti',persi,p)
    x=S.run(None,{'input_ids':np.array([[0]+ids+[0]],np.int64),'style':stile(voce,len(ids)),'speed':np.array([vel],np.float32)})[0][0]; return x.astype(float)
def salva(p,x,sr=24000):
    import wave; w=wave.open(p,'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr); w.writeframes((np.clip(x/max(1,np.abs(x).max()),-1,1)*32767).astype(np.int16).tobytes()); w.close()
def bordi(x,s=.012): i=np.flatnonzero(np.abs(x)>s*np.abs(x).max()); return x[max(0,i[0]-600):i[-1]+1400]
def tono(x,sr=24000):   # intonazione media (Hz)
    out=[]
    for i in range(0,len(x)-1200,480):
        f=x[i:i+1200]*np.hanning(1200); e=(f**2).sum()
        if e<.02*1: continue
        a=np.correlate(f,f,'full')[1199:]; l0,l1=int(sr/420),int(sr/60); k=l0+int(np.argmax(a[l0:l1]))
        if a[k]>.45*a[0]: out.append(sr/k)
    return float(np.median(out)) if out else 0
if __name__=='__main__':
    import os; os.makedirs(B+'prove',exist_ok=True); T='Stanotte ci siamo visti cinque ore. Cinque! E ieri, ha già fatto gambe.'
    print(fonemi(T))
    for n,v in {'nicola':{'im_nicola':1},'sara':{'if_sara':1},'nic_onyx':{'im_nicola':.7,'am_onyx':.3},'nic_fenrir':{'im_nicola':.65,'am_fenrir':.35},'nic_george':{'im_nicola':.6,'bm_george':.4},'nic_puck':{'im_nicola':.65,'am_puck':.35},'sara_nicole':{'if_sara':.55,'af_nicole':.45},'sara_isabella':{'if_sara':.6,'bf_isabella':.4},'sara_bella':{'if_sara':.7,'af_bella':.3},'alex_es':{'em_alex':.5,'im_nicola':.5},'dora':{'ef_dora':.5,'if_sara':.5}}.items():
        x=bordi(parla(T,v)); salva(B+f'prove/{n}.wav',x); print('%-14s durata %.2f  tono %.0f Hz'%(n,len(x)/24000,tono(x)))
