# solo l'introduzione, calma: niente maiuscole (sono quelle che calcano le parole) e piu' stabilita'
s=open(__file__.replace('intro.py','leggi.py')).read(); s=s[:s.index('if __name__')].replace('stability=.45','stability=.65'); exec(s)
f,T,c=di("[calm, informative, neutral explanation] Se fai le alzate laterali così, le tue spalle non cresceranno mai. Seguici, e le correggiamo adesso.",'giulio-intro'); print(os.path.basename(f),'durata',round(T['b'][-1],1),'crediti',c)
