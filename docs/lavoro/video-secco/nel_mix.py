import sys,json,subprocess; sys.path.insert(0,'tts'); from ascolta import ascolta
T=json.load(open('web/dati/tempi.json'))['T']; a,b=int(sys.argv[1]),int(sys.argv[2])
for k in (sys.argv[3:] or list(T)[a::b]):
    x,y=T[k]; f=f'voci/_m{a}.wav'; subprocess.run(['ffmpeg','-v','error','-y','-ss',str(max(0,x-.08)),'-to',str(y+.12),'-i','finale16.wav',f],check=True); s,_,q=ascolta(f); print(k,'%.2f | %s'%(q,s),flush=True)
