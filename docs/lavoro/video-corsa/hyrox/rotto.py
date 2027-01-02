# secondo reel Hyrox, «corsa e pesi in giorni separati»: le scene sono quelle di reel.py, qui ci sono testo, tabelle e montaggio.   hyrox/rotto.py da a passo scala uscita [secondi,...]
import sys; _s=open('hyrox/reel.py').read(); _s=_s[:_s.index("# la lista finale (Davide)")].replace("hyrox/tempi.json","hyrox/tempi_r.json").replace("'bscdefghi'","'bcdefghi'"); exec(_s)
S_='abcdefghij'; TA=[T[k][0]-.28 for k in S_[1:]]; PASSA='bcdehij'      # dove l'immagine cambia davvero passa la riga bianca; altrove la corsa (o la slitta) continua
IN=dict(d=COLPO[1]-w('d',5)-.1)
PU=[('g','1 KM A RITMO GARA'),('h','50 AFFONDI O 30 BURPEES'),('i','1 KM, SENZA RECUPERO')]
def riga(f,z,x,y,n,a=1,c=BI): l=font(n).getlength(z)/K; testo(f,[(z,c)],x+l/2,y,n,a=a,bordo=8); return l
def scheda(f,k,t):      # la seduta in tre punti: c'e' tutta dall'inizio, ogni punto si accende quando la voce ci arriva, e resta per chi salva
    e=t-w('f',0)+.1
    if e<=0: return
    for n,(q,z) in enumerate(PU):
        u=mo((t-T[q][0]+.1)/.25); a=mo((e-n*.08)/.25); y=(480,562,672)[n]; c=CI if q!='h' else PK
        if u>0: pill(f,104,y,62,62,c,a*u)
        testo(f,[(str(n+1),BI)],104,y-2,44,a=a*(.6+.4*u),bordo=7); riga(f,z,156,y,46,a=a*(.55+.45*u))
        if n==1: riga(f,'A CORPO LIBERO',156,y+50,36,a=a*(.55+.45*u),c=CI)      # l'atleta disegnato ha il sacco: si dice che non serve
AP,CH=31,134      # la posa di apertura e la sua gemella piu' avanti nel disegno: da una all'altra il passo si richiude
def affo(i0,n,te,s):
    i=min(188,max(0,i0+n)); p=n*7.33*s; f=C.fondo(p*.3/(C.VEL*.22),500,te,1.25,(165,25,215)).astype(np.float32)
    for j in range(-1,8): pill(f,(j*190-p)%(190*8)-120,te+62,92,14,(150,60,170),.8)
    omb(f,500,te,250,True); spr(f,cv2.imread(f'hyrox/k_a2/{i:03d}.png',-1).astype(np.float32),615,677,500,te+4,s); return f
def scena(k,t):
    arena.ORA[0]=t
    COTTE[0]=mo((t-w('c',5))/.5)*(.85+.15*math.sin(t*9)) if k=='c' else .85+.15*math.sin(t*9) if k in 'eij' else max(0,1-mo((t-T['f'][0]+.25)/.4)) if k=='f' else 0
    if k=='a': f=affo(AP,round(t*30),1540,1.28)      # si apre con gli affondi (Davide), per non somigliare al primo reel
    elif k=='b': f=slitta(t)
    elif k=='j': arena.ORA[0]=t-FX; n=round((t-FX)*30); m=mo((t-FX+.6)/.6); f=affo(CH,n,1400+140*m,1.05+.23*m)      # si chiude come si apre: stessa posa, stesso pavimento, stessa inquadratura
    elif k=='d': f=WB['scena'](max(0,t+IN[k])).astype(np.float32)
    elif k=='h': f=affondi(t-T['h'][0]+.28)
    else: f=corsa(t,.9,1540,1.12)
    if k=='c':
        for i,(z,c,y) in enumerate((('CORRERE DA FRESCHI',CI,488),('NON È',BI,566),('CORRERE IN GARA',PK,646))): testo(f,[(z,c)],540,y,(64,44,70)[i],a=mo((t-w('c',(1,3,6)[i]))/.25),bordo=9)
    if k=='e': testo(f,[('COMPROMISED RUNNING',CI)],540,490,64,a=mo((t-T['e'][0]-.1)/.25),bordo=9); testo(f,[('CORRERE CON LE GAMBE GIÀ STANCHE',BI)],540,566,40,a=mo((t-T['e'][0]-.3)/.25),bordo=8)
    if k in 'fghij': scheda(f,k,t)
    if k=='j':
        e=t-w('j',2)+.1; u=1-mo((t-FX+.65)/.25)
        if e>0 and u>.02: s=el(e)*u; b=1+.02*math.sin(t*6); alone(f,540,1560,170,RO,.3*u); pill(f,540,1560,700*s*b,136*s*b,RO,u,BI); testo(f,[('BETA GRATUITA',BI)],540,1555,66,sc=max(.1,s*b),bordo=0); testo(f,[('LINK IN BIO',BI)],540,1672,56,a=mo((e-.3)/.2)*u,bordo=8)
    return f
CAP=dict(a='STAI *ROVINANDO*@2|IL TUO *HYROX*@3|SE ALLENI@2|*FORZA E CORSA*@3|IN GIORNI *SEPARATI*@3',b='SPINGERE LA ^SLITTA^@3|DA ^RIPOSATO^@2|È ^FACILE^@2',c='FARLO DOPO@2|*UN CHILOMETRO*@2|DI *CORSA*@2|È *UN ALTRO SPORT*@4',d='SPESSO NON TI MANCA@4|LA ^FORZA^@2',e='NON SAI *CORRERE*@3|DA *STANCO*@2',f='^UNA VOLTA^@2|A SETTIMANA@2',g='^UN CHILOMETRO^@2|A *RITMO GARA*@3',h='*50 AFFONDI*@2|O *30 BURPEES*@3',i='E *UN ALTRO* KM@4|^SENZA RECUPERO^@2',j='^SALVALO^@1|E *TAGGA*@2|IL TUO *COMPAGNO*@3|DI *HYROX*@2')
CA=[]
for k,s in CAP.items():
    i=0
    for q in s.split('|'): z,n=q.rsplit('@',1); CA.append([w(k,i),z,k]); i+=int(n)
    assert i==len(W[k]),(k,i,len(W[k]))
CA[0][0]=-1; FX=int(FI*30)//8*8/30
def passa(p,q,h): d=int(WW*(1-h)); f=np.ascontiguousarray(np.hstack([p[:,:d],q[:,d:]])); l=max(1,int(5*K)); f[:,max(0,d-l):d+l]=255; return f
def quadro_(t):
    arena.ORA[0]=t; n=sum(t>=q for q in TA); f=scena(S_[n],t)
    if n and S_[n] in PASSA and t<TA[n-1]+DU: f=passa(scena(S_[n-1],t),f,mo((t-TA[n-1])/DU))
    c0,s,k=next((c for c in reversed(CA) if c[0]-.06<=t),CA[0]); e=t-c0+.06; pa=[]; col=BI; p=''
    for ch in s+'|':
        if ch in '*^|':
            if p: pa.append((p,col))
            p=''; col=BI if col is not BI else PK if ch=='*' else CI
        else: p+=ch
    L=sum(font(104).getlength(p) for p,_ in pa)/K; testo(f,pa,540,345,min(104,104*930/L),a=cl(e*12+.2),sc=.86+.14*ez(e*7),bordo=11); logo(f,175,236,190)
    return np.clip(f,0,255).astype(np.uint8)
def quadro(t):
    f=quadro_(t); h=(t-FX+.3)/.3
    if h>0: h=mo(h); f=cv2.addWeighted(f,1-h,quadro_(t-FX),h,0)
    return f
if __name__=='__main__':
    if A==0: json.dump(dict(tagli=[T[k][0]-.28 for k in PASSA],colpi=[c-IN['d'] for c in COLPO if T['d'][0]<c-IN['d']<T['e'][0]-.3]),open('hyrox/colpi_r.json','w')); print(open('hyrox/colpi_r.json').read(),FI); sys.exit()
    if U.endswith('.png'): q=[quadro(float(t)) for t in AR[6].split(',')]; m=(len(q)+1)//2; q+=[q[-1]*0]*(2*m-len(q)); cv2.imwrite(U,np.vstack([np.hstack(q[:m]),np.hstack(q[m:])])); sys.exit()
    p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','bgr24','-s',f'{WW}x{HH}','-r','30','-i','-','-c:v','libx264','-preset','veryfast','-crf','12',U],stdin=subprocess.PIPE)
    for n in range(DA,A,PS): p.stdin.write(quadro(n/30).tobytes())
    p.stdin.close(); p.wait()
