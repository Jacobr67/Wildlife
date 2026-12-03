"""Wildlife 2.0.0 animal sounds -> WAV (44.1 kHz mono). Two cut from CC0 recordings in cc0/ (see cc0/SOURCES.json):
cow-moo (Cow in Antefasy) and pig-squeal (Foleyhaven piglet squeal). Everything else is synthesized here from scratch
(numpy only), modelled loosely on the real calls: fox barks, roe deer barks, crow caws, pig grunts, reindeer and moose
grunts, the hare's foot thump and bat social chirps. Fish, sharks and rays are silent.
Usage: python3 gen_sounds.py outdir"""
import numpy as np, subprocess, sys, os, wave
SR = 44100
rng = np.random.default_rng(20261203)
out = os.path.abspath(sys.argv[1]); os.makedirs(out, exist_ok=True)
os.chdir(os.path.dirname(os.path.abspath(__file__)))

def save(name, x, peak=0.7):
    x = np.asarray(x, np.float64); x = x - x.mean()
    m = np.max(np.abs(x)) or 1.0; x = x / m * peak
    with wave.open(os.path.join(out, name + '.wav'), 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype('<i2').tobytes())

def load(f, t0, t1):
    raw = subprocess.run(['ffmpeg', '-loglevel', 'error', '-i', f, '-ac', '1', '-ar', str(SR), '-f', 'f64le', '-'], capture_output=True, check=True).stdout
    x = np.frombuffer(raw, np.float64)[int(t0 * SR):int(t1 * SR)].copy()
    f = int(0.03 * SR); x[:f] *= np.linspace(0, 1, f); x[-f:] *= np.linspace(1, 0, f)
    return x

def t(d): return np.arange(int(d * SR)) / SR
def env(n, a, r, shape=1.0):
    e = np.ones(n); A = max(1, int(a * SR)); R = max(1, int(r * SR))
    e[:A] = np.linspace(0, 1, A) ** shape; e[-R:] *= np.linspace(1, 0, R) ** shape; return e
def lowpass(x, fc):
    a = np.exp(-2 * np.pi * fc / SR); y = np.zeros_like(x); p = 0.0
    for i, v in enumerate(x): p = (1 - a) * v + a * p; y[i] = p
    return y
def bandpass(x, f0, q):
    w = 2 * np.pi * f0 / SR; al = np.sin(w) / (2 * q)
    b0, b2, a0, a1, a2 = al, -al, 1 + al, -2 * np.cos(w), 1 - al
    y = np.zeros_like(x); x1 = x2 = y1 = y2 = 0.0
    for i, v in enumerate(x):
        o = (b0 * v + b2 * x2 - a1 * y1 - a2 * y2) / a0; x2, x1 = x1, v; y2, y1 = y1, o; y[i] = o
    return y
def voiced(f0, d, harm=12, jitter=0.01, breath=0.15):
    """glottal-ish pulse train: sum of harmonics with 1/k fall-off on a pitch contour f0(t)"""
    tt = t(d); f = f0(tt) * (1 + jitter * lowpass(rng.standard_normal(len(tt)), 30) * 8)
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = sum(np.sin(k * ph) / k ** 1.1 for k in range(1, harm + 1))
    return x + breath * rng.standard_normal(len(tt)) * np.abs(np.sin(ph / 2))
def formants(x, fs, qs=6.0): return sum(bandpass(x, f, qs) * g for f, g in fs)
def cat(*parts): return np.concatenate(parts)
def gap(d): return np.zeros(int(d * SR))

# --- recordings
save('cow-moo-1', load('cc0/Cow_in_Antefasy.wav', 0.45, 1.45), 0.6)
save('pig-squeal', load('cc0/618483_foleyhaven_piglet_squeal_01.flac', 0.15, 1.15), 0.5)

# --- red fox: short hoarse barks "wow", 2-3 in a row
def fox_bark(f=520):
    d = 0.16; x = voiced(lambda tt: f * (1 + 0.5 * np.sin(np.pi * tt / d)) , d, 14, 0.02, 0.5)
    x = formants(x, [(900, 1.0), (1800, 0.6), (3000, 0.3)], 4) * env(len(x), 0.012, 0.08)
    return x
save('fox-bark-1', cat(fox_bark(), gap(0.35), fox_bark(500), gap(0.4), fox_bark(540)))
save('fox-bark-2', cat(fox_bark(470), gap(0.45), fox_bark(450)))

# --- roe deer: single gruff bark, more noise than tone
def deer_bark(f=260):
    d = 0.22; x = voiced(lambda tt: f * (1.15 - 0.4 * tt / d), d, 16, 0.03, 1.2)
    return formants(x, [(700, 1.0), (1500, 0.5), (2600, 0.25)], 3) * env(len(x), 0.008, 0.15, 1.5)
save('deer-bark-1', cat(deer_bark(), gap(0.9), deer_bark(245)))
save('deer-bark-2', deer_bark(275))

# --- hooded crow: harsh "kraa" caws
def caw(f=560, d=0.3):
    x = voiced(lambda tt: f * (1.05 - 0.18 * tt / d), d, 20, 0.04, 0.9)
    x = np.tanh(2.5 * x)
    return formants(x, [(1250, 1.0), (2300, 0.7), (3600, 0.3)], 5) * env(len(x), 0.02, 0.12)
save('crow-caw-1', cat(caw(), gap(0.25), caw(540), gap(0.25), caw(550, 0.26)))
save('crow-caw-2', cat(caw(600, 0.34), gap(0.3), caw(590, 0.3)))

# --- pig: low grunts / oinks
def grunt(f=110, d=0.22, nas=1.0):
    x = voiced(lambda tt: f * (1 + 0.25 * np.sin(np.pi * tt / d)), d, 18, 0.05, 0.8)
    return formants(x, [(400, 1.0), (1100, 0.5 * nas), (2400, 0.2)], 3) * env(len(x), 0.02, 0.1)
save('pig-grunt-1', cat(grunt(), gap(0.18), grunt(120, 0.18), gap(0.2), grunt(105, 0.25)))
save('pig-grunt-2', cat(grunt(125, 0.3, 1.4), gap(0.25), grunt(115, 0.2)))

# --- reindeer: rhythmic low grunting; moose: deep long grunt
save('reindeer-grunt-1', cat(*[cat(grunt(75 + 5 * i, 0.16, 0.6), gap(0.12)) for i in range(4)]))
save('reindeer-grunt-2', cat(grunt(80, 0.22, 0.6), gap(0.15), grunt(78, 0.2, 0.6)))
def moose_call():
    d = 1.1; x = voiced(lambda tt: 95 * (1 + 0.35 * np.sin(np.pi * tt / d)) , d, 22, 0.03, 0.5)
    return formants(x, [(350, 1.0), (900, 0.6), (2200, 0.2)], 4) * env(len(x), 0.15, 0.4)
save('moose-call', moose_call())
save('cow-moo-2', cat(gap(0.05), formants(voiced(lambda tt: 120 + 40 * np.sin(np.pi * tt / 1.2), 1.2, 20, 0.02, 0.4), [(500, 1.0), (1000, 0.5), (2500, 0.2)], 4) * env(int(1.2 * SR), 0.2, 0.45)))

# --- mountain hare: soft foot thumps (alarm), no voice
def thump():
    d = 0.12; tt = t(d); x = np.sin(2 * np.pi * (70 - 200 * tt) * tt) * np.exp(-tt * 40) + 0.2 * lowpass(rng.standard_normal(len(tt)), 600) * np.exp(-tt * 60)
    return x
save('hare-thump', cat(thump(), gap(0.18), thump(), gap(0.2), thump()), 0.5)

# --- bat: audible social chirps (fast down-sweeps)
def chirp():
    d = 0.018; tt = t(d); f = 9000 - 4500 * tt / d
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * env(len(tt), 0.002, 0.008)
save('bat-chirp', cat(*[cat(chirp(), gap(0.05 + 0.03 * (i % 2))) for i in range(6)]), 0.35)
print('sounds written to', out)
