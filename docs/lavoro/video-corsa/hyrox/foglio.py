# foglio di controllo dei ritagli: hyrox/foglio.py cartella da a passo x0 y0 x1 y1 colonne uscita
import sys,cv2,numpy as np
d,(a,b,p,x0,y0,x1,y1,c),u=sys.argv[1],map(int,sys.argv[2:10]),sys.argv[10]; g=[]
for j in range(a,b,p): z=cv2.imread(f'hyrox/{d}/{j:03d}.png',-1)[y0:y1,x0:x1].astype(float); al=z[...,3:]/255; q=(z[...,:3]*al+np.array((150,30,170))*(1-al)).astype(np.uint8); cv2.putText(q,str(j),(6,26),0,.8,(255,255,255),2); g.append(q)
g+=[g[0]*0]*(-len(g)%c); cv2.imwrite(u,np.vstack([np.hstack(g[i:i+c]) for i in range(0,len(g),c)]))
