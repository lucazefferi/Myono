# quando comincia ogni battuta, e ogni pezzo di scritta
import json,re
D=json.load(open('voci/durate.json')); W={}; [W.update(json.load(open(f'voci/parole{i}.json'))) for i in range(3)]
PRIMA={'01a':.05,'01b':-.06,'02':.36,'03':.32,'04':.42,'05':.24,'06':.16,'07':.24,'08':.26,'09':.46,'10':.30,'11':.34,'13a':.34,'13b':.06,'14':.42,'15a':.38,'15b':.10,'16a':.22,'16b':.14,'17a':.34,'17b':.16,'18':.62}; CODA=1.05
C={'01a':'TI ALLENI@2|DA *ANNI*@2','01b':'MA RESTI@2|UN *SECCO*@2|*DIMMERDA?*@2','02':'ECCO I@2|*TRE ERRORI*@2|CHE TI@2|IMPEDISCONO@1|DI DIVENTARE@2|*ENORME*@1','03':'MA PRIMA@2|DI ANDARE AVANTI@3|*SEGUICI*@1|O RESTERAI@2|UN *SECCO*@2|*A VITA*@2',
'04':'ERRORE *1*@2|LE *MEZZE RIPETIZIONI*@3','05':'UN MUSCOLO@2|CRESCE DI PIÙ@3|QUANDO LAVORA@2|*ALLUNGATO*@1','06':'E NELLO SQUAT@3|PIÙ *SCENDI*@2|PIÙ I GLUTEI@3|*SI ALLUNGANO*@2','07':'IN UNO STUDIO@3|LO SQUAT *COMPLETO*@3|LI HA FATTI@3|CRESCERE@1|*IL TRIPLO*@2|DEL *MEZZO SQUAT*@3','08':'VALE ANCHE@2|PER *PETTO*@2|*SCHIENA*@1|E *BRACCIA*@2',
'09':'MA PUOI FARE@3|RIPETIZIONI@1|*PERFETTE*@1|E BUTTARE VIA@3|*METÀ*@1|DELLE SERIE@2','10':'ERRORE *2*@2|IL *VOLUME SPAZZATURA*@3','11':'SE FAI@2|*TROPPE SERIE*@2|PER LO STESSO@3|MUSCOLO@1|NELLO STESSO GIORNO@3|DOPO *UNA DECINA*@3|AGGIUNGI@1|QUASI SOLO@2|*FATICA*@1',
'13a':'LA SOLUZIONE?@2|LA *MULTIFREQUENZA*@2','13b':'*STESSE SERIE*@2|DIVISE IN@2|*DUE GIORNI*@2|COSÌ CONTANO@2|*TUTTE*@1','14':'IL *TERZO* ERRORE@3|PERÒ@1|NON LO FAI@3|IN PALESTRA@2|LO FAI@2|*A TAVOLA*@2',
'15a':"IL MUSCOLO@2|CRESCE FINO A@3|*DUE GIORNI*@2|DOPO@1|L'ALLENAMENTO@1",'15b':'MA GLI SERVONO@3|*MATTONI:*@1|LE *PROTEINE*@2','16a':'*1,6 GRAMMI*@4|PER CHILO@2|*OGNI GIORNO*@2','16b':'PESI *70 CHILI?*@3|*112 GRAMMI*@2','17a':'SE TI ALLENI@3|*DA BESTIA*@2|E MANGI@2|*DA PASSEROTTO*@2','17b':'*RESTI COSÌ*@2','18':'NEL PROSSIMO VIDEO@3|COME FAR CRESCERE@3|*IL PETTO*@2'}
# l'invito viene dopo il primo errore, non prima (Davide, 26/12: «sposta seguici»): prima si da' qualcosa, poi si chiede
ORDINE=[k for k in D if k!='03']; ORDINE.insert(ORDINE.index('08')+1,'03')
t=0;T={};P=[]
for k in ORDINE:
    a=round(t+PRIMA[k],3); b=round(a+D[k]['dur'],3); T[k]=[a,b]; t=b; i=0
    for q in C[k].split('|'): s,n=q.rsplit('@',1); assert i<len(W[k]),(k,q); P.append([round(a+W[k][i],3),s,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
FINE=round(t+CODA,2); json.dump(dict(T=T,P=P,FINE=FINE,W={k:[round(T[k][0]+x,3) for x in W[k]] for k in ORDINE}),open('web/dati/tempi.json','w'),ensure_ascii=False); print('FINE',FINE,' '.join('%s:%.1f'%(k,v[0]) for k,v in T.items()))
