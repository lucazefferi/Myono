# tavola di controllo: i 26 fotogrammi con i punti delle due gambe (rosso la prima, verde la seconda)
import sys,os; sys.argv=['x','0','0','1','.5','x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import film2 as FF,gemini as G,numpy as np,cv2
R=[]
for i in range(26):
    z=G.fotogramma(i/26,0,1)[0]; a=z[...,3:]/255; im=np.ascontiguousarray(np.clip(z[...,:3]*a+np.array([150,90,40])*(1-a),0,255).astype(np.uint8))
    for Z,c in ((FF.GAM,(0,0,255)),(FF.GAM2,(0,255,0))): k=[int(v) for v in Z[i]]; cv2.line(im,tuple(k[:2]),tuple(k[2:]),c,2); cv2.circle(im,tuple(k[:2]),7,c,-1); cv2.circle(im,tuple(k[2:]),7,c,-1)
    for g in range(100,450,50): cv2.putText(im,str(g),(g-10,428),0,.38,(255,255,255),1); cv2.line(im,(g,432),(g,690),(190,190,190),1)
    for g in range(450,690,50): cv2.putText(im,str(g),(62,g+4),0,.38,(255,255,255),1); cv2.line(im,(88,g),(420,g),(190,190,190),1)
    im=im[415:690,60:420]; cv2.putText(im,str(i),(300,60),0,1.3,(0,255,255),3); im[:,-2:]=255; im[-2:]=255; R.append(im)
R+=[R[0]*0]*2; cv2.imwrite('cad/punti.png',np.vstack([np.hstack(R[j:j+7]) for j in range(0,28,7)]))
