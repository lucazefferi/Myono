# ossa.bin/json: le maglie delle ossa, levigate. mosse.bin/json: i movimenti campionati (ossa e muscoli)
import json,numpy as np,trimesh,fast_simplification as fs
from corpo import *
out='web/dati/'; import os; os.makedirs(out,exist_ok=True)
FACCE={'humerus':9000,'scapula':6200}
def maglia(g):
    i=m.geom_dataid[g]; va,vn,fa,fn=m.mesh_vertadr[i],m.mesh_vertnum[i],m.mesh_faceadr[i],m.mesh_facenum[i]
    t=trimesh.Trimesh(m.mesh_vert[va:va+vn].astype(float),m.mesh_face[fa:fa+fn],process=True); t.merge_vertices(merge_tex=True,merge_norm=True,digits_vertex=5); n=nome(m,O.mjOBJ_GEOM,g) or ''
    if len(t.faces)>20000:   # nella gabbia toracica c'e' il logo di chi ha fatto il modello: via
        lab=trimesh.graph.connected_component_labels(t.face_adjacency,node_count=len(t.faces)); c=np.bincount(lab); t=trimesh.Trimesh(t.vertices,t.faces[(c[lab]<10000)&(c[lab]>=90)],process=True); print('tolto il logo, restano',len(t.faces)); t=t.subdivide(); trimesh.smoothing.filter_taubin(t,lamb=.5,nu=.52,iterations=5)
    dito=any(k in n for k in ('mc','ph','thumb','lunate','scaph','pisif','triq','capit','trapez','hamate'))
    if dito and len(t.faces)>1100: v,f=fs.simplify(t.vertices.astype(np.float32),t.faces.astype(np.int32),target_count=1100); t=trimesh.Trimesh(v,f,process=True)
    elif len(t.faces)>30000: v,f=fs.simplify(t.vertices.astype(np.float32),t.faces.astype(np.int32),target_count=15000); t=trimesh.Trimesh(v,f,process=True)
    elif len(t.faces)<1700:
        k=1 if ('torso' in n or 'lumbar' in n or 'sacrum' in n or 'scapula' in n) else 2
        for _ in range(k): t=t.subdivide()
        trimesh.smoothing.filter_taubin(t,lamb=.5,nu=.52,iterations=14 if k==2 else 6)
    R=np.zeros(9); mujoco.mju_quat2Mat(R,m.geom_quat[g]); R=R.reshape(3,3); V=t.vertices@R.T+m.geom_pos[g]; N=t.vertex_normals@R.T
    return n,V,N,t.faces
def esporta_ossa():
    P=[];N=[];F=[];lista=[]; np_=nf=0
    for g in range(m.ngeom):
        if m.geom_type[g]!=7: continue
        n,v,nn,f=maglia(g); b=int(m.geom_bodyid[g]); lista.append(dict(n=n,b=b,corpo=nome(m,O.mjOBJ_BODY,b),v=np_,nv=len(v),f=nf,nf=len(f))); P.append(v);N.append(nn);F.append(f); np_+=len(v); nf+=len(f)
    # ombra propria (occlusione): quanta luce arriva a ogni vertice, con lo scheletro in piedi
    posa({}); W=[];WN=[];WF=[];k0=0
    for q,p,nn,f in zip(lista,P,N,F): R=d.xmat[q['b']].reshape(3,3); W.append(p@R.T+d.xpos[q['b']]); WN.append(nn@R.T); WF.append(f+k0); k0+=len(p)
    W=np.concatenate(W);WN=np.concatenate(WN);T=trimesh.Trimesh(W,np.concatenate(WF),process=False); from trimesh.ray.ray_pyembree import RayMeshIntersector; ray=RayMeshIntersector(T); rg=np.random.default_rng(1); NR=40; vis=np.zeros(len(W))
    for _ in range(NR):
        v=rg.normal(size=W.shape); v/=np.linalg.norm(v,axis=1)[:,None]; v=WN+v*.98; v/=np.linalg.norm(v,axis=1)[:,None]+1e-9; vis+=1-ray.intersects_any(W+WN*.0012,v)*1.0
    AO=(vis/NR).astype('<f4'); print('occlusione media %.2f'%AO.mean())
    P=np.concatenate(P).astype('<f4');N=np.concatenate(N).astype('<f4');F=np.concatenate(F).astype('<u4'); open(out+'ossa.bin','wb').write(P.tobytes()+N.tobytes()+AO.tobytes()+F.tobytes()); json.dump(dict(nv=np_,nf=nf,lista=lista),open(out+'ossa.json','w')); print('ossa',len(lista),'vertici',np_,'facce',nf)
# --- muscoli: nome, tendine, spostamento nel telaio dell'omero (mediale, posteriore) in metri
MUS=[('TRIlong',.0135,.006),('TRIlat',-.0145,.004),('TRImed',.002,-.004),('BIClong',-.008,-.004),('BICshort',.010,-.004),('BRA',.0,-.002),('BRD',-.006,0),('DELT1',0,0),('DELT2',-.004,0),('DELT3',0,.002),('CORB',0,0),('PECM1',0,0),('PECM2',0,0),('PECM3',0,0),('LAT1',0,0),('LAT2',0,0),('LAT3',0,0),('ANC',0,0),('FCR',0,0),('ECRL',0,0),('FCU',0,0),('ECU',0,0),('PT',0,0)]
NP=40
def liscia(p,n=NP):
    p=p[np.r_[True,np.linalg.norm(np.diff(p,axis=0),axis=1)>1e-4]]
    for _ in range(3): q=np.empty((2*len(p)-2+2,3)); q[0]=p[0]; q[-1]=p[-1]; q[1:-1:2]=.75*p[:-1]+.25*p[1:]; q[2:-1:2]=.25*p[:-1]+.75*p[1:]; p=q[np.r_[True,np.linalg.norm(np.diff(q,axis=0),axis=1)>1e-6]]
    s=np.r_[0,np.cumsum(np.linalg.norm(np.diff(p,axis=0),axis=1))]; u=np.linspace(0,s[-1],n); return np.stack([np.interp(u,s,p[:,k]) for k in range(3)],1)
posa({}); REST={}
for l,s in (('r',''),('l','_l')):
    R=d.xmat[B['humerus_'+l]].reshape(3,3).copy(); e=1 if l=='r' else -1; REST[l]=(R.T@np.array([e,0,0.]),R.T@np.array([0,1.,0]))
def campione(a,lati):
    posa(a); T=np.concatenate([d.xpos,d.xquat],1).astype('<f4').ravel(); M=[]; L=[]
    for l in lati:
        h=B['humerus_'+l]; R=d.xmat[h].reshape(3,3); med,post=R@REST[l][0],R@REST[l][1]; h0=d.xpos[h]; h1=d.xpos[B['ulna_'+l]]; ax=(h1-h0)/np.linalg.norm(h1-h0); LH=np.linalg.norm(h1-h0)
        for n,om,op in MUS:
            t=n+'_tendon'+('' if l=='r' else '_l'); v0=via(t)
            if n=='TRIlat': v0=np.r_[[v0[0]-ax*.062+post*.004-med*.002],v0]   # il capo laterale nasce in alto, dietro l'omero
            p=liscia(v0); s=np.linspace(0,1,NP); w=np.sin(np.pi*s)[:,None]**.8; p=p+w*(med*om+post*op); k=np.clip((p-h0)@ax,0,LH)[:,None]; fuori=p-(h0+ax*k); fuori/=np.linalg.norm(fuori,axis=1)[:,None]+1e-9
            M.append(np.concatenate([p,fuori],1).astype('<f4').ravel()); L.append(d.ten_length[TN[t]])
    return T,np.concatenate(M),L
PUGNO={}
for l in 'rl':
    for k in range(2,6): PUGNO.update({f'mcp{k}_flexion_{l}':1.35,f'pm{k}_flexion_{l}':1.5,f'md{k}_flexion_{l}':1.0})
PUGNO={k:v for k,v in PUGNO.items() if k in J}; PUGNO.update({k:v for k,v in {'md3_flexion':1.0,'pm4_flexion':1.5,'cmc_abduction':-.2,'cmc_flexion':-.4,'mp_flexion_r':-.5,'ip_flexion_r':-.8,'cmc_abduction_l':-.2,'cmc_flexion_l':-.4,'mp_flexion_l':-.5,'ip_flexion_l':-.8}.items() if k in J})
lerp=lambda a,b,u:a+(b-a)*u; ease=lambda u:u*u*(3-2*u)
def braccio(l,el,pl,ro,go,ps=0): return {f'shoulder_elv_{l}':el,f'elv_angle_{l}':pl,f'shoulder_rot_{l}':ro,f'elbow_flexion_{l}':go,f'pro_sup_{l}':ps}
RIPOSO=lambda l:braccio(l,.14,.2,.0,.18,.2)
def flex(u): a={**PUGNO}; [a.update(braccio(l,lerp(.14,1.62,ease(u)),lerp(.2,.12,u),lerp(0,-1.35,ease(u)),lerp(.18,2.02,ease(min(1,u*1.05))),lerp(.2,-1.2,u))) for l in 'rl']; return a
def giu(u): return {**PUGNO,**RIPOSO('l'),**braccio('r',.16,1.2,0,lerp(1.62,.05,u),1.3)}
def alza(u): e=ease(u); return {**PUGNO,**RIPOSO('l'),**braccio('r',lerp(.16,2.95,e),lerp(1.2,1.45,e),lerp(0,-.05,e),.05,lerp(1.3,.6,e))}   # a gomito steso: si allunga solo per la spalla
def sopra(u): return {**PUGNO,**RIPOSO('l'),**braccio('r',2.95,1.45,-.05,lerp(1.9,.05,u),.6)}
def punta(u):   # l'indice in su: preme il bottone da sotto
    a={**PUGNO,**RIPOSO('l'),**braccio('r',lerp(.592,1.069,u),lerp(1.244,1.323,u),lerp(-.278,-.186,u),lerp(1.933,1.723,u),1.5)}; a.update({'mcp2_flexion_r':.03,'pm2_flexion_r':.06,'md2_flexion_r':.04,'flexion_r':lerp(-.6,-.364,u)}); return a
MOSSE=[('flex',flex,48,'rl'),('punta',punta,40,'r'),('giu',giu,32,'r'),('alza',alza,48,'r'),('sopra',sopra,32,'r')]
def esporta_mosse():
    D=[];I=[];o=0
    for n,f,k,lati in MOSSE:
        A=[];MM=[];LL=[]
        for i in range(k): T,M,L=campione(f(i/(k-1)),lati); A.append(T);MM.append(M);LL.append(L)
        A=np.stack(A);MM=np.stack(MM); I.append(dict(n=n,k=k,lati=lati,oss=o,mus=o+A.size,lung=[[round(float(x),4) for x in r] for r in LL])); D+=[A.ravel(),MM.ravel()]; o+=A.size+MM.size
    open(out+'mosse.bin','wb').write(np.concatenate(D).astype('<f4').tobytes()); json.dump(dict(np=NP,muscoli=[q[0] for q in MUS],nbody=m.nbody,corpi=[nome(m,O.mjOBJ_BODY,i) for i in range(m.nbody)],mosse=I),open(out+'mosse.json','w')); return I
if __name__=='__main__':
    import sys
    if 'ossa' in sys.argv or len(sys.argv)==1: esporta_ossa()
    I=esporta_mosse(); g={q['n']:q for q in I}
    for a,b in (('giu',0),('giu',-1),('sopra',0),('sopra',-1)): L=g[a]['lung'][b]; print(a,b,'capo lungo %.1f cm  laterale %.1f  mediale %.1f'%(L[0]*100,L[1]*100,L[2]*100))
