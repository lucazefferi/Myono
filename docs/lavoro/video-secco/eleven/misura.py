import json,subprocess,sys,os,numpy as np,parselmouth; from concurrent.futures import ProcessPoolExecutor as PP
C={v['voice_id']:v for v in json.load(open('scelte.json'))}
def m(i):
    try:
        r=subprocess.run(['ffmpeg','-v','error','-i',f'assaggi/{i}.mp3','-t','14','-ac','1','-ar','16000','-f','f32le','-'],capture_output=True).stdout; x=np.frombuffer(r,np.float32).astype(float)
        if len(x)<16000: return i,None
        s=parselmouth.Sound(x,16000); p=s.to_pitch_ac(time_step=.01,pitch_floor=50,pitch_ceiling=350).selected_array['frequency']; p=p[p>0]; med=np.median(p); st=12*np.log2(np.percentile(p,95)/np.percentile(p,5)); X=np.abs(np.fft.rfft(x*np.hanning(len(x))))**2; f=np.fft.rfftfreq(len(x),1/16000); cal=10*np.log10(X[(f>70)&(f<300)].sum()/X[(f>300)&(f<4000)].sum()); return i,(med,st,cal,len(x)/16000)
    except Exception as e: return i,None
if __name__=='__main__':
    with PP(3) as p: R=[(i,q) for i,q in p.map(m,list(C)) if q]
    R.sort(key=lambda r:r[1][0]); print(len(R),'misurate: altezza media (Hz), escursione (semitoni), corpo dei bassi (dB)')
    for i,(a,b,c,d) in R[:26]: v=C[i]; print('%s %5.0f Hz %5.1f st %5.1f dB | %-42s| %-11s| %s | usi %s'%(i,a,b,c,v['name'][:42],v.get('age'),v.get('use_case'),v.get('usage_character_count_1y')))
    json.dump({i:list(map(float,q)) for i,q in R},open('misure.json','w'))
