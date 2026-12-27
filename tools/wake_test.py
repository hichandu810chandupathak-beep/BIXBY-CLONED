import json, subprocess, wave, numpy as np
from vosk import Model, KaldiRecognizer, SpkModel, SetLogLevel
SetLogLevel(-1)
m=Model('vosk-model-small-en-in-0.4'); spk=SpkModel('vosk-model-spk-0.4')
V='en_US-libritts_r-medium.onnx'; cache={}
def tts(text,speaker,slow=1.0):
    k=(text,speaker,slow)
    if k not in cache:
        subprocess.run(['v/bin/piper','-m',V,'--speaker',str(speaker),'--length-scale',str(slow),'-f','/tmp/a.wav'],input=text.encode(),check=True,capture_output=True)
        subprocess.run(['sox','/tmp/a.wav','-r','16000','-c','1','-b','16','/tmp/b.wav'],check=True)
        cache[k]=np.frombuffer(wave.open('/tmp/b.wav').readframes(10**8),np.int16).astype(np.float32)
    return cache[k]
def run(sig,peak,noise,grammar,use_spk=False):
    rng=np.random.default_rng(1)
    s=sig/max(1,np.abs(sig).max())*peak
    s=np.concatenate([np.zeros(12000),s,np.zeros(24000)]); s=s+rng.normal(0,noise,len(s))
    r=KaldiRecognizer(m,16000,json.dumps(grammar)) if grammar else KaldiRecognizer(m,16000)
    r.SetWords(True)
    if use_spk: r.SetSpkModel(spk)
    gain=1.0; out=[]
    for i in range(0,len(s),1600):
        b=s[i:i+1600]; p=max(1,np.abs(b).max())
        want=min(8,max(1,14000/p)) if p>300 else 1
        gain+=(want-gain)*(1 if want<gain else 0.3)
        if r.AcceptWaveform(np.clip(b*gain,-32768,32767).astype(np.int16).tobytes()): out.append(json.loads(r.Result()))
    out.append(json.loads(r.FinalResult()))
    return [o for o in out if o.get('text')]
base=["hey sam","hey some","hey ram","hey siri","hello"]
grammars={'sally':base+["hey sally","[unk]"],
 'sham':base+["hey sally","hey sham","hey shy","[unk]"],
 'more':base+["hey sally","hey sham","hey man","say something","[unk]"]}
speakers=[3,11,19,27,42,58,77,95,130,210,333,451]
neg=["hey some","hey ram","hey siri","hey man","hello there, how are you","hey shyam","same to same","say something","he is here","hey Sally","play some music","I am fine"]
for name,g in grammars.items():
    for label,phrases,sp in (('POS',["Hey Sam.","Hey, Sam!","hey sam"],speakers),('NEG',neg,speakers[:6])):
        rows=[]
        for s in sp:
            for t in phrases:
                for peak in (400,900,4000,20000):
                    res=run(tts(t,s),peak,40,g)
                    words=[w['conf'] for o in res for w in o.get('result',[]) if w['word']!='[unk]']
                    rows.append((t,peak,' '.join(o['text'] for o in res),words))
        for th in (0.0,0.6,0.75,0.9):
            starts=sum(1 for r in rows if 'hey sam' in r[2] and r[3] and min(r[3])>=th)
            exact=sum(1 for r in rows if r[2].replace('[unk]','').strip()=='hey sam' and min(r[3])>=th)
            print(name,label,'conf>=',th,'contains',starts,'exact',exact,'of',len(rows))
        if label=='NEG' or True:
            bad={}
            for r in rows:
                if ('hey sam' in r[2])==(label=='NEG'): bad[(r[0],r[2])]=bad.get((r[0],r[2]),0)+1
            print('   problems',sorted(bad.items(),key=lambda x:-x[1])[:8])
