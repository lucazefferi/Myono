# tutti i muscoli del corpo e i movimenti della seconda versione -> web/dati/mosse.bin/json
import json,sys,numpy as np
from corpo import *
from scipy.optimize import minimize,brentq
from scipy.spatial.transform import Rotation as Ro
NP=32; iq=m.jnt_qposadr[J['root']]
BR=[('TRIlong',.0135,.006),('TRIlat',-.0145,.004),('TRImed',.002,-.004),('BIClong',-.008,-.004),('BICshort',.010,-.004),('BRA',.0,-.002),('BRD',-.006,0),('DELT1',0,0),('DELT2',-.004,0),('DELT3',0,.002),('PECM1',0,0),('PECM2',0,0),('PECM3',0,0),('LAT1',0,0),('LAT2',0,0),('LAT3',0,0),('FCR',0,0),('ECRL',0,0),('FCU',0,0),('ECU',0,0),('PT',0,0)]
COSCIA=['vaslat','vasmed','vasint','recfem','bflh','bfsh','semiten','semimem','sart','grac','addlong','addbrev','addmagDist','addmagIsch','addmagMid','tfl']; TIBIA=['gasmed','gaslat','soleus','tibant','perlong','edl']; GLUTEI=['glmax1','glmax2','glmax3','glmed1','glmed2','glmed3']
TRONCO=['rect_abd']+[f'EO{k}' for k in range(1,7)]; SCHIENA=[f'IL_R{k}' for k in (5,6,7,8,9,10,11,12)]+[f'LTpT_T{k}' for k in (3,5,7,9,11)]; TRAP=['TRAP1','TRAP2','TRAP3']
NOMI=[q[0] for q in BR]+TRAP+GLUTEI+COSCIA+TIBIA+TRONCO+SCHIENA
def liscia(p,n=NP):
    p=p[np.r_[True,np.linalg.norm(np.diff(p,axis=0),axis=1)>1e-4]]
    if len(p)>2:
        for _ in range(3): q=np.empty((2*len(p),3)); q[0]=p[0]; q[-1]=p[-1]; q[1:-1:2]=.75*p[:-1]+.25*p[1:]; q[2:-1:2]=.25*p[:-1]+.75*p[1:]; p=q[np.r_[True,np.linalg.norm(np.diff(q,axis=0),axis=1)>1e-6]]
    s=np.r_[0,np.cumsum(np.linalg.norm(np.diff(p,axis=0),axis=1))]; u=np.linspace(0,s[-1],n); return np.stack([np.interp(u,s,p[:,k]) for k in range(3)],1)
def metti(a):
    a=dict(a); r=a.pop('_radice',None); q=posa(a).qpos.copy()
    if r is not None: q[iq:iq+3]=r[0]; q[iq+3:iq+7]=r[1]; d.qpos[:]=q; mujoco.mj_kinematics(m,d); mujoco.mj_comPos(m,d); mujoco.mj_tendon(m,d)
X=lambda b:d.xpos[B[b]].copy(); RM=lambda b:d.xmat[B[b]].reshape(3,3).copy()
posa({}); LOC={}
for l,e in (('r',1),('l',-1)):
    R=RM('humerus_'+l); LOC['om'+l]=(R.T@np.array([e,0,0.]),R.T@np.array([0,1.,0]))
    sp=via('DELT3_tendon'+('' if l=='r' else '_l')); ac=via('DELT2_tendon'+('' if l=='r' else '_l')); vic=lambda p:p[0] if abs(p[0][2])>abs(p[-1][2]) else p[-1]; T_=RM('torso'); H=RM('head'); SC_=RM('scapula_'+l); xs=lambda b,p,R:R.T@(np.array(p)-X(b))
    LOC['tr'+l]=[(('head',xs('head',(-.025-e*.018,.262,1.612),H)),('torso',xs('torso',(-.025-e*.055,.262,1.530),T_)),('scapula_'+l,xs('scapula_'+l,vic(ac)+np.array([0,.004,.010]),SC_))),(('torso',xs('torso',(-.025-e*.006,.292,1.515),T_)),('scapula_'+l,xs('scapula_'+l,(vic(ac)+vic(sp))/2+np.array([0,.012,.006]),SC_))),(('torso',xs('torso',(-.025-e*.006,.296,1.36),T_)),('scapula_'+l,xs('scapula_'+l,vic(sp)+np.array([0,.012,.0]),SC_)))]
def percorsi():
    out=[];L=[]
    ax=lambda p,a,b:(lambda u,n:a+np.clip((p-a)@u,0,n)[:,None]*u)((b-a)/np.linalg.norm(b-a),np.linalg.norm(b-a)); norma=lambda v:v/(np.linalg.norm(v,axis=1)[:,None]+1e-9); bac,testa=X('pelvis'),X('neck'); indietro=RM('torso')@LT; s=np.linspace(0,1,NP); w=np.sin(np.pi*s)[:,None]**.8
    for l in 'rl':
        su='' if l=='r' else '_l'; R=RM('humerus_'+l); med,post=R@LOC['om'+l][0],R@LOC['om'+l][1]; h0,h1=X('humerus_'+l),X('ulna_'+l); ua=(h1-h0)/np.linalg.norm(h1-h0); f0,k0,c0=X('femur_'+l),X('tibia_'+l),X('talus_'+l)
        for n,om,op in BR:
            p=via(n+'_tendon'+su)
            if n=='TRIlat': p=np.r_[[p[0]-ua*.062+post*.004-med*.002],p]
            p=liscia(p)+w*(med*om+post*op); f=norma(p-(ax(p,bac,testa) if n[:3] in('PEC','LAT') else ax(p,h0,h1))); out.append((p,f)); L.append(d.ten_length[TN[n+'_tendon'+su]])
        for q in LOC['tr'+l]: p=liscia(np.array([X(b)+RM(b)@v for b,v in q])); p=p+w*(indietro*.012+np.array([0,0,.004])); out.append((p,norma(norma(p-ax(p,bac,testa))+indietro*.9))); L.append(np.linalg.norm(np.diff(p,axis=0),axis=1).sum())
        for n in GLUTEI+COSCIA+TIBIA:
            t=f'{n}_{l}_tendon'; p=liscia(via(t)); f=norma(p-f0) if n in GLUTEI else norma(p-ax(p,f0,k0)) if n in COSCIA else norma(p-ax(p,k0,c0)); out.append((p,f)); L.append(d.ten_length[TN[t]])
        for n in TRONCO+SCHIENA:
            t=f'{n}_{l}_tendon'; p=liscia(via(t)); f=norma(p-ax(p,bac,testa)) if n in TRONCO else np.repeat(indietro[None],NP,0); out.append((p,f)); L.append(d.ten_length[TN[t]])
    return np.concatenate([np.concatenate(q,1).ravel() for q in out]).astype('<f4'),L
posa({}); LT=RM('torso').T@np.array([0,1.,0])
from esporta import PUGNO,braccio,lerp,ease
# --- il bilanciere sulle spalle: dove sta rispetto al torace, e le mani che lo tengono
BARRA=np.array([-.025,.312,1.492]); BL=RM('torso').T@(BARRA-X('torso'))
def fb(x,l):   # presa larga, gomiti bassi e poco dietro la schiena
    e=1 if l=='r' else -1; posa({**PUGNO,**braccio(l,*x[:5]),f'flexion_{l}':x[5]}); q=X('3proxph_'+l); t=BARRA+np.array([-e*.50,-.012,-.004]); go=X('ulna_'+l); return 60*((q-t)**2*np.array([.25,1,1])).sum()+6*max(0,go[1]-.335)**1+1.0*max(0,go[2]-1.27)+.01*(x[5]**2)
PRESA={}
for l in 'rl':
    best=None
    for s0 in ([.7,-.6,-1.4,2.1,.5,0],[.9,-.5,-1.5,2.0,0,0],[.8,-.2,-1.5,1.9,.5,0],[1.0,-.8,-1.5,2.0,-.5,0]):
        r=minimize(fb,s0,args=(l,),method='L-BFGS-B',bounds=[(.2,1.8),(-1.6,1.2),(-1.75,1.2),(1.2,2.35),(-1.5,1.5),(-.7,.7)]); best=r if best is None or r.fun<best.fun else best
    PRESA.update({**braccio(l,*best.x[:5]),f'flexion_{l}':best.x[5]}); print('presa',l,np.round(best.x,2).tolist(),'errore %.4f'%best.fun)
posa({}); PIEDE=X('calcn_r'); r0=Q0[iq:iq+3].copy()
def gambe(gin,cav,tr,abd=.20):
    a={}; [a.update({f'hip_flexion_{l}':tr+gin-cav,f'knee_angle_{l}':gin,f'ankle_angle_{l}':cav,f'hip_adduction_{l}':-abd,f'hip_rotation_{l}':-.12}) for l in 'rl']; return a
def accosciata(gin,barra=True):
    cav=.56*np.sin(min(1,gin/2.1)*np.pi/2)
    def prova(tr):
        a={**PUGNO,**(PRESA if barra else {}),**gambe(gin,cav,tr)}; posa(a); p=X('calcn_r'); R=Ro.from_euler('x',tr).as_matrix(); r=PIEDE-R@(p-r0); r[0]=r0[0]; q=Ro.from_euler('x',tr).as_quat(); return a,(r,np.r_[q[3],q[:3]]),r+R@(BARRA-r0)
    f=lambda tr:prova(tr)[2][1]-(PIEDE[1]-.085); tr=0.0 if gin<.02 else brentq(f,-.1,1.3); a,rad,_=prova(tr); a['_radice']=rad; return a,tr
def flex(u): a={**PUGNO}; [a.update(braccio(l,lerp(.14,1.62,ease(u)),lerp(.2,.12,u),lerp(0,-1.35,ease(u)),lerp(.18,2.02,ease(min(1,u*1.05))),lerp(.2,-1.2,u))) for l in 'rl']; a.update(gambe(0,0,0,.10)); return a
def punta(u):
    a={**PUGNO,**braccio('l',.14,.2,.0,.18,.2),**braccio('r',lerp(.592,1.069,u),lerp(1.244,1.323,u),lerp(-.278,-.186,u),lerp(1.933,1.723,u),1.5)}; a.update({'mcp2_flexion_r':.03,'pm2_flexion_r':.06,'md2_flexion_r':.04,'flexion_r':lerp(-.6,-.364,u)}); a.update(gambe(0,0,0,.10)); return a
squat=lambda u:accosciata(2.42*u)[0]
due=lambda *x:{k:v for l in 'rl' for k,v in braccio(l,*x).items()}
croci=lambda u:{**PUGNO,**due(1.42,lerp(-.42,1.30,ease(u)),lerp(-.55,.1,u),lerp(.45,.30,u),.8),**gambe(0,0,0,.10)}
tirata=lambda u:{**PUGNO,**due(lerp(2.72,.95,ease(u)),lerp(.35,.15,u),lerp(-.35,-1.30,ease(u)),lerp(.18,2.20,ease(u)),.6),**gambe(0,0,0,.10)}
nuca=lambda u:{**PUGNO,**due(2.95,1.45,-.05,lerp(1.95,.08,u),.6),**gambe(0,0,0,.10)}
tavola=lambda u:{**PUGNO,**due(lerp(.42,.50,u),1.15,.25,1.50,.4),**gambe(0,0,0,.10)}
MOSSE=[('flex',flex,40),('punta',punta,24),('squat',squat,56),('croci',croci,24),('tirata',tirata,24),('nuca',nuca,24),('tavola',tavola,3)]
if __name__=='__main__':
    out='web/dati/'; D=[];I=[];o=0
    for n,f,k in MOSSE:
        A=[];MM=[];LL=[]
        for i in range(k): metti(f(i/(k-1))); A.append(np.concatenate([d.xpos,d.xquat],1).astype('<f4').ravel()); p,L=percorsi(); MM.append(p); LL.append(L)
        A=np.stack(A);MM=np.stack(MM); I.append(dict(n=n,k=k,lati='rl',oss=o,mus=o+A.size,lung=[[round(float(x),4) for x in r] for r in LL])); D+=[A.ravel(),MM.ravel()]; o+=A.size+MM.size
    for g in (0,90,140): a,t=accosciata(np.radians(g)); print('ginocchio',g,'busto in avanti %.0f gradi'%np.degrees(t))
    posa({}); piede=dict(z=float(min(d.geom_xpos[g][2] for g in range(m.ngeom) if m.geom_bodyid[g] in (B['calcn_r'],B['toes_r']))))
    open(out+'mosse.bin','wb').write(np.concatenate(D).astype('<f4').tobytes()); json.dump(dict(np=NP,muscoli=NOMI,nbody=m.nbody,corpi=[nome(m,O.mjOBJ_BODY,i) for i in range(m.nbody)],mosse=I,barra=[float(x) for x in BL],ginocchio=2.42),open(out+'mosse.json','w')); print(len(NOMI),'muscoli per lato, dati %.1f MB'%(sum(x.size for x in D)*4/1e6),piede)
