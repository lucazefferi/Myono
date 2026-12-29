# una lettura intera con Marcello (ElevenLabs): la chiave la mette il proxy, qui non c'e'. La stessa richiesta non si ripaga
import json,os,subprocess,hashlib,base64,sys
Q=os.path.dirname(os.path.abspath(__file__))+'/'; REGIA="[serious, authoritative, determined] "; VOCE,CHI='wNIMZNAVa95a3UpgwWJr','giulio'   # la prima lettura era con Marcello: lettura-d10a21c9b7
L=[('h1',"Se fai le alzate laterali COSÌ,"),('h2',"le tue spalle non cresceranno MAI."),('s1',"Seguici, e le correggiamo ADESSO."),
('a1',"Primo: lo SLANCIO."),('a2',"Se dondoli, il peso è TROPPO."),('a3',"Scendi di carico, e tieni FERMO il busto."),
('b1',"Secondo: le spalle verso le ORECCHIE."),('b2',"Così entra il TRAPEZIO."),('b3',"Tienile BASSE, e allontana i manubri dal corpo."),
('c1',"Terzo: le mani più in alto dei GOMITI."),('c2',"Gomiti appena flessi, e sali fino all'altezza delle SPALLE."),('d1',"Poi scendi LENTO, senza lasciarli cadere."),
('f1',"Su Miòno le trovi nella tua SCHEDA: serie, recuperi ed esecuzione."),('f2',"Siamo in BETA: link in bio.")]
def di(testo,nome):
    corpo={'text':testo,'model_id':'eleven_v4','language_code':'it','voice_settings':dict(stability=.45,similarity_boost=.8,speed=1.0),'seed':5}; h=hashlib.md5(json.dumps([VOCE,corpo],sort_keys=True).encode()).hexdigest()[:10]; f=Q+f'{nome}-{h}.mp3'; t=Q+f'{nome}-{h}.json'
    if os.path.exists(f): return f,json.load(open(t)),0
    json.dump(corpo,open('/tmp/rb.json','w')); r=subprocess.run(['curl','-sS','-m','90','-D','/tmp/hb.txt','-o','/tmp/sb.json','-w','%{http_code}','-H','Content-Type: application/json','-X','POST','--data-binary','@/tmp/rb.json','https://api.elevenlabs.io/v1/text-to-speech/'+VOCE+'/with-timestamps?output_format=mp3_44100_128'],capture_output=True,text=True)
    if r.stdout.strip()!='200': raise SystemExit('errore '+r.stdout+' '+open('/tmp/sb.json').read()[:300])
    d=json.load(open('/tmp/sb.json')); open(f,'wb').write(base64.b64decode(d['audio_base64'])); a=d['alignment']; T=dict(c=a['characters'],a=a['character_start_times_seconds'],b=a['character_end_times_seconds']); json.dump(T,open(t,'w'),ensure_ascii=False); hd={l.split(':',1)[0].lower():l.split(':',1)[1].strip() for l in open('/tmp/hb.txt') if ':' in l}; return f,T,int(float(hd.get('character-cost') or 0))
if __name__=='__main__': f,T,c=di(REGIA+"Tienile BASSE, e pensa di allontanare i manubri dal corpo.",'giulio-b3'); print(os.path.basename(f),'durata',round(T['b'][-1],1),'crediti',c)
