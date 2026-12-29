# una lettura intera con Marcello (ElevenLabs): la chiave la mette il proxy, qui non c'e'. La stessa richiesta non si ripaga
import json,os,subprocess,hashlib,base64,sys
Q=os.path.dirname(os.path.abspath(__file__))+'/'; REGIA="[epic cinematic narrator, deep powerful voice, serious, determined] "
L=[('h3',"Ecco i tre ERRORI sulle gambe."),('l1',"Il terzo lo sbagliano TUTTI.")]
def di(testo,nome):
    corpo={'text':testo,'model_id':'eleven_v4','language_code':'it','voice_settings':dict(stability=.45,similarity_boost=.8,speed=1.0),'seed':5}; h=hashlib.md5(json.dumps(corpo,sort_keys=True).encode()).hexdigest()[:10]; f=Q+f'{nome}-{h}.mp3'; t=Q+f'{nome}-{h}.json'
    if os.path.exists(f): return f,json.load(open(t)),0
    json.dump(corpo,open('/tmp/req-f.json','w')); r=subprocess.run(['curl','-sS','-m','90','-D','/tmp/h-f.txt','-o','/tmp/resp-f.json','-w','%{http_code}','-H','Content-Type: application/json','-X','POST','--data-binary','@/tmp/req-f.json','https://api.elevenlabs.io/v1/text-to-speech/ts9siqBZkKbGEMralWeB/with-timestamps?output_format=mp3_44100_128'],capture_output=True,text=True)
    if r.stdout.strip()!='200': raise SystemExit('errore '+r.stdout+' '+open('/tmp/resp-f.json').read()[:300])
    d=json.load(open('/tmp/resp-f.json')); open(f,'wb').write(base64.b64decode(d['audio_base64'])); a=d['alignment']; T=dict(c=a['characters'],a=a['character_start_times_seconds'],b=a['character_end_times_seconds']); json.dump(T,open(t,'w'),ensure_ascii=False); hd={l.split(':',1)[0].lower():l.split(':',1)[1].strip() for l in open('/tmp/h-f.txt') if ':' in l}; return f,T,int(float(hd.get('character-cost') or 0))
if __name__=='__main__': f,T,c=di(REGIA+"Se pieghi il ginocchio, il muscolo gemello del polpaccio si ACCORCIA. In piedi, cresce il DODICI per cento in più.",'marcello-p34'); print(os.path.basename(f),'durata',round(T['b'][-1],1),'crediti',c)
