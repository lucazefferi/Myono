# la voce provvisoria (gratuita): un file per battuta, e i tempi delle parole
import sys,wave,json,numpy as np; sys.path.insert(0,'tts')
from parla import parla
SR=24000; V={'im_nicola':.72,'am_onyx':.28}
B=[('01a','Ti alleni da anni...',1.04),('01b','ma resti un secco di merda?',1.0),('02','Ecco i tre errori, che ti impediscono di diventare enorme.',1.12),('03','Ma prima séguici, o resterai un secco, a vita.',1.08),
('04','Errore uno: le mezze ripetizioni.',1.10),('05','Un muscolo cresce di più, quando lavora allungato.',1.13),('06','E nello squat, più scendi, più i glùtei si allùngano.',1.10),('07','In uno studio, lo squat completo li ha fatti crescere il triplo, del mezzo squat.',1.14),('08','Vale anche per petto, schiena, e braccia.',1.08),
('09','Ma puoi fare ripetizioni perfette... e buttare via metà delle serie.',1.13),('10','Errore due: il volume spazzatura.',1.08),('11','Se fai troppe serie per lo stesso muscolo, nello stesso giorno, dopo una decina, aggiungi quasi solo fatica.',1.14),
('13a','La soluzione? La multifrequenza:',1.08),('13b','stesse serie, divise in due giorni. Così contano tutte.',1.12),('14','Il terzo errore, però, non lo fai in palestra: lo fai a tàvola.',1.12),
('15a','Il muscolo cresce, fino a due giorni dopo l\'allenamento.',1.13),('15b','Ma gli servono mattoni: le proteine.',1.10),('16a','Uno vìrgola sei grammi per chilo, ogni giorno.',1.12),('16b','Pesi settanta chili? Centododici grammi.',1.12),('17a','Se ti alleni da bestia, e mangi da passerotto...',1.10),('17b','resti così.',.98),('18','Nel prossimo video: come far crescere il petto.',1.12)]
J={}
for n,t,v in B:
    x=parla(t,V,v*1.11); e=np.sqrt(np.convolve(x**2,np.ones(240)/240,'same')); k=np.flatnonzero(e>e.max()*.02); a,b=max(0,k[0]-240),min(len(x),k[-1]+720); x=x[a:b]; x=x/np.abs(x).max()*.89; x[-240:]*=np.linspace(1,0,240)
    w=wave.open(f'voci/{n}.wav','wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x*32767).astype(np.int16).tobytes()); w.close(); J[n]=dict(testo=t,dur=round(len(x)/SR,3))
json.dump(J,open('voci/durate.json','w'),ensure_ascii=False,indent=0); print(' '.join('%s:%.2f'%(k,q['dur']) for k,q in J.items())); print('totale parlato %.1f s'%sum(q['dur'] for q in J.values()))
