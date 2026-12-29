# il piano dei tempi: cosa resta dell'originale, dove si allunga, dove entrano le frasi ridoppiate
import json
BT=60/138; H3=3.735; L1=H3+3.70+.15; FA=L1-.12; R0=5.99; R1=L1+2.08+.30-.09; KA=(R1-R0)/BT
P=[]   # (nuovo0, nuovo1, orig0, orig1, genere)
AUD=[('X',0,3.735),('A',R1-3.735)]; n=R1; P+=[(0,3.735,0,3.735,'o'),(3.735,FA,3.735,FA,'home'),(FA,R1+.065,26.535,28.29,'faccia')]
def orig(a,b): global n; AUD.append(('X',a,b)); n+=b-a
def pausa(c,k): global n; AUD.append(('I',c,k)); n+=k*BT
SH=[]; cur=R0
def pezzo(c,k,scena,rall): # suona fino a c, poi k battiti di sola musica; l'immagine rallenta da rall alla fine della scena
    global cur
    n0=n; orig(cur,c); v0=n0+(P[-1][1]-n0 if False else 0); a=P[-1]; o0=a[3] if a[4]=='o' and len(P)>3 else 6.055; m0=a[1]
    P.append((m0,m0+rall-o0,o0,rall,'o')); fine=n+k*BT+(scena-c); P.append((P[-1][1],fine,rall,scena,'o')); pausa(c,k); cur=c
pezzo(9.49,0,9.545,9.15); pezzo(15.10,.25/BT,15.235,14.55); pezzo(21.36,0,21.405,21.0)
# polpacci: frasi nuove
S3=n+(21.405-21.36); B0=n; P3=S3-.02; S4=P3+3.99+.22; P4=S4+.10-4.32; durB=P4+7.0+.47-B0; AUD.append(('B',durB)); n+=durB; TN=P4+5.76-.05; FB=B0+durB+(26.535-26.50)
P+=[(S3,P3+.24,21.405,21.66,'p3'),(P3+.24,P3+.88,21.66,22.10,'p3'),(P3+.88,P3+2.08,22.10,22.78,'p3'),(P3+2.08,P3+3.44,22.78,23.28,'p3'),(P3+3.44,S4,23.28,23.96,'p3'),(S4,P4+4.32+.80,23.97,24.70,'p4'),(P4+5.12,TN,24.70,25.02,'p4'),(TN,FB,25.02,26.52,'p4')]
cur=26.50+4*BT; P.append((FB,FB+.02,28.333,28.34,'o')); P[-1]=(FB,FB+.02,28.333,28.353,'o')
pezzo(32.71,0,32.76,32.35); pezzo(35.64,.15/BT,35.745,35.05); orig(cur,43.954); P.append((P[-1][1],n,P[-1][3],43.95,'o'))
FINE=n
if __name__=='__main__':
    for a in P: print('%.2f-%.2f  <- %.2f-%.2f %s x%.2f'%(*a,(a[3]-a[2])/max(1e-6,a[1]-a[0])))
    print('fine',round(FINE,2),'L1',round(L1,2),'R1',round(R1,2),'P3',round(P3,2),'P4 voce',round(P4+4.32,2),'TN',round(TN,2)); print(AUD)
