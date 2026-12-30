import json
D=json.load(open('voci/durate.json')); W=json.load(open('voci/parole.json'))
PRIMA=dict(h1=.05,h2=.16,s1=.30,a1=.40,a2=.28,a3=.30,b1=.42,b2=.28,b3=.36,b4=.34,m1=.36,c1=.42,c2=.30,f1=.42); CODA=1.7
t=0;T={}
for k in D: a=round(t+PRIMA[k],3); t=round(a+D[k]['dur'],3); T[k]=[a,t]
F=round(t+CODA,2); json.dump(dict(T=T,FINE=F,W={k:[round(T[k][0]+x,3) for x in W[k]] for k in D},P={k:D[k]['testo'].split() for k in D}),open('tempi.json','w'),ensure_ascii=False); print('FINE',F,T)
