import os,sys,time; sys.path.insert(0,os.path.join(os.path.dirname(os.path.abspath(__file__)),'modello'))
import mujoco,numpy as np
from myo_sim.build.compose import build_spec
def carica(n='myofullbody'):
    m=build_spec(n).compile(); return m,mujoco.MjData(m)
def nome(m,t,i): return mujoco.mj_id2name(m,t,i)
if __name__=='__main__':
    t=time.time(); m,d=carica(); print('caricato in %.1f s'%(time.time()-t),'corpi',m.nbody,'giunti',m.njnt,'tendini',m.ntendon,'maglie',m.nmesh,'geometrie',m.ngeom,'qpos',m.nq,'keyframe',m.nkey)
    O=mujoco.mjtObj
    print('GIUNTI',' '.join('%s[%.2f,%.2f]'%(nome(m,O.mjOBJ_JOINT,i),*m.jnt_range[i]) for i in range(m.njnt)))
    print('CORPI',' '.join(str(nome(m,O.mjOBJ_BODY,i)) for i in range(m.nbody)))
    print('TENDINI',' '.join(str(nome(m,O.mjOBJ_TENDON,i)) for i in range(m.ntendon)))
    print('MAGLIE',' '.join('%s:%d'%(nome(m,O.mjOBJ_GEOM,g) or nome(m,O.mjOBJ_MESH,m.geom_dataid[g]),m.mesh_facenum[m.geom_dataid[g]]) for g in range(m.ngeom) if m.geom_type[g]==7))
