import sys,json,numpy as np
from corpo_intero import *
from quad import percorsi
rad=lambda z,ro=(0,0,0,1):(np.r_[r0[0],r0[1],z],np.r_[ro[3],ro[:3]])
def seduta(h,g,th,cav=.05,brac=(-.05,.20,0,.38,.3)):
    a={**PUGNO,**due(*brac)}; [a.update({f'hip_flexion_{l}':h,f'knee_angle_{l}':g,f'ankle_angle_{l}':cav,f'hip_adduction_{l}':-.07,f'hip_rotation_{l}':0}) for l in 'rl']; ro=Ro.from_euler('x',-th).as_quat(); a['_radice']=(np.r_[r0[0],r0[1],r0[2]-.36],np.r_[ro[3],ro[:3]]); metti(a); p=(X('femur_r')+X('femur_l'))/2; a['_radice']=(a['_radice'][0]+np.array([-.025,.115,.585])-p,a['_radice'][1]); return a
schiena=lambda u:seduta(lerp(1.55,.72,ease(u)),1.35,lerp(.02,.85,ease(u)))
esten=lambda u:seduta(.72,lerp(1.35,.12,ease(u)),.85)
curl2=lambda u:seduta(1.42,lerp(.14,1.85,ease(u)),.12)
piedi=[g for g in range(m.ngeom) if m.geom_bodyid[g] in [B[k+l] for k in ('calcn_','toes_') for l in 'rl']]; dita=[g for g in range(m.ngeom) if m.geom_bodyid[g] in [B['toes_'+l] for l in 'rl']]; J_=[k for k in J if 'mtp' in k]
posa({}); suolo=min(d.geom_xpos[g][2] for g in piedi); br=lambda u:due(lerp(.20,.24,u),.25,0,.25,.3)
def su(a,q,alto=0.):
    a=dict(a); a['_radice']=rad(r0[2]); metti(a); z=min(d.geom_xpos[x][2] for x in q); a['_radice']=rad(float(r0[2]-(z-suolo)+alto)); return a
def calf(u):
    c=lerp(.33,-.62,ease(u)); a={**PUGNO,**br(u)}
    for l in 'rl': a.update({f'hip_flexion_{l}':.0,f'knee_angle_{l}':.03,f'ankle_angle_{l}':c,f'hip_adduction_{l}':-.08,f'hip_rotation_{l}':-.10}); [a.update({j:max(0,-c)*.9}) for j in J_ if j.endswith(l)]
    return su(a,dita,.14)
def siede(u):
    e=ease(u); a={**PUGNO,**br(0)}; [a.update({f'hip_flexion_{l}':1.50*e,f'knee_angle_{l}':.02+1.50*e,f'ankle_angle_{l}':.02,f'hip_adduction_{l}':-.08,f'hip_rotation_{l}':-.06}) for l in 'rl']; a['_radice']=rad(r0[2]); metti(a); c=(X('calcn_r')+X('calcn_l'))/2; a['_radice']=(a['_radice'][0]+np.array([-.025,.200,PIEDE[2]])-c,a['_radice'][1]); return a
ACC=[(f'sq',lambda u:squat(u),40)]
D=[];I=[];o=0
for n,f,k in (('schiena',schiena,24),('esten',esten,18),('ritto',lambda u:flex(.05+.001*u),2),('curl2',curl2,20),('calf',calf,18),('siede',siede,24),('sq',squat,56)):
    A=[];MM=[];LL=[]
    for i in range(k): metti(f(i/(k-1))); A.append(np.concatenate([d.xpos,d.xquat],1).astype('<f4').ravel()); p,L=percorsi(); MM.append(p); LL.append(L)
    # quanto sporge il polpaccio dietro il ginocchio: serve per la lunghezza del sedile
    if n=='schiena':
        for q in ('gasmed','gaslat','soleus'): r=MM[-1].reshape(-1,NP,6)[NOMI.index(q)]; print(q,'y',r[::6,1].round(3).tolist(),'z',r[::6,2].round(3).tolist())
        print('ginocchio',X('tibia_r').round(3),'tallone',X('calcn_r').round(3),'bacino',X('pelvis').round(3))
    A=np.stack(A);MM=np.stack(MM); I.append(dict(n=n,k=k,lati='rl',oss=o,mus=o+A.size,lung=[[round(float(x),4) for x in r] for r in LL])); D+=[A.ravel(),MM.ravel()]; o+=A.size+MM.size
v=json.load(open('web/dati/mosse.json')); vb=np.fromfile('web/dati/mosse.bin','<f4'); v['mosse']=[q for q in v['mosse'] if q['n'] not in ('schiena','esten','ritto','curl2','calf','siede','sq')]
for q in I: q['oss']+=len(vb); q['mus']+=len(vb)
v['mosse']+=I; np.concatenate([vb]+D).astype('<f4').tofile('web/dati/mosse.bin'); json.dump(v,open('web/dati/mosse.json','w')); print([q['n'] for q in v['mosse']])
