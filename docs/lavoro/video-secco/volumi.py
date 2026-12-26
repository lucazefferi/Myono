import json,numpy as np
from scipy.io import wavfile; from scipy.signal import butter,sosfiltfilt
T=json.load(open('web/dati/tempi.json'))['T']; sr,x=wavfile.read('finale16.wav'); x=x.astype(float)/32768; x=x.mean(1) if x.ndim>1 else x
y=sosfiltfilt(butter(4,[300,3400],'band',fs=sr,output='sos'),x); w=int(.3*sr); R={}
for k,(a,b) in T.items():
    s=y[int(a*sr):int(b*sr)]; q=np.array([np.sqrt((s[i:i+w]**2).mean()) for i in range(0,max(1,len(s)-w),int(.05*sr))]); R[k]=20*np.log10(np.sqrt(np.mean(np.sort(q)[len(q)//3:]**2)))
print(' '.join('%s %.1f'%q for q in R.items())); v=np.array(list(R.values())); print('nel mix: media %.1f, da %.1f a %.1f dB, scarto %.1f'%(v.mean(),v.min(),v.max(),v.std()))
