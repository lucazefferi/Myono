import json
D=json.load(open('voci/durate.json')); W=json.load(open('voci/parole.json'))
PRIMA=dict(h1=.05,h2=.36,s1=.45,a1=.55,a2=.32,a3=.42,b1=.65,b2=.32,b3=.42,c1=.65,c2=.45,d1=.45,f1=.65,f2=.35); CODA=1.8
C=dict(h1='Stai facendo@2|le alzate laterali@3|*col trapezio*@2',h2='Per questo@2|*le spalle*@2|crescono *poco*@2',s1='*Seguici*@1|e le correggiamo@3|adesso@1',a1='Primo:@1|*lo slancio*@2',a2='Se dondoli@2|il peso è *troppo*@4',a3='Scendi di carico@3|e tieni *fermo il busto*@5',
b1='Secondo:@1|*le spalle*@2|verso le orecchie@3',b2='Così subentra@2|*il trapezio*@2|e toglie lavoro@3|*al deltoide*@2',b3='Tienile *basse*@2|e pensa@2|di allontanare@2|*i manubri*@2|dal corpo@2',c1='Terzo:@1|*le mani*@2|più in alto@3|dei gomiti@2',c2='Gomiti@1|*appena flessi*@2|e sali fino@3|*all’altezza delle spalle*@3',d1='Poi *scendi lento*@3|senza lasciarli cadere@3',
f1='Su *Myono*@2|le trovi@2|nella tua *scheda*@3|serie,@1|recuperi@1|ed *esecuzione*@2',f2='Siamo *in beta*@3|*link in bio*@3')
t=0;T={};P=[]
for k in D:
    a=round(t+PRIMA[k],3); b=round(a+D[k]['dur'],3); T[k]=[a,b]; t=b; i=0
    for q in C[k].split('|'): s,n=q.rsplit('@',1); P.append([round(a+W[k][i],3),s,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
P[0][0]=0; F=round(t+CODA,2); json.dump(dict(T=T,P=P,FINE=F,W={k:[round(T[k][0]+x,3) for x in W[k]] for k in D}),open('tempi.json','w'),ensure_ascii=False); print('FINE',F,{k:v[0] for k,v in T.items()})
