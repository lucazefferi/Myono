# el.py: chiama ElevenLabs (la chiave la mette il proxy, qui non c'e'). Audio + tempi di ogni lettera. Tiene il conto dei crediti in spesa/
import json,os,subprocess,hashlib,time,base64,glob
Q=os.path.dirname(os.path.abspath(__file__))+'/'; os.makedirs(Q+'grezzi',exist_ok=True); os.makedirs(Q+'spesa',exist_ok=True)
def speso(): return sum(json.load(open(f))['costo'] for f in glob.glob(Q+'spesa/*.json'))
def di(voce,testo,modello='eleven_v4',seed=None,tetto=9000,**imp):
    """-> (mp3, tempi) ; tempi = {'c':[lettere],'a':[inizio],'b':[fine]}. La stessa richiesta non si ripaga."""
    corpo={'text':testo,'model_id':modello,'language_code':'it'}
    if imp: corpo['voice_settings']=imp
    if seed is not None: corpo['seed']=seed
    h=hashlib.md5(json.dumps([voce,corpo],sort_keys=True).encode()).hexdigest()[:12]; f=Q+f'grezzi/{h}.mp3'; tj=Q+f'grezzi/{h}.tempi.json'
    if os.path.exists(f) and os.path.exists(tj): return f,json.load(open(tj))
    if speso()>tetto: raise RuntimeError('tetto di crediti raggiunto')
    p=Q+f'grezzi/{h}.req.json'; o=Q+f'grezzi/{h}.resp.json'; json.dump(corpo,open(p,'w')); m=''
    for giro in range(4):
        r=subprocess.run(['curl','-sS','-m','60','-D',o+'.hdr','-o',o,'-w','%{http_code}','-H','Content-Type: application/json','-X','POST','--data-binary','@'+p,f'https://api.elevenlabs.io/v1/text-to-speech/{voce}/with-timestamps?output_format=mp3_44100_128'],capture_output=True,text=True); c=r.stdout.strip()
        if c=='200':
            d=json.load(open(o)); open(f,'wb').write(base64.b64decode(d['audio_base64'])); al=d.get('alignment') or {}; T={'c':al.get('characters',[]),'a':al.get('character_start_times_seconds',[]),'b':al.get('character_end_times_seconds',[])}; json.dump(T,open(tj,'w'),ensure_ascii=False)
            hd={l.split(':',1)[0].lower():l.split(':',1)[1].strip() for l in open(o+'.hdr') if ':' in l}; json.dump({'voce':voce,'testo':testo,'costo':int(float(hd.get('character-cost') or 0))},open(Q+f'spesa/{h}.json','w'),ensure_ascii=False); os.remove(o); os.remove(o+'.hdr'); return f,T
        m=(open(o).read()[:400] if os.path.exists(o) else '')+r.stderr
        if c in('429','500','502','503','000',''): time.sleep(2*(giro+1)); continue
        break
    raise RuntimeError(f'{c} {m}')
if __name__=='__main__':
    import sys
    f,T=di(sys.argv[1],sys.argv[2],stability=.35,similarity_boost=.75); print(f,'spesi in tutto',speso()); print(''.join(T['c'])); print([ (c,round(a,2),round(b,2)) for c,a,b in zip(T['c'],T['a'],T['b'])][-24:])
