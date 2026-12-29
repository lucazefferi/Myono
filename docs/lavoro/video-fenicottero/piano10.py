# eventi e scritte nel tempo nuovo, per il disegno a 1080p
import json
from piano7 import *
A=[];t=0
for a in AUD:
    d=a[2]-a[1] if a[0]=='X' else a[2]*BT if a[0]=='I' else a[1]
    if a[0]=='X': A.append((a[1],a[2],t))
    t+=d
def N(o): return next(n0+(o-a) for a,b,n0 in A if a-1e-6<=o<=b+1e-6)
def V(o): return next(a[0]+(o-a[2])*(a[1]-a[0])/(a[3]-a[2]) for a in P[3:] if a[4]=='o' and a[2]-1e-6<=o<a[3])
import piano7_lento as _L
_B=[];_t=0
for a in _L.AUD:
    if a[0]=='X': _B.append((a[1],a[2],_t))
    _t+=a[2]-a[1] if a[0]=='X' else a[2]*BT if a[0]=='I' else a[1]
def D(t): o=next(a+(t-n0) for a,b,n0 in _B if n0-.02<=t<=n0+(b-a)+.02 and a>28); return N(o)   # un istante della versione lenta, nel tempo nuovo
E=dict(fem=R1+.065,squat=V(7.6),curl=V(9.55),seg=V(458/30-.017),polp=V(534/30-.017),nosed=V(613/30-.017),gem=S3,calf=S4,quad=FB,ext=D(39.671),leg=D(40.03),sc=D(40.89),eal=D(44.19),cr=D(44.91),trucco=D(47.92),colpo=D(50.55),fine=D(47.92)+(1175/30-35.746),
 q1=N(6.075),acc1=N(6.56),q2a=N(7.575),no=N(8.79),q3a=N(9.67)-.125,al=N(11.745),nu=N(13.46),p1a=N(17.775),cu=N(19.525),no2=N(20.37),P3=P3,P4=P4,TN=TN,FINE=FINE)
c=lambda o,s:[round(N(o),3),s]
C=[]   # [inizio, scritta, fine, modo]: modo 1 = c'e' gia' nel fotogramma, la si ripassa solo quando e' piena
def riga(L,fine,modo=0):
    for i,(q,s) in enumerate(L): C.append([round(q,3),s,round(fine,3),modo])
orig0=lambda n:n/30-.16
riga([(0,'SEMBRI UN'),(orig0(26),'*FENICOTTERO*')],1.5,1); riga([(orig0(52),'EPPURE TI SPACCHI'),(orig0(83),'DI *PALESTRA?*')],3.66,1)
riga([(H3,'ECCO I'),(H3+.70,'*TRE ERRORI*'),(H3+1.58,'CHE NON FANNO'),(H3+2.38,'*CRESCERE*'),(H3+2.80,'LE TUE *GAMBE*')],FA-.02); riga([(L1,'IL *TERZO*'),(L1+.80,'LO *SBAGLIANO*'),(L1+1.68,'*TUTTI*')],R1-.07)
riga([c(6.075,'UNO:'),c(6.64,'I *FEMORALI*')],E['squat']-.06); riga([c(7.675,'LO *SQUAT* DA SOLO'),c(8.84,'NON *BASTA*')],E['curl']-.06); riga([c(9.665,'FAI *LEG CURL*'),c(10.64,'*DA SEDUTO*')],N(11.425)-.10); riga([c(11.425,'LÌ IL *FEMORALE*'),c(12.41,'LAVORA *ALLUNGATO*'),c(13.51,'PIÙ *14 PER CENTO*')],E['seg']-.06)
riga([c(15.375,'*SEGUICI*'),c(16.04,'E GLI CRESCE'),c(16.81,'ANCHE IL *RESTO*')],N(17.72),1)
riga([c(17.895,'DUE:'),c(18.54,'I *POLPACCI*')],N(19.565)-.10); riga([c(19.565,'FALLI *IN PIEDI*'),c(20.44,'NON DA SEDUTO')],S3-.05)
riga([(S3+.0299,'SE PIEGHI'),(P3+.70,'IL *GINOCCHIO*'),(P3+1.50,'IL *MUSCOLO GEMELLO*'),(P3+2.54,'DEL *POLPACCIO*'),(P3+3.26,'*SI ACCORCIA*')],S4-.02); riga([(S4+.0299,'IN PIEDI'),(P4+5.10,'CRESCE'),(P4+5.58,'IL *12 PER CENTO*'),(P4+6.54,'*IN PIÙ*')],FB-.02)
riga([(D(37.94),'TRE:'),(D(38.39),'IL *QUADRICIPITE*')],E['ext']-.06); riga([(D(39.76),'ALLA *LEG EXTENSION*'),(D(40.98),'INCLINA LO *SCHIENALE*'),(D(43.17),'IL RETTO FEMORALE'),(D(44.18),'*SI ALLUNGA*'),(D(44.92),'E CRESCE *DI PIÙ*')],E['trucco']-.06); riga([(D(48.05),'IL *TRUCCO?*'),(D(48.82),'MUSCOLO *ALLUNGATO*'),(D(50.02),'MUSCOLO CHE *CRESCE*')],E['fine']-.06)
riga([c(orig0(1184),'LA *SCHEDA GAMBE*'),c(orig0(1209),'TE LA SCRIVE'),c(orig0(1229),'*MYONO*')],N(1240/30),1)
json.dump(dict(E=E,C=C),open('../tre/web/piano.json','w'),ensure_ascii=False,indent=0)
if __name__=='__main__': print({k:round(v,2) for k,v in E.items()}); print(len(C),'scritte')
