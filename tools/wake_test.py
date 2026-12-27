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
        want=min(6,max(1,14000/p)) if p>500 else 1
        gain+=(want-gain)*(1 if want<gain else 0.3)
        if r.AcceptWaveform(np.clip(b*gain,-32768,32767).astype(np.int16).tobytes()): out.append(json.loads(r.Result()))
    out.append(json.loads(r.FinalResult()))
    return [o for o in out if o.get('text')]
grammars={'tiny':["hey sam","[unk]"],
 'few':["hey sam","hey some","hey ram","hey siri","hello","[unk]"],
 'words':["hey sam","hey","some","same","ram","siri","hello","[unk]"]}
speakers=[3,11,19,27,42,58,77,95,130,210,333,451]
neg=["hey some","hey ram","hey siri","hey man","hello there, how are you","hey shyam","same to same","say something","he is here","hey Sally","play some music","I am fine"]
for name,g in grammars.items():
    for label,phrases,sp in (('POS',["Hey Sam.","Hey, Sam!","hey sam"],speakers),('NEG',neg,speakers[:6])):
        rows=[]
        for s in sp:
            for t in phrases:
                for peak in (900,4000,20000):
                    res=run(tts(t,s),peak,40,g)
                    words=[w['conf'] for o in res for w in o.get('result',[]) if w['word']!='[unk]']
                    rows.append((t,peak,' '.join(o['text'] for o in res),words))
        for th in (0.0,0.6,0.75,0.9):
            starts=sum(1 for r in rows if 'hey sam' in r[2] and r[3] and min(r[3])>=th)
            exact=sum(1 for r in rows if r[2].replace('[unk]','').strip()=='hey sam' and min(r[3])>=th)
            print(name,label,'conf>=',th,'contains',starts,'exact',exact,'of',len(rows))
        if label=='NEG' or name=='tiny':
            bad={}
            for r in rows:
                if ('hey sam' in r[2])==(label=='NEG'): bad[(r[0],r[2])]=bad.get((r[0],r[2]),0)+1
            print('   problems',sorted(bad.items(),key=lambda x:-x[1])[:8])
# speaker check: does a vector exist, and how far apart are loud/quiet and different people
def vec(s,peak,slow=1.0):
    res=run(tts("Hey Sam.",s,slow),peak,40,grammars['tiny'],True)
    for o in res:
        if 'spk' in o: return np.array(o['spk']),o.get('spk_frames')
    return None,0
def dist(a,b): return float(1-a@b/np.linalg.norm(a)/np.linalg.norm(b))
same=[];other=[];frames=[];missing=0
prints={}
for s in speakers[:8]:
    e=[vec(s,p,sl) for p,sl in ((4000,1.0),(8000,0.9),(12000,1.1),(2000,1.05),(20000,0.95))]
    frames+=[f for _,f in e]; e=[a for a,_ in e if a is not None]
    if e: prints[s]=np.mean(e,axis=0)
for s in prints:
    for p in (900,2500,7000,16000,28000):
        a,f=vec(s,p,1.02)
        if a is None: missing+=1; continue
        same.append(dist(prints[s],a))
        other+= [dist(prints[o],a) for o in prints if o!=s]
print('spk frames',sorted(frames),'enrolled',len(prints),'missing',missing)
if same:
    print('spk same pct',np.percentile(same,[50,90,98]).round(2),'other pct',np.percentile(other,[2,10,50]).round(2))
    for th in (0.45,0.55,0.65,0.75,0.85):
        print('spk th',th,'owner accepted',round(float(np.mean(np.array(same)<=th)),2),'stranger accepted',round(float(np.mean(np.array(other)<=th)),2))
