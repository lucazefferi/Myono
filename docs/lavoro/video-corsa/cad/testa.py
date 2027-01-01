import sys,os; sys.argv=['x','0','0','1','.5','x.png']; sys.path[:0]=[os.getcwd(),os.getcwd()+'/cad']
import film2,gemini as G,numpy as np,json
for m in (0,1):
    r=[]
    for i in range(26): a=G.fotogramma(i/26,m,1)[0][:330,:,3]>128; y=np.nonzero(a.sum(1)>6)[0].min(); r.append((int(y),int(np.nonzero(a[y+12])[0].mean())))
    print(m,r)
    if m==0: q=np.array(r,float); q=(np.roll(q,1,0)+2*q+np.roll(q,-1,0))/4; json.dump(q.tolist(),open('cad/testa.json','w'))
