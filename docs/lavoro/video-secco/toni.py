import json,numpy as np,glob,os
from scipy.io import wavfile; from scipy.signal import butter,sosfiltfilt
T=json.load(open('web/dati/tempi.json'))['T']
def f0(x,sr):
    n=int(.045*sr); h=int(.012*sr); out=[]; e=np.array([np.sqrt((x[i:i+n]**2).mean()) for i in range(0,len(x)-n,h)]); th=e.max()*.12
    for j,i in enumerate(range(0,len(x)-n,h)):
        if e[j]<th: continue
        s=x[i:i+n]*np.hanning(n); r=np.fft.irfft(np.abs(np.fft.rfft(s,4*n))**2)[:n]; r/=r[0]+1e-12; wa=np.fft.irfft(np.abs(np.fft.rfft(np.hanning(n),4*n))**2)[:n]; r=r/(wa/wa[0]+1e-3); a,b=int(sr/260),int(sr/52); k=a+np.argmax(r[a:b]); 
        if r[k]>.45: out.append(sr/k)
    return np.array(out if out else [np.nan])
R=[]
for k in T:
    f=[p for p in (f'voci/{k}.wav',) if os.path.exists(p)]
    if not f: print(k,'manca'); continue
    sr,x=wavfile.read(f[0]); x=x.astype(float); x=x.mean(1) if x.ndim>1 else x; x/=32768 if abs(x).max()>2 else 1
    y=sosfiltfilt(butter(4,[300,3400],'band',fs=sr,output='sos'),x); w=int(.4*sr); q=np.array([np.sqrt((y[i:i+w]**2).mean()) for i in range(0,max(1,len(y)-w),int(.1*sr))]); l=20*np.log10(np.sqrt(np.mean(np.sort(q)[len(q)//3:]**2))+1e-9); p=f0(x,sr)
    ini=20*np.log10(np.sqrt((x[:int(.006*sr)]**2).mean())+1e-9); fin=20*np.log10(np.sqrt((x[-int(.006*sr):]**2).mean())+1e-9); R.append((k,len(x)/sr,np.median(p),np.percentile(p,85),l,ini,fin))
for r in R: print('%-4s %4.1fs  tono mediano %3.0f Hz (alto %3.0f)  volume %5.1f dB  attacco %5.0f  coda %5.0f'%r)
a=np.array([r[2] for r in R if r[2]==r[2]]); l=np.array([r[4] for r in R]); print('tono: media %.0f, da %.0f a %.0f Hz | volume: da %.1f a %.1f dB'%(a.mean(),a.min(),a.max(),l.min(),l.max()))
