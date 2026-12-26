import sys,json,glob,subprocess,numpy as np,parselmouth; sys.path.insert(0,'../tts'); from ascolta import ascolta
def onda(f,sr=16000): return np.frombuffer(subprocess.run(['ffmpeg','-v','error','-i',f,'-ac','1','-ar',str(sr),'-f','f32le','-'],capture_output=True).stdout,np.float32).astype(float)
def tono(x,sr=16000): p=parselmouth.Sound(x,sr).to_pitch_ac(time_step=.01,pitch_floor=50,pitch_ceiling=400).selected_array['frequency']; p=p[p>0]; return (np.median(p),12*np.log2(np.percentile(p,95)/np.percentile(p,5))) if len(p)>8 else (0,0)
for f in sys.argv[1:]:
    x=onda(f); t,W,q=ascolta(f,True); m,s=tono(x); print(f.split('/')[-1],'altezza %.0f Hz, escursione %.1f semitoni, sicurezza %.2f'%(m,s,q)); print('   ',t); 
    fr=[]; cur=[]
    for w,a,b,_ in W:
        cur.append((w,a,b))
        if w[-1:] in '.?!': fr.append(cur); cur=[]
    if cur: fr.append(cur)
    for c in fr: a,b=c[0][1],c[-1][2]; y=x[int(a*16000):int(b*16000)]; m,s=tono(y); print('    %5.2f-%5.2f  %3.0f Hz  %4.1f st  %5.1f dB  %.1f parole/s | %s'%(a,b,m,s,10*np.log10(np.mean(y**2)+1e-9),len(c)/max(.1,b-a),' '.join(q[0] for q in c)))
