# il gancio nuovo, calmo come il resto dell'introduzione
s=open(__file__.replace('gancio.py','leggi.py')).read(); s=s[:s.index('if __name__')].replace('stability=.45','stability=.65'); exec(s)
f,T,c=di("[calm, informative, neutral explanation] Stai facendo le alzate laterali col trapezio. Per questo le spalle crescono poco.",'giulio-gancio'); print(os.path.basename(f),'durata',round(T['b'][-1],1),'crediti',c); tx=''.join(T['c']); p=tx.index(']')+1; import re; print([(m.group(),round(T['a'][p+m.start()],2)) for m in re.finditer(r'\S+',tx[p:])])
