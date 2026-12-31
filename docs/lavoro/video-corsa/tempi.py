import json
D=json.load(open('voci/durate.json')); W=json.load(open('voci/parole.json')); D.pop('b4',None)   # niente frase sui 180 passi (Davide, 31/12): il conteggio ci arriva gia'
PRIMA=dict(h1=.05,s1=.24,a1=.28,a2=.34,a3=.45,x1=1.06,b1=.26,b2=.12,b3=.14,c1=.75,c2=.18,f1=.28,f2=.30); CODA=1.1
t=0;T={}
for k in D: a=round(t+PRIMA[k],3); t=round(a+D[k]['dur'],3); T[k]=[a,t]
F=round(t+CODA,2); json.dump(dict(T=T,FINE=F,W={k:[round(T[k][0]+x,3) for x in W[k]] for k in D},P={k:D[k]['testo'].split() for k in D}),open('tempi.json','w'),ensure_ascii=False); print('FINE',F,T)
