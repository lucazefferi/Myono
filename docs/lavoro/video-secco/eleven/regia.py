# le battute a blocchi: il parlato resta naturale. Ogni frase torna poi al suo posto nel film
VO='ovchBcE0QzMVMrtS8r4T'; import os; D=os.environ.get("DIR","[very deep low voice, quick punchy pace, confident] ")
B={
'A':[('01a',D+"Ti alleni da ANNI..."),('01b'," ma resti un secco di MERDA?"),('02'," Ecco i tre errori che ti impediscono di diventare ENORME."),('03'," [low, dry irony] Ma prima SEGUICI... o resterai un secco a VITA.")],
'B':[('04',D+"Errore uno: le mezze ripetizioni."),('05'," Un muscolo cresce di più quando lavora ALLUNGATO."),('06'," E nello squat, più scendi, più i glutei si allungano."),('07'," In uno studio, lo squat completo li ha fatti crescere il TRIPLO del mezzo squat."),('08'," Vale anche per petto, schiena e braccia.")],
'C':[('09',D+"Ma puoi fare ripetizioni perfette... e buttare via METÀ delle serie."),('10'," Errore due: il volume SPAZZATURA."),('11'," Se fai troppe serie per lo stesso muscolo nello stesso giorno, dopo una decina aggiungi quasi solo fatica."),('13a'," La soluzione? La MULTIFREQUENZA:"),('13b'," stesse serie, divise in due giorni. Così contano TUTTE.")],
'D':[('14',D+"Il terzo errore, però, non lo fai in palestra: lo fai a TAVOLA."),('15a'," Il muscolo cresce fino a due giorni dopo l'allenamento."),('15b'," Ma gli servono mattoni: le PROTEINE."),('16a'," Uno virgola sei grammi per chilo, ogni giorno."),('16b'," Pesi settanta chili? Centododici grammi.")],
'E':[('17a',D+"Se ti alleni da BESTIA e mangi da passerotto..."),('17b'," [low, deadpan] resti così."),('18'," [very deep low voice] Nel prossimo video: come far crescere il petto.")]}
testo=lambda k:''.join(t for _,t in B[k])
