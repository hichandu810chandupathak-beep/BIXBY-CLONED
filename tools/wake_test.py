import json, subprocess, wave, numpy as np
from vosk import Model, KaldiRecognizer, SpkModel, SetLogLevel
SetLogLevel(-1)
m=Model('vosk-model-small-en-in-0.4'); spk=SpkModel('vosk-model-spk-0.4')
DECOYS=["hey","sam","say","same","some","hey some","hey sun","hey sir","hey ram","hey man","hey mom","hey siri","say sam","a sam","hey sum","exam","salman","shyam"]
def tts(text,voice,speed,pitch):
    subprocess.run(['espeak-ng','-v',voice,'-s',str(speed),'-p',str(pitch),'-w','/tmp/a.wav',text],check=True)
    subprocess.run(['sox','/tmp/a.wav','-r','16000','-c','1','-b','16','/tmp/b.wav'],check=True)
    return np.frombuffer(wave.open('/tmp/b.wav').readframes(10**8),np.int16).astype(np.float32)
def run(sig,peak,noise,grammar,use_spk):
    rng=np.random.default_rng(1)
    s=sig/max(1,np.abs(sig).max())*peak
    s=np.concatenate([np.zeros(12000),s,np.zeros(24000)])+rng.normal(0,noise,len(s)+36000)
    r=KaldiRecognizer(m,16000,json.dumps(grammar)); r.SetWords(True)
    if use_spk: r.SetSpkModel(spk)
    gain=1.0; out=[]
    for i in range(0,len(s),1600):
        b=s[i:i+1600]; p=max(1,np.abs(b).max())
        want=min(6,max(1,14000/p)) if p>500 else 1
        gain+= (want-gain)*(1 if want<gain else 0.3)
        if r.AcceptWaveform(np.clip(b*gain,-32768,32767).astype(np.int16).tobytes()): out.append(json.loads(r.Result()))
    out.append(json.loads(r.FinalResult()))
    return [o for o in out if o.get('text')]
full=["hey sam"]+DECOYS+["[unk]"]; small=["hey sam","hey","sam","hey some","hey ram","hey siri","[unk]"]; tiny=["hey sam","[unk]"]
voices=['en-029','en-gb','en-us','en','en-gb-scotland']
for name,g in (('full',full),('small',small),('tiny',tiny)):
    for label,phrases in (('POS',["hey sam"]),('NEG',["hey some","hey ram","hey siri","say something","hello there how are you","hey shyam","same to same","he is here"])):
        rows=[]
        for v in voices:
            for t in phrases:
                sig=tts(t,v,150,50)
                for peak in (700,2000,8000,25000):
                    res=run(sig,peak,40,g,False)
                    words=[w for o in res for w in o.get('result',[]) if w['word']!='[unk]']
                    text=' '.join(o['text'] for o in res)
                    rows.append((t,v,peak,text,[round(w['conf'],2) for w in words]))
        hit=[r for r in rows if 'hey sam' in r[3]]
        for th in (0.0,0.5,0.7,0.9):
            ok=[r for r in hit if r[4] and min(r[4])>=th]
            print(name,label,'conf>=',th,'accepted',len(ok),'of',len(rows))
        if label=='POS':
            for r in rows[:8]: print('   ',r)
# speaker distance across loudness and across voices
def vec(v,peak,pitch=50,speed=150):
    res=run(tts("hey sam",v,speed,pitch),peak,40,tiny,True)
    for o in res:
        if 'spk' in o: return np.array(o['spk']),o.get('spk_frames')
    return None,0
def dist(a,b): return 1-a@b/np.linalg.norm(a)/np.linalg.norm(b)
own=[vec('en-us',p,pi,sp) for p,pi,sp in ((8000,50,150),(6000,45,140),(10000,55,160),(8000,50,170),(4000,48,150))]
print('frames',[f for _,f in own])
own=[a for a,_ in own if a is not None]
if own:
    avg=np.mean(own,axis=0)
    for v in voices:
        for p in (700,2000,8000,25000):
            a,f=vec(v,p)
            print('spk',v,p,f,None if a is None else round(float(dist(avg,a)),2))
