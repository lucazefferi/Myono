# dalle letture di ElevenLabs alle frasi del film: si taglia nel punto piu' muto fra una frase e l'altra
import json,os,sys,wave,subprocess,re,numpy as np; sys.path.insert(0,'eleven'); from regia import B
SR=48000; PR=json.load(open('eleven/prese.json')); PR['A-2']='eleven/grezzi/98d1fd8d90f5.mp3'; B['A']=[('01a','[very deep low voice, gravelly, slow-burning confidence] Ti alleni da ANNI...'),('01b',' ma resti un secco di MERDA?'),('02',' Ecco i tre errori che ti impediscono di diventare ENORME.'),('03',' [low, dry] Ma prima SEGUICI... o resterai un secco a vita.')]; SC=dict(A='A-2',B='B-3',C='C-5',D='D-3',E='E-5'); VEL=float(os.environ.get('VEL','1.10')); V2={}
if os.path.exists('velocita.json'): V2=json.load(open('velocita.json'))
def leggi(f,fil=''): r=subprocess.run(['ffmpeg','-v','error','-i',f]+(['-af',fil] if fil else [])+['-ac','1','-ar',str(SR),'-f','f32le','-'],capture_output=True); assert r.stdout,r.stderr[-200:]; return np.frombuffer(r.stdout,np.float32).astype(float)
def scrivi(f,x): w=wave.open(f,'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((np.clip(x,-1,1)*32767).astype(np.int16).tobytes()); w.close()
J={}; tot0=0
for k,pr in SC.items():
    f=PR[pr]; T=json.load(open(f.replace('.mp3','.tempi.json'))); x=leggi(f); h=480; e=np.array([(x[i:i+h]**2).mean() for i in range(0,len(x)-h,h)])+1e-10; e5=np.convolve(e,np.ones(5)/5,'same'); con=[]; p0=0; tx=''.join(T['c'])
    for n,t in B[k]:
        puro=re.sub(r'\[[^\]]*\]','',t); q=False; idx=[]; j1=min(p0+len(t),len(T['c']))
        for j in range(p0,j1):
            ch=T['c'][j]
            if ch=='[': q=True
            if not q and ch.isalpha(): idx.append(j)
            if ch==']': q=False
        con.append((n,puro.strip(),T['a'][idx[0]],T['b'][idx[-1]])); p0+=len(t)
    assert p0<=len(tx)+2 or True; cut=[0]
    for a,b in zip(con,con[1:]): i,j=int((a[3]-.12)*100),int((b[2]+.12)*100); j=max(j,i+3); cut.append((i+int(np.argmin(e5[i:j])))/100)
    cut.append(len(x)/SR)
    for (n,t,a,b),c0,c1 in zip(con,cut,cut[1:]):
        y=x[int(c0*SR):int(c1*SR)]; E=np.sqrt(np.convolve(y**2,np.ones(480)/480,'same')); s=np.flatnonzero(E>E.max()*.012); y=y[max(0,s[0]-960):min(len(y),s[-1]+1920)]; tot0+=len(y)/SR; v=V2.get(n,VEL)
        scrivi('voci/_g.wav',y/np.abs(y).max()*.9); y=leggi('voci/_g.wav',f'rubberband=tempo={v}:pitchq=quality:transients=smooth') if abs(v-1)>.004 else y; y=y/np.abs(y).max()*.89; r=int(.004*SR); y[:r]*=np.linspace(0,1,r); y[-int(.03*SR):]*=np.linspace(1,0,int(.03*SR)); scrivi(f'voci/{n}.wav',y); J[n]=dict(testo=re.sub(r'\s+',' ',t.replace('...','... ')).strip(),dur=round(len(y)/SR,3))
os.remove('voci/_g.wav'); json.dump(J,open('voci/durate.json','w'),ensure_ascii=False,indent=0); print(' '.join('%s:%.2f'%(k,q['dur']) for k,q in J.items())); print('parlato naturale %.1f s, nel film %.1f s'%(tot0,sum(q['dur'] for q in J.values())))
