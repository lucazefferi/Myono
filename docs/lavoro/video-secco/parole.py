# quando comincia ogni parola: si riconosce il parlato e si allinea al copione
import sys,json,re,difflib,unicodedata; sys.path.insert(0,'tts')
from ascolta import ascolta
J=json.load(open('voci/durate.json')); N=lambda s:re.sub(r'[^a-z0-9]','',unicodedata.normalize('NFD',s.lower()).encode('ascii','ignore').decode())
a,b=int(sys.argv[1]),int(sys.argv[2]); out={}
for n in list(J)[a::b]:
    W=[w for w in J[n]['testo'].split() if N(w)]; t,R,_=ascolta(f'voci/{n}.wav',True); r=[N(w[0]) for w in R]; q=[N(w) for w in W]; T=[None]*len(W)
    for op,i1,i2,j1,j2 in difflib.SequenceMatcher(None,q,r,autojunk=False).get_opcodes():
        if op=='equal' or (op=='replace' and i2-i1==j2-j1):
            for k in range(i2-i1): T[i1+k]=R[j1+k][1]
    D=J[n]['dur']; T[0]=0.0; car=[len(w)+1 for w in W]
    i=0
    while i<len(T):   # i buchi si riempiono in proporzione alle lettere
        if T[i] is None:
            j=i
            while j<len(T) and T[j] is None: j+=1
            t0=T[i-1]; t1=T[j] if j<len(T) else D; tot=sum(car[i-1:j]); c=car[i-1]
            for k in range(i,j): T[k]=t0+(t1-t0)*c/tot; c+=car[k]
            i=j
        i+=1
    out[n]=[round(float(x),2) for x in T]; print(n,'|',t,flush=True)
json.dump(out,open(f'voci/parole{a}.json','w'))
