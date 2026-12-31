# una lettura intera con Giulio (ElevenLabs): la chiave la mette il proxy, qui non c'e'. La stessa richiesta non si ripaga
import json,os,subprocess,hashlib,base64,tempfile
Q=os.path.dirname(os.path.abspath(__file__))+'/'; REGIA="[warm, encouraging, friendly coach] "; VOCE='wNIMZNAVa95a3UpgwWJr'
L=[["h1", "Ti spiego perché ti fanno male le ginocchia dopo la corsa."], ["s1", "Spesso è per questi tre errori."], ["a1", "Uno: l'overstriding, cioè il passo troppo lungo."], ["a2", "Il piede cade lontano dal corpo, e il ginocchio frena."], ["a3", "Accorcia il passo e appoggia sotto al baricentro, così freni meno, e il ginocchio lavora meglio."], ["x1", "Mandalo al tuo amico che ha sempre male alle ginocchia."], ["b1", "Due: cadenza bassa."], ["b2", "Il piede resta più tempo a terra, e il ginocchio si carica di più."], ["b3", "Alla stessa velocità, aumenta la cadenza: passi più corti, contatto più breve, meno carico."], ["c1", "Tre: troppi chilometri, di colpo."], ["c2", "Massimo dieci per cento in più della corsa più lunga negli ultimi trenta giorni."], ["f1", "Miòno ti avvisa quando stai esagerando."], ["f2", "Commenta beta per avere l'app."]]   # tutto il testo, letto in una volta sola con tono propositivo (Davide, 31/12)
def di(testo,nome):
    corpo={'text':testo,'model_id':'eleven_v4','language_code':'it','voice_settings':dict(stability=.65,similarity_boost=.8,speed=1.0),'seed':5}; h=hashlib.md5(json.dumps([VOCE,corpo],sort_keys=True).encode()).hexdigest()[:10]; f=Q+f'{nome}-{h}.mp3'; t=Q+f'{nome}-{h}.json'
    if os.path.exists(f): return f,json.load(open(t)),0
    p=tempfile.mkdtemp()+'/'; json.dump(corpo,open(p+'q','w')); r=subprocess.run(['curl','-sS','-m','100','-D',p+'h','-o',p+'r','-w','%{http_code}','-H','Content-Type: application/json','-X','POST','--data-binary','@'+p+'q','https://api.elevenlabs.io/v1/text-to-speech/'+VOCE+'/with-timestamps?output_format=mp3_44100_128'],capture_output=True,text=True)
    if r.stdout.strip()!='200': raise SystemExit('errore '+r.stdout+' '+open(p+'r').read()[:300])
    d=json.load(open(p+'r')); open(f,'wb').write(base64.b64decode(d['audio_base64'])); a=d['alignment']; T=dict(c=a['characters'],a=a['character_start_times_seconds'],b=a['character_end_times_seconds']); json.dump(T,open(t,'w'),ensure_ascii=False); hd={l.split(':',1)[0].lower():l.split(':',1)[1].strip() for l in open(p+'h') if ':' in l}; return f,T,int(float(hd.get('character-cost') or 0))
RIFATTE={'c2':"Incrementa la distanza al massimo del dieci per cento ogni trenta giorni."}   # frasi ridoppiate da sole
TONO={}      # una regia diversa solo per alcune frasi
if __name__=='__main__':
    f,T,c=di(REGIA+' '.join(t for _,t in L),'propositiva-intera'); s=''.join(T['c']); print(os.path.basename(f),'durata',round(T['b'][-1],1),'crediti',c); i=0
    for k,t in L: j=s.index(t,i); print(k,round(T['a'][j],2),round(T['b'][j+len(t)-1],2),t); i=j+len(t)
