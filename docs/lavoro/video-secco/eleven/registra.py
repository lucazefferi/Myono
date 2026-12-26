# legge i blocchi di regia.py con la voce di voce.json. OGNI LETTURA NUOVA COSTA CREDITI: quelle gia' pagate sono in grezzi/ e in prese.json.
# uso: registra.py A B ...   (seme e impostazioni sono quelli salvati; altri si passano con SEME=7 STABILITA=.45)
import sys,json,os; from concurrent.futures import ThreadPoolExecutor as TP; from el import di,speso; from regia import VO,VOCE,B,testo
K=sys.argv[1:] or sys.exit('quali blocchi? '+' '.join(B)); seme=int(os.environ.get('SEME',VOCE['seme'])); I=dict(VOCE['impostazioni']); I['stability']=float(os.environ.get('STABILITA',I['stability'])); p=speso()
def uno(k):
    try: f,T=di(VO,testo(k),modello=VOCE['modello'],seed=seme,tetto=3000,**I); return k,f,round(T['b'][-1],2)
    except Exception as e: return k,'errore '+str(e)[:200],0
R=list(TP(3).map(uno,K)); [print(*r) for r in R]; O=json.load(open('prese.json')) if os.path.exists('prese.json') else {}; O.update({f'{k}-{seme}':f for k,f,d in R if d}); json.dump(O,open('prese.json','w'),indent=0); print('crediti ora',speso()-p,'in tutto',speso())
