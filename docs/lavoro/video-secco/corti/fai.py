# costruisce i reel corti riusando le scene, la musica e gli effetti di «Secco». uso: python3 fai.py a b
import json,os,re,shutil,sys
S='../'; P={}; [P.update(json.load(open(f'{S}voci/parole{i}.json'))) for i in range(3)]; D=json.load(open(S+'voci/durate.json')); G=json.load(open('voci/tagli.json'))
def frase(k): return dict(f=f'voci/{k}.wav',dur=G[k]['dur'],w=G[k]['parole']) if k in G else dict(f=S+f'voci/{k}.wav',dur=D[k]['dur'],w=P[k])
SEG='*SEGUICI*@1|O RESTERAI@2|UN *SECCO*@2|*A VITA*@2'
REEL={
'a':dict(ord=[('04','04b',.05),('05','05',.46),('06','06',.16),('07','07',.24),('08','08',.24),('03','03b',.34)],
  C={'04':'*LE MEZZE RIPETIZIONI*@3','05':'UN MUSCOLO@2|CRESCE DI PIÙ@3|QUANDO LAVORA@2|*ALLUNGATO*@1','06':'AD ESEMPIO@2|NELLO SQUAT@2|PIÙ *SCENDI*@2|PIÙ I GLUTEI@3|*SI ALLUNGANO*@2','07':'IN UNO STUDIO@3|LO SQUAT *COMPLETO*@3|LI HA FATTI@3|CRESCERE@1|*IL TRIPLO*@2|DEL *MEZZO SQUAT*@3','08':'VALE ANCHE@2|PER *PETTO*@2|*SCHIENA*@1|E *BRACCIA*@2','03':SEG}),
'b':dict(ord=[('09','09',.02),('10','10b',.24),('11','11',.34),('13a','13a',.32),('13b','13b',.06),('03','03b',.44)],
  C={'09':'PUOI FARE@2|RIPETIZIONI@1|*PERFETTE*@1|E BUTTARE VIA@3|*METÀ*@1|DELLE SERIE@2','10':'IL *VOLUME SPAZZATURA*@3','11':'SE FAI@2|*TROPPE SERIE*@2|PER LO STESSO@3|MUSCOLO@1|NELLO STESSO GIORNO@3|DOPO *UNA DECINA*@3|AGGIUNGI@1|QUASI SOLO@2|*FATICA*@1','13a':'LA SOLUZIONE?@2|LA *MULTIFREQUENZA*@2','13b':'*STESSE SERIE*@2|DIVISE IN@2|*DUE GIORNI*@2|COSÌ CONTANO@2|*TUTTE*@1','03':SEG})}
def c(s,a,b,n=1): assert s.count(a)==n,(s.count(a),a[:80]); return s.replace(a,b)
film=open(S+'web/film.js').read(); mus=open(S+'musica.py').read(); suo=open(S+'suono.py').read()
CART="""function cartello(s){ if(s>-.02) dentro(520,1330,clamp(molla(s+.02,2.2,8),0,1.06),0,()=>{ pillola(0,0,760,340,'rgba(10,5,24,.90)',56,['rgba(255,47,156,.8)',5]); if(logo){ const l=430; ctx.drawImage(logo,-l/2,-92-l*logo.height/logo.width/2,l,l*logo.height/logo.width); } pillola(0,70,664,136,MAG,68,['#fff',6]); testo('Segui @myono_app',0,75,65,'#fff','center',900,0); }); }
"""
for r,q in REEL.items():
    if r not in sys.argv[1:]: continue
    os.makedirs(f'{r}/web/dati',exist_ok=True); os.makedirs(f'{r}/voci',exist_ok=True); t=0;TT={};PP=[];WW={}
    for k,v,pr in q['ord']:
        f=frase(v); a=round(t+pr,3); b=round(a+f['dur'],3); TT[k]=[a,b]; t=b; WW[k]=[round(a+x,3) for x in f['w']]; shutil.copy(f['f'],f'{r}/voci/{k}.wav'); i=0
        for z in q['C'][k].split('|'): s,n=z.rsplit('@',1); PP.append([round(a+f['w'][i],3),s,k]); i+=int(n)
        assert i==len(f['w']),(k,i,len(f['w']))
    FINE=round(t+1.45,2); json.dump(dict(T=TT,P=PP,FINE=FINE,W=WW),open(f'{r}/web/dati/tempi.json','w'),ensure_ascii=False); print(r,'FINE',FINE,'fotogrammi',round(FINE*30),{k:v[0] for k,v in TT.items()})
    for n in ('anatomia.js','mondo.js','node_modules','font','logo-c.png','servi.mjs','gira.mjs','film.html'):
        if not os.path.lexists(f'{r}/web/{n}'): os.symlink(os.path.abspath(S+'web/'+n),f'{r}/web/{n}')
    for n in ('ossa.bin','ossa.json','mosse.bin','mosse.json'):
        if not os.path.lexists(f'{r}/web/dati/{n}'): os.symlink(os.path.abspath(S+'web/dati/'+n),f'{r}/web/dati/{n}')
    # --- scene
    s=film; s=c(s,"s=w('03',5), giu=s+.26, oss=w('03',6);","s=w('03',0), giu=s+.26, oss=w('03',1);"); s=c(s,"ragnatele(t,w('03',9)-.05); }","ragnatele(t,w('03',4)-.05); cartello(t-T['03'][1]-.10); }"); s=c(s,"// --- 3. seguici",CART+"// --- 3. seguici"); s=c(s,"clamp((T['18'][1]-.30-t)/.25)","clamp((T['03'][1]+.10-t)/.20)")
    i=s.index(" SCENE=[['gancio'"); j=s.index(".sort((a,b)=>a[1]-b[1]);",i)
    if r=='a':
        s=c(s,"br=w('08',6), z=T['09'][0]-.14;","br=w('08',6);"); a_=s.index("if(t<mz+.25) capitolo('1'"); b_=s.index("fonte('Kubo",a_); s=s[:a_]+s[b_:]; i=s.index(" SCENE=[['gancio'"); j=s.index(".sort((a,b)=>a[1]-b[1]);",i); s=s[:i]+" SCENE=[['squat',0,s4],['tutto',g('08')-.14,s5],['segui',g('03')-.16,s3]]"+s[j:]
        s=c(s,"27,24.5,v),0,lerp(215,165,clamp(u*1.4)))","27,24.5,v),0,lerp(lerp(215,165,clamp(u*1.4)),400,1-eio((t-mz+.10)/.35)))"); s=c(s,"scritte(t); marchio(t);","if(t>T['05'][0]-.10) scritte(t); titolo(t); marchio(t);")
        s=c(s,"let SCENE=[]; export const scene","""// il gancio: la voce dice «le mezze ripetizioni», la scritta finisce la frase
function titolo(t){ const z=T['05'][0]-.10; if(t>=z) return; const f=clamp((z-t)/.12), r=(s,y,px,c,t0)=>{ const u=t-t0; if(u<0) return; ctx.save(); ctx.globalAlpha=f; dentro(540,y,lerp(.72,1,clamp(molla(u,2.4,10),0,1.08)),0,()=>testo(s,0,0,px,c)); ctx.restore(); }; r('LE MEZZE',352,118,'#fff',-.10); r('RIPETIZIONI',482,126,'#ff5a7a',.14); r('TI TENGONO SECCO',596,78,ORO,w('04',2)+.40); }
let SCENE=[]; export const scene""")
    else:
        s=s[:i]+" SCENE=[['bidone',0,s6],['serie',g('11')-.14,s8],['segui',g('03')-.16,s3]]"+s[j:]; s=c(s,"me=w('09',7), sp=w('10',3)","me=w('09',7), sp=w('10',1)"); s=c(s,"con=w('13b',8), z=T['14'][0]-.16;","con=w('13b',8), z=T['03'][0]-.16;"); s=c(s,"function s6(t){ const a=T['09'][0]-.312,","function s6(t){ const a=-.72,")
    open(f'{r}/web/film.js','w').write(s)
    # --- musica
    i=mus.index("g=lambda k:T[k][0]; X=dict("); j=mus.index("x=B+TAMB*.92"); corpo={'a':"g=lambda k:T[k][0]; X=dict(tut=g('08')-.14,seg=g('03')-.16,car=T['03'][1]+.08)\npieno(.0,g('05')-.10,.95); scienza(g('05')-.10,X['tut'],.95,bpm=116); pieno(X['tut'],X['seg'],.70,camp=False)\n",'b':"g=lambda k:T[k][0]; X=dict(ser=g('11')-.14,mul=g('13a')-.05,seg=g('03')-.16,car=T['03'][1]+.08)\npieno(.0,X['ser'],.85); pieno(X['ser'],X['mul'],.66,camp=False); scienza(X['mul'],X['seg'],1.0,bpm=124,acc=((56,60,63,68),(51,58,63,67),(53,60,65,68),(49,56,61,65)))\n"}[r]+"scienza(X['seg'],W['03'][4]-.05,.75,bpm=118); pieno(X['car'],F+.1,.9)\n"
    open(f'{r}/musica.py','w').write(mus[:i]+corpo+mus[j:])
    # --- effetti
    H=suo.index("# 1 il gancio"); K=suo.index("# la voce\n"); SZ={m.group(1):m.start() for m in re.finditer(r'^# (\d+)\b',suo,re.M)}; fin=sorted(list(SZ.values())+[K]); sez=lambda n:suo[SZ[n]:next(x for x in fin if x>SZ[n])]
    s3=sez('3'); s3=c(s3,"s=w('03',5)+.26","s=w('03',0)+.26"); s3=c(s3,"o=w('03',9)-.05","o=w('03',4)-.05"); s3+="en_=T['03'][1]+.10; metti('segui',camp('plop-1',0,.3,1.1),en_,-16); metti('ding',camp('ding-1'),en_+.06,-19,dura=.9,fo=.4)\n"
    if r=='a': e="# il gancio\nmetti('IMPATTO',camp('impatto-2'),.0,-10,fo=.5,dura=1.2); metti('SBAGLIATO',no(),w('04',2)+.38,-17); metti('titolo',camp('mazza-1'),w('04',2)+.40,-15)\n"+sez('4')+sez('5')
    else: e=c(c(sez('6'),"sp=w('10',3)","sp=w('10',1)"),"a=g('09')-.312","a=-.72")+sez('8')
    h=suo[:H].replace("Z=['effetti/']","Z=['../../effetti/']"); open(f'{r}/suono.py','w').write(h+e+s3+suo[K:])
    shutil.copy(S+'anteprima.sh',f'{r}/anteprima.sh'); m=open(S+'mix.sh').read(); open(f'{r}/mix.sh','w').write(m); os.chmod(f'{r}/mix.sh',0o755)
