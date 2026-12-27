import json, subprocess, wave, random, numpy as np
from vosk import Model, KaldiRecognizer as Recognizer, SpkModel, SetLogLevel
SetLogLevel(-1)
model, spk = Model("vosk-model-small-en-in-0.4"), SpkModel("vosk-model-spk-0.4")
random.seed(1)
DECOYS = ["hey some","hey ram","hey siri","hello","hey sally","hey sham","hey man","say something"]
GRAMMARS = {"plain": ["sam","hey sam"] + DECOYS,
            "alikes": ["sam","hey sam"] + DECOYS + ["some","same","come","son","ham","some water"]}
cache = {}
def tts(text, who):
    if (text, who) not in cache:
        subprocess.run(["python","-m","piper","-m","voice.onnx","-s",str(who),"-f","a.wav"], input=text.encode(), check=True, capture_output=True)
        subprocess.run(["sox","a.wav","-r","16000","-c","1","-b","16","b.wav"], check=True)
        with wave.open("b.wav") as w: cache[(text, who)] = np.frombuffer(w.readframes(w.getnframes()), np.int16).astype(np.float32)
    return cache[(text, who)]
def mic(audio, peak):
    x = audio / max(1, np.abs(audio).max()) * peak
    x = np.concatenate([np.zeros(8000), x, np.zeros(16000)])
    return x + np.random.normal(0, 40, len(x))
def run(grammar, samples):
    r = Recognizer(model, 16000, json.dumps(grammar + ["[unk]"])); r.SetWords(True); r.SetSpkModel(spk)
    gain, loud, out = 1.0, 0, []
    for i in range(0, len(samples), 1600):
        c = samples[i:i+1600]; p = max(1, np.abs(c).max()); loud = max(loud, p)
        want = min(8, max(1, 14000 / p)) if p > 300 else 1
        gain += (want - gain) * (1 if want < gain else 0.3)
        if r.AcceptWaveform(np.clip(c * gain, -32768, 32767).astype(np.int16).tobytes()):
            out.append((json.loads(r.Result()), loud)); loud = 0
    out.append((json.loads(r.FinalResult()), loud))
    return out
def hits(results, phrase, conf):
    for j, loud in results:
        words = j.get("result", [])
        if j.get("text") == phrase and loud >= 300 and all(w["conf"] >= conf for w in words):
            yield np.array(j["spk"]) if "spk" in j else None
def dist(a, b): return 1 - float(a @ b / np.linalg.norm(a) / np.linalg.norm(b))

SPEAKERS = [3,11,19,27,42,58,77,95,130,210,333,451]
PEAKS = [400,900,4000,20000]
prints = {}
for s in SPEAKERS:
    v = []
    for n in range(5):
        for j, _ in run(["hey sam"] + DECOYS, mic(tts("Hey Sam.", s), 4000 + 500 * n)):
            if j.get("text") == "hey sam" and "spk" in j: v.append(np.array(j["spk"]))
    if v: prints[s] = np.mean(v, axis=0)
print("enrolled", len(prints))
NEG = ["Some.","Same.","Come.","Son.","Ham.","Jam.","Exam.","Sum.","Sad.","Sir.","Some water.","The same thing.","I met Sam yesterday.",
       "Come here.","Sunday.","Salman.","Hey sally.","What is the time now?","Okay, fine.","Seven."]
pos = [(s, mic(tts("Sam.", s), p)) for s in prints for p in PEAKS]
neg = [(s, t, mic(tts(t, s), 4000)) for s in list(prints)[::2] for t in NEG]
for name, g in GRAMMARS.items():
    P = [(s, run(g, a)) for s, a in pos]; N = [(s, t, run(g, a)) for s, t, a in neg]
    for conf in [0.8, 0.9, 0.97]:
        rec = [next(hits(r, "sam", conf), "no") for _, r in P]
        heard = sum(not isinstance(v, str) for v in rec)
        fw = [t for _, t, r in N if not isinstance(next(hits(r, "sam", conf), "no"), str)]
        print(f"\n== {name} conf {conf}: Sam heard {heard}/{len(P)}, false wake {len(fw)}/{len(N)} {sorted(fw)}")
        for limit in [0.45, 0.55, 0.65]:
            own = sum(isinstance(v, np.ndarray) and dist(v, prints[s]) <= limit for (s, _), v in zip(P, rec))
            other = [dist(v, prints[o]) <= limit for (s, _), v in zip(P, rec) if isinstance(v, np.ndarray) for o in prints if o != s]
            fo = sum(1 for s, _, r in N for v in [next(hits(r, "sam", conf), None)] if v is not None and dist(v, prints[s]) <= limit)
            print(f"   voice {limit}: owner {own}/{len(P)}, stranger {sum(other)}/{len(other)}, owner false wake {fo}/{len(N)}")
