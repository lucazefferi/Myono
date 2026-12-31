# la fase della corsa dal punto 2 in poi, una sola per immagine e suono: 164 e poi 180 passi veri al minuto (due passi per giro), lo scatto da 164 a 180 e' secco e cade su un appoggio (Davide)
import json,numpy as np
J=json.load(open('tempi.json')); g=lambda k:J['T'][k][0]
P0=30/26; PRIMA,DOPO=164,180; b1=g('b1')-.12; k1=J['W']['b3'][3]; c1=g('c1')-.12; u0=(b1-(g('x1')-.52))*P0
k1=b1+(np.ceil((u0+(k1-b1)*PRIMA/120)*2)/2-u0)*120/PRIMA      # il primo appoggio dopo l'inizio della parola «aumenta»
t_=np.arange(b1-3,J['FINE']+1,.002); s_=lambda a,d:(lambda x:x*x*(3-2*x))(np.clip((t_-a)/d,0,1))
r_=P0+(PRIMA/120-P0)*(t_>=b1)+(DOPO-PRIMA)/120*(t_>=k1)+(P0-DOPO/120)*s_(c1-.2,.9)
u_=np.concatenate([[0],np.cumsum((r_[1:]+r_[:-1])/2*.002)]); u_+=u0-np.interp(b1,t_,u_)
fase=lambda t:float(np.interp(t,t_,u_)); quando=lambda u:float(np.interp(u,u_,t_))
