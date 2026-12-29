# il vasto laterale vero: nasce sotto il grande trocantere, non a meta' coscia (nel modello biomeccanico l'origine e' abbassata)
import numpy as np
from corpo_intero import *
import corpo_intero as C_
_p=C_.percorsi; posa({}); QL={}
for l,e in (('r',-1.),('l',1.)):
    f0,k0=X('femur_'+l),X('tibia_'+l); u=(k0-f0)/np.linalg.norm(k0-f0); R=RM('femur_'+l); lat=np.array([e,0,0.]); lat-=u*(lat@u); lat/=np.linalg.norm(lat); fr=np.array([0,-1.,0]); fr-=u*(fr@u); fr/=np.linalg.norm(fr); QL[l]=[R.T@(u*a+lat*b+fr*c) for a,b,c in ((.028,.050,.004),(.075,.050,.014),(.130,.047,.023),(.190,.044,.029),(.250,.041,.033),(.305,.037,.036))]
def percorsi():
    v,L=_p(); q=v.reshape(-1,NP,6).copy(); n=len(NOMI)
    for li,l in enumerate('rl'):
        i=li*n+NOMI.index('vaslat'); f0,k0=X('femur_'+l),X('tibia_'+l); R=RM('femur_'+l); u=(k0-f0)/np.linalg.norm(k0-f0); su=np.array([f0+R@w for w in QL[l]]); g=q[i,:,:3]; s=(g-f0)@u; giu=g[(s>.36)|(np.arange(NP)>NP*.75)]; p=liscia(np.r_[su,giu.astype(float)]); ax=f0+np.clip((p-f0)@u,0,np.linalg.norm(k0-f0))[:,None]*u; f=p-ax; f/=np.linalg.norm(f,axis=1)[:,None]+1e-9; q[i]=np.concatenate([p,f],1)
    return q.astype('<f4').ravel(),L
if __name__=='__main__':
    v,_=_p(); q=v.reshape(-1,NP,6)[NOMI.index('vaslat')]; f0,k0=X('femur_r'),X('tibia_r'); print('anca',f0.round(3),'ginocchio',k0.round(3)); print('prima',q[::5,:3].round(3).tolist()); posa({}); print('ora  ',percorsi()[0].reshape(-1,NP,6)[NOMI.index('vaslat')][::5,:3].round(3).tolist())
