import sys,json; from concurrent.futures import ThreadPoolExecutor as TP; from el import di,speso; from regia import VO,B,testo
seme=int(sys.argv[1]); st=float(sys.argv[2]); K=sys.argv[3:] or list(B); p=speso()
def uno(k):
    try: f,T=di(VO,testo(k),seed=seme,tetto=3000,stability=st,similarity_boost=.85,speed=1.12); return k,f,round(T['b'][-1],2)
    except Exception as e: return k,'errore '+str(e)[:200],0
R=list(TP(3).map(uno,K)); [print(*r) for r in R]; O=json.load(open('prese.json')) if __import__('os').path.exists('prese.json') else {}; O.update({f'{k}-{seme}':f for k,f,d in R if d}); json.dump(O,open('prese.json','w'),indent=0); print('crediti ora',speso()-p,'in tutto',speso())
