"""La musica dello short content: synthwave scura di 4 secondi che gira in loop senza stacchi, a tempo con il video.

120 BPM: 4 secondi sono esattamente 8 battiti (2 battute in 4/4), 120 fotogrammi, quindi la fine cade sull'inizio.
Gli accordi: Re minore | Mi bemolle - La (sotto). Ai due glitch del logo (0 s per 0,6 s, 3 s per 0,12 s) un effetto di
statico e interferenza che comincia un decimo prima; il secondo e' un colpo secco con una coda di echi. Le scelte sono
in SKILL.md; i tempi dei glitch sono gli stessi di short_content.py.

Senza stacchi: si suonano tre giri di fila e si tiene quello in mezzo, che contiene le code (riverbero, eco, rilasci) del
giro prima. Ogni giro e' identico al precedente, quindi quel pezzo e' periodico: la fine e l'inizio combaciano.
Uso: musica.py USCITA.wav
"""
import sys
import wave
import numpy as np
from scipy.signal import butter, lfilter

SR = 48000
BPM = 120                          # ancora piu' lento (Davide): a meta' tempo si sente 60
BEAT = 60 / BPM
SIX = BEAT / 4                     # una sedicesima
LOOP = 8 * BEAT                    # 2 battute: 4 s, cioe' 120 fotogrammi a 30 al secondo
PRE = 0.1                          # quanto il suono del glitch anticipa e segue quello del logo
G2 = 6 * BEAT                      # il secondo glitch: sul sesto battito, 3,0 s, il 75% del giro, sul rullante (Davide)
N = int(round(SR * LOOP))
L = 3 * N                          # tre giri
t_all = np.arange(L) / SR
mixL = np.zeros(L); mixR = np.zeros(L)


def note(m):
    return 440.0 * 2 ** ((m - 69) / 12)


def lp(x, fc, order=2):
    b, a = butter(order, min(fc, SR * 0.45) / (SR / 2))
    return lfilter(b, a, x)


def hp(x, fc, order=2):
    b, a = butter(order, fc / (SR / 2), btype='high')
    return lfilter(b, a, x)


def saw(freq, n, detune=0.0, phase=0.0):
    t = np.arange(n) / SR
    return 2 * ((t * freq * (1 + detune) + phase) % 1.0) - 1


def place(sig, start, gl=1.0, gr=1.0):
    """Mette un suono in ognuno dei tre giri, alla stessa posizione."""
    for k in range(3):
        s = int(round((start + k * LOOP) * SR))
        e = min(L, s + len(sig))
        if e > s:
            mixL[s:e] += sig[:e - s] * gl
            mixR[s:e] += sig[:e - s] * gr


def env(n, a, d, sustain=0.0, r=0.0, total=None):
    """Inviluppo semplice: attacco, decadimento esponenziale verso sustain, rilascio in coda."""
    t = np.arange(n) / SR
    e = np.where(t < a, t / max(a, 1e-6), sustain + (1 - sustain) * np.exp(-(t - a) / max(d, 1e-6)))
    if r and total:
        e *= np.clip((total + r - t) / r, 0, 1)
    return e


# ---------- gli accordi: (inizio in battiti, durata in battiti, note MIDI)
# scuro (Davide: «molto più oscura e dark»): Re minore | Si bemolle - La maggiore, la tensione armonica che torna al Re
# ancora piu' scuro (Davide): Re minore | Mi bemolle - La. Il Mi bemolle e' il secondo grado frigio, il passaggio piu'
# cupo; fra Mi bemolle e La c'e' un tritono, e il La torna al Re all'inizio del giro. Il pad un'ottava sotto.
CHORDS = [(0, 4, [38, 41, 45]),    # Re minore
          (4, 2, [39, 43, 46]),    # Mi bemolle
          (6, 2, [33, 37, 40])]    # La maggiore
ROOTS = [(0, 4, 38), (4, 2, 39), (6, 2, 33)]  # Re2, Mi bemolle2, La1

# ---------- cassa: sulle battute e sul «e» del 3, poi la compressione a pompa sul resto
kick_times = [0, 2.5, 4, 6.5]
kick = None
def make_kick():
    n = int(0.45 * SR)
    t = np.arange(n) / SR
    f = 45 + 110 * np.exp(-t / 0.03)
    ph = 2 * np.pi * np.cumsum(f) / SR
    body = np.sin(ph) * np.exp(-t / 0.22)
    click = hp(np.random.default_rng(1).standard_normal(n), 2000) * np.exp(-t / 0.004) * 0.3
    return np.tanh(1.6 * (body + click)) * 0.9
kick = make_kick()
for b in kick_times:
    place(kick, b * BEAT)
pump = np.ones(L)
for k in range(3):
    for b in kick_times:
        s = int((b * BEAT + k * LOOP) * SR)
        n = int(0.28 * SR)
        e = min(L, s + n)
        pump[s:e] = np.minimum(pump[s:e], 1 - 0.65 * np.exp(-np.arange(e - s) / SR / 0.09))

# ---------- rullante con il riverbero «gated» anni '80: sul 2 e sul 4 a meta' tempo (battiti 2 e 6)
def make_snare():
    n = int(0.5 * SR)
    t = np.arange(n) / SR
    rng = np.random.default_rng(2)
    noise = hp(lp(rng.standard_normal(n), 4500), 200)
    tone = np.sin(2 * np.pi * 190 * t) * np.exp(-t / 0.05)
    gate = np.where(t < 0.36, 1.0, np.exp(-(t - 0.36) / 0.02))
    return (noise * (0.55 * np.exp(-t / 0.05) + 0.35 * np.exp(-t / 0.25)) * gate + 0.5 * tone) * 0.55
snare = make_snare()
for b in (2, 6):
    place(snare, b * BEAT, 0.95, 1.0)

# ---------- charleston chiuso sulle crome, un poco aperto sui controtempi
def make_hat(open_):
    n = int((0.12 if open_ else 0.04) * SR)
    t = np.arange(n) / SR
    rng = np.random.default_rng(3 + open_)
    return lp(hp(rng.standard_normal(n), 6000), 9000) * np.exp(-t / (0.05 if open_ else 0.012)) * 0.07
for i in range(16):
    place(make_hat(i % 2), i * BEAT / 2, 0.8, 1.0)

# ---------- basso a sedicesimi, ottava che salta, filtro che si apre su ogni nota
bass = np.zeros(L)
for k in range(3):
    for start, dur, root in ROOTS:
        for s16 in range(int(dur * 4)):
            m = root + (12 if s16 % 8 == 6 else 0)
            n = int(SIX * SR * 0.95)
            sig = 0.6 * saw(note(m), n) + 0.4 * saw(note(m), n, 0.006)
            sig = lp(sig, 300 + 1500 * 1.0) * env(n, 0.002, 0.06, 0.35, 0.01, SIX * 0.9)
            s = int(((start + s16 / 4) * BEAT + k * LOOP) * SR)
            bass[s:s + n] += sig[:max(0, min(n, L - s))]
bass = lp(np.tanh(bass * 3.0), 900) * 0.40 * pump      # distorto e scuro
mixL += bass; mixR += bass

# ---------- sub: una sinusoide un'ottava sotto la fondamentale, scura, sotto tutto
sub = np.zeros(L)
for k in range(3):
    for start, dur, root in ROOTS:
        n = int((dur * BEAT) * SR)
        tt = np.arange(n) / SR
        s0 = int((start * BEAT + k * LOOP) * SR)
        sub[s0:s0 + n] += np.sin(2 * np.pi * note(root - 12) * (tt + start * BEAT))[:max(0, min(n, L - s0))]
sub = lp(sub, 120) * 0.28 * pump
mixL += sub; mixR += sub

# ---------- drone: un Re1 cupo che regge tutto il giro, a una frequenza che fa cicli interi nel loop (nessuno scatto)
cyc = round(note(26) * LOOP)
fd = cyc / LOOP
tl = (np.arange(L) / SR) % LOOP
drone = (2 * ((tl * fd) % 1.0) - 1) + (2 * ((tl * fd * 2) % 1.0) - 1) * 0.5
drone = lp(drone, 160) * 0.10
mixL += drone; mixR += drone

# ---------- pad: tre seghe stonate per nota, filtro scuro, a pompa con la cassa
pad = np.zeros(L); padR = np.zeros(L)
for k in range(3):
    for start, dur, notes in CHORDS:
        n = int((dur * BEAT + 0.3) * SR)
        sigL = np.zeros(n); sigR = np.zeros(n)
        for m in notes:
            f = note(m)
            sigL += saw(f, n, -0.004) + saw(f, n, 0.003, 0.3)
            sigR += saw(f, n, 0.004, 0.6) + saw(f, n, -0.002, 0.1)
        e = env(n, 0.04, 9.0, 1.0, 0.3, dur * BEAT)
        s = int((start * BEAT + k * LOOP) * SR)
        m_ = max(0, min(n, L - s))
        pad[s:s + m_] += (sigL * e)[:m_]; padR[s:s + m_] += (sigR * e)[:m_]
pad = lp(pad, 520) * 0.11 * (0.35 + 0.65 * pump); padR = lp(padR, 520) * 0.11 * (0.35 + 0.65 * pump)
mixL += pad; mixR += padR

# ---------- arpeggio a sedicesimi con eco a tempo (crome puntate), a sinistra e a destra
arp = np.zeros(L)
for k in range(3):
    for start, dur, notes in CHORDS:
        seq = [notes[0] + 24, notes[2] + 12, notes[1] + 24, notes[2] + 12]
        for s16 in range(int(dur * 4)):
            m = seq[s16 % 4]
            n = int(SIX * SR * 0.7)
            t = np.arange(n) / SR
            sig = np.sign(np.sin(2 * np.pi * note(m) * t)) * 0.5 + saw(note(m), n) * 0.5
            sig = lp(sig, 900) * env(n, 0.003, 0.05, 0.0)
            s = int(((start + s16 / 4) * BEAT + k * LOOP) * SR)
            arp[s:s + n] += sig[:max(0, min(n, L - s))]
arp *= 0.035
d = int(BEAT * 0.75 * SR)
echoL = np.zeros(L); echoR = np.zeros(L)
echoL[d:] += arp[:-d] * 0.45; echoR[2 * d:] += arp[:-2 * d] * 0.3
mixL += arp * 0.9 + echoL; mixR += arp * 0.7 + echoR

# ---------- i glitch, a tempo con il logo
# al secondo zero: un risucchio al contrario che sale dentro la battuta (negli ultimi 0,4 s del giro) e uno scatto
n = int(0.42 * SR)
t = np.arange(n) / SR
swell = hp(np.random.default_rng(9).standard_normal(n), 3000) * (t / t[-1]) ** 3 * 0.22
place(swell, LOOP - 0.42)
def stutter(at, length, slice_s, gain):
    """Ripete uno spicchio del mix in pezzi corti, con i bit tagliati: il suono del glitch."""
    for k in range(3):
        s = int((at + k * LOOP) * SR)
        ln, sl = int(length * SR), int(slice_s * SR)
        if s + ln > L:
            continue
        for ch in (mixL, mixR):
            src = ch[s:s + sl].copy()
            crushed = np.round(src * 12) / 12
            rep = np.tile(crushed, ln // sl + 1)[:ln]
            fade = np.linspace(1, 0, ln) ** 0.5
            ch[s:s + ln] = ch[s:s + ln] * (1 - gain * fade) + rep * gain * fade
stutter(0.0, 0.16, 0.022, 0.55)
stutter(G2, 0.08, 0.012, 0.45)

# ---------- l'effetto sonoro del glitch: lo stesso suono ai due glitch del logo, lungo quanto il glitch
def glitch_sfx(seed=21, dur=0.35):
    """Statico e interferenza (Davide): una radio che perde il segnale e il ronzio di un telefono vicino alle casse."""
    rng = np.random.default_rng(seed)
    n = int(dur * SR)
    t = np.arange(n) / SR
    fade = (1 - t / dur) ** 1.2 * np.clip(t / min(PRE, dur * 0.15), 0, 1)   # cresce prima del glitch (nel colpo corto quasi subito)
    # lo statico: rumore largo, con una banda che si sposta come una radio fuori frequenza
    static = rng.standard_normal(n)
    sweep = 1200 + 2600 * (0.5 + 0.5 * np.sin(2 * np.pi * 9 * t + rng.uniform(0, 6)))
    band = np.zeros(n)
    blk = int(0.005 * SR)
    for i in range(0, n, blk):                       # filtro passa-banda che segue la banda, a pezzi di 5 ms
        fc = sweep[i]
        b_, a_ = butter(2, [max(200, fc * 0.6) / (SR / 2), min(SR * 0.45, fc * 1.6) / (SR / 2)], btype='band')
        band[i:i + blk] = lfilter(b_, a_, static[max(0, i - 400):i + blk])[-len(static[i:i + blk]):]
    # i buchi del segnale: si spegne e riaccende a scatti
    gate = np.ones(n)
    g = 0
    while g < n:
        ln = int(rng.uniform(0.008, 0.03) * SR)
        if rng.random() < 0.3:
            gate[g:g + ln] = rng.uniform(0.0, 0.2)
        g += ln
    gate = lp(gate, 400)
    # l'interferenza del telefono: impulsi a 217 al secondo che ronzano
    buzz = (np.sin(2 * np.pi * 217 * t) > 0.6).astype(float) * np.sign(np.sin(2 * np.pi * 2600 * t))
    buzz *= (np.sin(2 * np.pi * 8 * t) > -0.2)       # a pacchetti, «tu-tu-tu»
    buzz = lp(buzz, 5000)
    # qualche schiocco
    clicks = np.zeros(n)
    for c in rng.integers(0, n - 50, 14):
        clicks[c:c + 40] += rng.choice([-1, 1]) * np.exp(-np.arange(40) / 6)
    mono = band * 0.55 * gate + buzz * 0.22 + clicks * 0.5
    L_ = mono + band * 0.15 * np.roll(gate, 300)
    R_ = mono + band * 0.15 * np.roll(gate, -300)
    out = []
    for ch in (L_, R_):
        # graffiante (Davide): campionamento ridotto a scatti, bit tagliati, saturazione dura
        hold = int(SR / 6000)
        ch = np.repeat(ch[::hold], hold)[:n]
        ch = np.round(np.tanh(ch * 4) * 5) / 5
        ch = hp(ch, 1200, 4)                       # niente sotto i 1200 Hz: non si fonde con il basso
        out.append(ch * fade)
    return out[0], out[1]

def place_st(sl, sr_, start, gain):
    for k in range(3):
        st = int(round((start + k * LOOP) * SR))
        e = min(L, st + len(sl))
        if e > st:
            mixL[st:e] += sl[:e - st] * gain
            mixR[st:e] += sr_[:e - st] * gain

# la musica si abbassa sotto i glitch, il basso di piu': l'effetto non ci si confonde
duck = np.ones(L)
for k in range(3):
    for at, dur in ((LOOP - PRE, 0.6 + 2 * PRE), (G2 - 0.02, 0.14)):
        s0 = int(round((at + k * LOOP) * SR)); n0 = int(dur * SR)
        e0 = min(L, s0 + n0)
        tt = np.arange(e0 - s0) / SR
        duck[s0:e0] = np.minimum(duck[s0:e0], 1 - 0.55 * (1 - tt / dur) ** 0.7)
mixL *= duck; mixR *= duck
# il suono comincia un decimo prima del glitch del logo e finisce un decimo dopo (Davide)
gl, gr = glitch_sfx(21, 0.6 + 2 * PRE)          # il primo piu' lungo
place_st(gl, gr, LOOP - PRE, 0.55)                # alla fine del giro: entra nel giro dopo
G2_PRE, G2_LEN = 0.02, 0.14        # il secondo: un colpo secco, quasi un fastidio (Davide)
gl2, gr2 = glitch_sfx(22, G2_LEN)
def drag(sig, delay=0.12, repeats=8, feedback=0.72):
    """Il trascinamento dopo il glitch (Davide): echi che si ripetono, ognuno piu' scuro e un poco piu' basso."""
    d = int(delay * SR)
    out = np.zeros(len(sig) + d * repeats)
    out[:len(sig)] += sig
    cur = sig
    for i in range(1, repeats + 1):
        x = np.arange(len(cur))
        cur = np.interp(x * 0.97, x, cur)                 # ogni eco un poco piu' basso, come un nastro che rallenta
        cur = hp(lp(cur, 9000 / (1 + 0.22 * i)), 900) * feedback   # e piu' scuro, ma sempre sopra il basso
        out[i * d:i * d + len(cur)] += cur
    return out
gl2, gr2 = drag(gl2), drag(gr2, delay=0.135)      # a destra gli echi sfasati: la coda si allarga
nn = max(len(gl2), len(gr2))
gl2, gr2 = np.pad(gl2, (0, nn - len(gl2))), np.pad(gr2, (0, nn - len(gr2)))
place_st(gl2, gr2, G2 - G2_PRE, 0.6)

# ---------- il taglio finale, a tempo con quello del video (short_content.py, CUT): Instagram a ogni ripartenza tace per
# ~190 ms, e a meta' di un suono quel buco si sente (Davide, 12/11: «si sente stacco audio»). Negli ultimi 0,18 s la
# musica rallenta come un nastro che si ferma e poi tace: la pausa di Instagram si somma a un silenzio voluto, e il giro
# riparte con il colpo e il glitch.
CUT, SIL = 0.18, 0.04
for k in range(3):
    s0 = int(round((k * LOOP + LOOP - CUT) * SR)); s1 = int(round((k * LOOP + LOOP - SIL) * SR))
    e0 = int(round((k + 1) * LOOP * SR))
    n = s1 - s0; u = np.arange(n) / n
    pos = s0 + np.cumsum((1 - u) ** 1.5)                 # il nastro rallenta fino a fermarsi
    fade = (1 - u) ** 0.6
    for ch in (mixL, mixR):
        slow = np.interp(pos, np.arange(len(ch)), ch) * fade
        ch[s0:s1] = slow
        ch[s1:e0] = 0.0
        ch[s1 - int(0.005 * SR):s1] *= np.linspace(1, 0, int(0.005 * SR))

# ---------- il giro di mezzo, saturazione leggera, volume
seg = np.stack([mixL[N:2 * N], mixR[N:2 * N]], axis=1)
seg = np.tanh(seg * 1.3) / np.tanh(1.3)
seg = seg / np.max(np.abs(seg)) * 0.63          # intorno a -11 LUFS: Instagram non lo schiaccia
with wave.open(sys.argv[1], 'wb') as wf:
    wf.setnchannels(2); wf.setsampwidth(2); wf.setframerate(SR)
    wf.writeframes((seg * 32767).astype(np.int16).tobytes())
# il controllo: il giro dopo deve cominciare identico a questo (cosi' fine->inizio e' come nella musica continua)
k = 4000
diff = max(np.abs(mixL[2 * N:2 * N + k] - mixL[N:N + k]).max(), np.abs(mixL[2 * N - k:2 * N] - mixL[3 * N - k:3 * N]).max())
print(f'differenza fra l\'inizio di due giri: {diff:.6f} (zero: il loop e\' la stessa musica continua)')
