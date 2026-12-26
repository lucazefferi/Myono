# lo scheletro: dagli angoli delle articolazioni alle posizioni delle ossa e ai percorsi dei muscoli
import warnings; warnings.filterwarnings('ignore')
import mujoco,numpy as np
from carica import carica,nome
O=mujoco.mjtObj; m,d=carica(); J={nome(m,O.mjOBJ_JOINT,i):i for i in range(m.njnt)}; TN={nome(m,O.mjOBJ_TENDON,i):i for i in range(m.ntendon)}; B={nome(m,O.mjOBJ_BODY,i):i for i in range(m.nbody)}
Q0=m.qpos0.copy()
EQ=[(m.eq_obj1id[i],m.eq_obj2id[i],m.eq_data[i][:5].copy()) for i in range(m.neq) if m.eq_type[i]==mujoco.mjtEq.mjEQ_JOINT]
def posa(a):
    q=Q0.copy()
    for k,v in a.items(): q[m.jnt_qposadr[J[k]]]=v
    for _ in range(4):
        for a1,a2,c in EQ:
            i1=m.jnt_qposadr[a1]
            if a2>=0: x=q[m.jnt_qposadr[a2]]-Q0[m.jnt_qposadr[a2]]; q[i1]=Q0[i1]+sum(c[k]*x**k for k in range(5))
            else: q[i1]=Q0[i1]+c[0]
    d.qpos[:]=q; mujoco.mj_kinematics(m,d); mujoco.mj_comPos(m,d); mujoco.mj_tendon(m,d); return d
def via(t): i=TN[t]; a,n=d.ten_wrapadr[i],d.ten_wrapnum[i]; return d.wrap_xpos.reshape(-1,3)[a:a+n].copy()
if __name__=='__main__':
    posa({}); print('legami fra giunti',len(EQ),[ (nome(m,O.mjOBJ_JOINT,a),nome(m,O.mjOBJ_JOINT,b) if b>=0 else None) for a,b,_ in EQ][:14])
    for b in ('pelvis','torso','head','scapula_r','humerus_r','ulna_r','3distph_r' if '3distph_r' in B else 'distph3_r','humerus_l','calcn_r','toes_r'): print(b,np.round(d.xpos[B[b]],3))
    print('alto basso',np.round(d.geom_xpos.min(0),2),np.round(d.geom_xpos.max(0),2))
    for t in ('TRIlong_tendon','TRIlat_tendon','TRImed_tendon','BIClong_tendon','BRA_tendon'): print(t,len(via(t)),'L %.3f'%d.ten_length[TN[t]],np.round(via(t),3).tolist())
    mano='distph3_r'
    for el in (0.1,1.57,2.9):
        for pl in (0,.8,1.57):
            r=[]
            for ro in (-1.4,-.7,0,.7,1.4,2.0): posa({'shoulder_elv_r':el,'elv_angle_r':pl,'shoulder_rot_r':ro,'elbow_flexion_r':1.57}); v=d.xpos[B['radius_r']]*0+d.xpos[B[mano]]-d.xpos[B['ulna_r']]; v/=np.linalg.norm(v); r.append('%.1f:(%.1f %.1f %.1f)'%(ro,*v))
            u=d.xpos[B['ulna_r']]-d.xpos[B['humerus_r']]; print('elev %.2f piano %.2f'%(el,pl),'omero->',np.round(u/np.linalg.norm(u),1),'avambraccio',' '.join(r))
