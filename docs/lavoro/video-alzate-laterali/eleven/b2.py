# solo la frase sul trapezio
s=open(__file__.replace('b2.py','leggi.py')).read(); exec(s[:s.index('if __name__')])
f,T,c=di(REGIA+"Così subentra il trapezio, e toglie lavoro al deltoide.",'giulio-b2'); print(os.path.basename(f),'durata',round(T['b'][-1],1),'crediti',c); tx=''.join(T['c']); p=tx.index(']')+1; import re; print([(m.group(),round(T['a'][p+m.start()],2)) for m in re.finditer(r'\S+',tx[p:])])
