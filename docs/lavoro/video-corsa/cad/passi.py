# i due passi del reel «164 o 180?»: ognuno ha il suo orologio, costante; il suono segue quello che si guarda
import json,numpy as np,math
J=json.load(open('cad/tempi2.json')); T,W,F=J['T'],J['W'],J['FINE']; g=lambda k:T[k][0]; w=lambda k,i:W[k][i]
A0=.35; uA=lambda t:A0+t*164/120
su=lambda u:math.ceil(u*2-1e-6)/2                       # il primo appoggio da qui in poi
tA=lambda u:(u-A0)*120/164
kB=tA(su(uA(w('b3',6)-1.02)))                           # comincia il 180, su un appoggio del 164, dentro il silenzio
uB=lambda t:uA(kB)+(t-kB)*180/120; tB=lambda u:kB+(u-uA(kB))*120/180
S1=w('b3',3)-.05,kB-.05                                # lo schermo si divide mentre dice «aumenta la cadenza»
S2=g('x1')-.50,g('x1')+.10                             # si richiude su chi sbaglia
S3=g('f2')-.42,g('f2')+.12                             # e passa a quello giusto
kA=tA(su(uA(S2[0]+.25))); kC=tB(su(uB(S3[0]+.25)))
def colpi():
    c=[];h=0
    while (t:=tA(su(A0)+h*.5))<kB-.01: c.append((t,0)); h+=1
    u=uA(kB)
    while (t:=tB(u))<kA-.28: c.append((t,1)); u+=.5
    u=uA(kA)
    while (t:=tA(u))<kC-.28: c.append((t,0)); u+=.5
    u=uB(kC)
    while (t:=tB(u))<F-.35: c.append((t,1)); u+=.5
    return c
