# abbassa il tono di una frase con il metodo PSOLA di Praat: gli impulsi della voce restano quelli veri, cambia solo quanto sono distanti
import sys,parselmouth; from parselmouth.praat import call
a,b,st=sys.argv[1],sys.argv[2],float(sys.argv[3]); s=parselmouth.Sound(a); m=call(s,'To Manipulation',.01,60,300); p=call(m,'Extract pitch tier'); call(p,'Shift frequencies',s.xmin,s.xmax,st,'semitones'); call([p,m],'Replace pitch tier'); r=call(m,'Get resynthesis (overlap-add)'); r.save(b,'WAV'); print(b,'%.2f s'%r.duration)
