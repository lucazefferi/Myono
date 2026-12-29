# dalla lettura unica alle battute: si taglia solo nei silenzi veri, la voce non si tocca (passa-alto, compressione leggera, un guadagno unico)
import json,glob,wave,re,unicodedata,sys,numpy as np; sys.path.insert(0,'eleven'); from leggi import L
SR=48000; rd=lambda p:(lambda f:np.frombuffer(f.readframes(f.getnframes()),np.int16)/32768)(wave.open(p)); x0=rd('g48.wav'); x=rd('g48c.wav'); T=json.load(open(glob.glob('eleven/giulio-*.json')[0])); A=json.load(open('g-asr.json')); N=lambda s:re.sub(r'[^a-z0-9]','',unicodedata.normalize('NFD',s.lower()).encode('ascii','ignore').decode())
n=len(x0)//480; lv=20*np.log10(np.sqrt((x0[:n*480].reshape(n,480)**2).mean(1))+1e-6); rif=np.percentile(lv,90); q=np.r_[lv<rif-30,False]; S=[]; i=0
while i<n:
    j=i
    while q[j]: j+=1
    if j-i>=6: S.append((i/100,j/100))
    i=max(j,i+1)
tx=''.join(T['c']); p=tx.index(']')+1; ini=[]; PW=[]
for k,t in L:
    i=tx.index(t,p); p=i+len(t); a=T['a'][i]; c=[s for s in S if s[0]-.25<=a<=s[1]+.35]; s=max(c,key=lambda s:s[1]-s[0]) if c else None; ini.append((k,a,s)); w=[]
    for m in re.finditer(r'\S+',t):
        g=T['a'][i+m.start()]; z=[b for W_,b in A if N(W_)==N(m.group()) and abs(b-g)<.6]; w.append(min(z,key=lambda v:abs(v-g)) if z else g)
    PW.append(w)
D={};W={};Y={}
for z,(k,a,s) in enumerate(ini):
    on=s[1] if s else a; assert z==0 or s,(k,a); on=0.0 if z==0 else on; fi=ini[z+1][2][0] if z+1<len(ini) else len(x)/SR; i0=max(0,int((on-.05)*SR)); i1=min(len(x),int((fi+.08)*SR)); y=x[i0:i1].copy(); pad=int((.05-(on-i0/SR))*SR); y=np.r_[np.zeros(max(0,pad)),y]; y[:360]*=np.linspace(0,1,360); y[-1600:]*=np.linspace(1,0,1600); Y[k]=y
    v=[0.]+[max(.04,b-on) for b in PW[z][1:]]
    for g in range(1,len(v)): v[g]=max(v[g],v[g-1]+.05)
    W[k]=[round(b,3) for b in v]; D[k]=dict(testo=L[z][1],dur=round(fi-on+.05,3)); print(k,'inizio %.2f (lettere %.2f) fine %.2f dur %.2f'%(on,a,fi,D[k]['dur']),W[k])
al=np.concatenate(list(Y.values())); G=min(.15/np.sqrt(np.mean(al[np.abs(al)>.02]**2)),.98/np.abs(al).max())
for k,y in Y.items(): o=wave.open(f'voci/{k}.wav','wb'); o.setnchannels(1); o.setsampwidth(2); o.setframerate(SR); o.writeframes((y*G*32767).astype(np.int16).tobytes()); o.close()
json.dump(D,open('voci/durate.json','w'),ensure_ascii=False); json.dump(W,open('voci/parole.json','w')); print('totale',round(sum(v['dur'] for v in D.values()),1),'guadagno %.2f'%G)
