# Copertina del Fenicottero: il fotogramma iniziale senza scritte, titolo e fascia dentro il ritaglio 3:4 (y 240-1680)
from PIL import Image,ImageDraw,ImageFont,ImageFilter,ImageOps
import numpy as np
f=Image.open('cop-f.png').convert('RGB'); a=np.asarray(f).astype(float).copy()
col=a[180:215].mean((0,1)); y=np.arange(1920); k=np.clip((y-405)/18,0,1)[:,None,None]; a=col*(1-k)+a*k
f=Image.fromarray(a.clip(0,255).astype('uint8'))
# faccia stupita (fotogramma 72, inquadratura stretta) sul corpo intero: stesse spalline, scala .6
p=[(318,350),(312,300),(322,215),(348,150),(400,122),(455,112),(515,120),(558,150),(584,215),(600,300),(592,365),(580,420),(588,470),(582,530),(556,580),(500,606),(455,610),(410,604),(362,575),(334,520),(328,460),(334,395)]
sc=Image.open('cop-s.png').convert('RGB'); mk=Image.new('L',sc.size,0); ImageDraw.Draw(mk).polygon([(x*1.08,y*1.08+440) for x,y in p],fill=255); mk=mk.filter(ImageFilter.GaussianBlur(7))
q=.6; T=(1/q,0,491-559.5/q,0,1/q,899-600/q); f.paste(sc.transform(f.size,Image.AFFINE,T,Image.BICUBIC),(0,0),mk.transform(f.size,Image.AFFINE,T,Image.BICUBIC)); f.crop((290,380,790,880)).resize((1000,1000)).save('cop-testa.png')
s=.77; w,h=int(1080*s),int(1920*s); g=f.resize((w,h),Image.LANCZOS)
X=(1080-w)//2; Y=1540-int(1783*s); W=Image.new('RGB',(1080,1920),tuple(int(c) for c in col)); m=ImageOps.mirror(g)
W.paste(m,(X-w,Y)); W.paste(m,(X+w,Y)); W.paste(g,(X,Y)); b=np.asarray(W).astype(float).copy()
x=np.arange(1080); v=np.clip(1-np.maximum(np.maximum(X-x,x-(X+w)),0)/X,0,1)[None,:,None]; b*=.35+.65*v
z=Y+h; q=np.clip((z-y)/110,0,1)[:,None,None]; b=b*q+np.array([10,6,16])*(1-q); W=Image.fromarray(b.clip(0,255).astype('uint8'))
F=lambda n:ImageFont.truetype('jost900.ttf',n); d=ImageDraw.Draw(W)
def riga(t,y,n,c):
    fo=F(n); d.text((540,y),t,font=fo,fill=c,anchor='mm',stroke_width=9,stroke_fill=(8,5,20)); print(t,d.textbbox((540,y),t,font=fo,anchor='mm',stroke_width=9))
riga('SEMBRI UN',304,74,(255,255,255)); riga('FENICOTTERO?',394,116,(34,211,238))
fo=F(54); t='3 ERRORI SULLE GAMBE'; l=d.textlength(t,font=fo); d.rounded_rectangle((540-l/2-36,1572,540+l/2+36,1660),44,fill=(255,45,146)); d.text((540,1615),t,font=fo,fill='white',anchor='mm')
W.save('copertina-fenicottero.jpg',quality=94,subsampling=0); r=Image.new('RGB',(1140,960)); r.paste(W.resize((540,960)),(0,0)); r.paste(W.crop((0,240,1080,1680)).resize((540,720)),(570,0)); r.paste(W.crop((0,240,1080,1680)).resize((150,200)),(570,740)); r.save('cop-prove.png')
