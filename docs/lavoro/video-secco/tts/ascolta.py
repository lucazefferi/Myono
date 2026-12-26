import os,sys,re,glob
from faster_whisper import WhisperModel
B=os.path.dirname(os.path.abspath(__file__))+'/'
M=WhisperModel(B+'whisper',device='cpu',compute_type='int8',cpu_threads=2)
def ascolta(p,parole=False):
    s,_=M.transcribe(p,language='it',beam_size=3,word_timestamps=parole,condition_on_previous_text=False,vad_filter=False); s=list(s); return ' '.join(x.text.strip() for x in s),[(w.word.strip(),w.start,w.end,w.probability) for x in s for w in (x.words or [])],sum(x.avg_logprob for x in s)/max(1,len(s))
if __name__=='__main__':
    for p in sorted(glob.glob(B+'prove/*.wav')): t,_,q=ascolta(p); print('%-16s %.2f  %s'%(p.split('/')[-1][:-4],q,t))
