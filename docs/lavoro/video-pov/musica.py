"""La musica del POV, generata qui: niente diritti, perche' prima non esisteva (Luca, 10/11: «fammi te una canzone
simile ma priva di diritti così siamo tranquilli»).

Uso: python3 -I musica.py <uscita.wav>

Hard dance a 140 battiti in fa minore, come «Good Love» (4A): cassa in quattro, piatti in levare, basso che rotola,
accordi a colpo; i tagli del video stanno sulla stessa griglia di mezzi battiti. La struttura segue il video:
la sveglia da sola con un tappeto e un fruscio che sale, il «drop» alla terza battuta (quando ci si alza), un crash a
ogni cambio di blocco, l'arpeggio in palestra, una pausa su «E ora…», e sul cartello finale la batteria si ferma e
resta l'ultimo accordo, che sfuma con il nero.
"""
import sys, wave
import numpy as np

SR = 48000
B = 60 / 140                     # un battito
BAR = 4 * B
rng = np.random.default_rng(7)

DROP = 2 * BAR                   # 3,43 s: la sveglia (fino a 2,95 s) e' finita, ci si alza
# Le durate vere dei cinque blocchi arrivano da fuori (python3 musica.py uscita.wav d1 d2 d3 d4 d5): i cambi di blocco,
# la palestra, la pausa su «E ora…» e il cartello finale si spostano con loro (Luca, 10/11, ha tolto 1,9 s ai blocchi 1 e 2).
DURATE = [float(x) for x in sys.argv[2:7]] if len(sys.argv) >= 7 else [20.357, 17.571, 16.714, 18.0, 21.857]
INIZI = [sum(DURATE[:i]) for i in range(5)]
BLOCCHI = INIZI[1:]                              # dove cominciano i blocchi 2, 3, 4, 5
PALESTRA = (INIZI[2], INIZI[3])
# Dentro il blocco 5: dove comincia «E ora…» (5-08) e dove entra il cartello; li calcolava unisci.sh dalla ricetta,
# finche' la musica generata e' rimasta nel montaggio (Luca l'ha scartata il 10/11).
EORA_IN_5 = float(sys.argv[7]) if len(sys.argv) >= 9 else 13.5
CARTELLO_IN_5 = float(sys.argv[8]) if len(sys.argv) >= 9 else 19.0714
_eora = round((INIZI[4] + EORA_IN_5) / BAR) * BAR
PAUSA = (_eora, _eora + 2 * BAR)                 # due battute senza cassa
FINE = INIZI[4] + CARTELLO_IN_5                  # il cartello entra, la batteria si ferma
TOT = sum(DURATE)
N = int(SR * TOT)


def mf(m):
    return 440 * 2 ** ((m - 69) / 12)


def filtro(x, lo=None, hi=None):
    """Passa-alto e passa-basso nel dominio delle frequenze: per suoni brevi basta, e scipy qui non c'e'."""
    X = np.fft.rfft(x)
    f = np.maximum(np.fft.rfftfreq(len(x), 1 / SR), 1)
    m = np.ones_like(f)
    if lo:
        m /= 1 + (lo / f) ** 4
    if hi:
        m /= 1 + (f / hi) ** 4
    return np.fft.irfft(X * m, n=len(x))


def inviluppo(n, a, d):
    t = np.arange(n) / SR
    e = np.exp(-t / d)
    if a:
        e *= np.minimum(1, t / a)
    return e


def metti(traccia, s, t0, g=1.0):
    i = int(round(t0 * SR))
    if i >= len(traccia):
        return
    j = min(len(traccia), i + len(s))
    traccia[i:j] += g * s[:j - i]


def dente(f, n, stona=0.0):
    t = np.arange(n) / SR
    return 2 * ((t * f * (1 + stona) + rng.random()) % 1) - 1


# --- gli strumenti, una volta sola ---
def cassa():
    n = int(0.45 * SR)
    t = np.arange(n) / SR
    fr = 48 + 115 * np.exp(-t / 0.025)
    k = np.sin(2 * np.pi * np.cumsum(fr) / SR) * np.exp(-t / 0.22)
    k += 0.25 * rng.standard_normal(n) * np.exp(-t / 0.002)
    return np.tanh(2.5 * k) / np.tanh(2.5)


def battimani():
    n = int(0.3 * SR)
    t = np.arange(n) / SR
    e = sum((t >= o) * np.exp(-np.maximum(t - o, 0) / 0.008) for o in (0, 0.011, 0.022))
    e = e + 0.6 * (t >= 0.03) * np.exp(-np.maximum(t - 0.03, 0) / 0.08)
    return filtro(rng.standard_normal(n) * e, lo=900, hi=4500)


def piatto(aperto):
    n = int((0.2 if aperto else 0.05) * SR)
    return filtro(rng.standard_normal(n), lo=7000) * inviluppo(n, 0.001, 0.06 if aperto else 0.012)


def crash():
    n = int(1.8 * SR)
    return filtro(rng.standard_normal(n), lo=4500) * inviluppo(n, 0.001, 0.5)


def nota_basso(m, durata):
    n = int(durata * SR)
    s = dente(mf(m), n) + dente(mf(m), n, 0.004) + 0.8 * np.sin(2 * np.pi * mf(m - 12) * np.arange(n) / SR)
    return filtro(s, hi=650) * inviluppo(n, 0.002, durata * 0.6)


def accordo_colpo(note, durata=0.32):
    n = int(durata * SR)
    s = sum(dente(mf(m), n, d) for m in note for d in (-0.006, -0.002, 0.002, 0.006))
    return filtro(s, lo=150, hi=3800) * inviluppo(n, 0.003, 0.12) / (4 * len(note))


def tappeto(note, durata, attacco=0.4):
    n = int(durata * SR)
    s = sum(dente(mf(m), n, d) + 0.5 * np.sin(2 * np.pi * mf(m) * np.arange(n) / SR)
            for m in note for d in (-0.003, 0.003))
    e = np.minimum(1, np.arange(n) / SR / attacco) * np.minimum(1, (n - np.arange(n)) / SR / 0.4)
    return filtro(s, hi=1400) * e / (3 * len(note))


def arpeggio(m, durata=B / 4 * 0.85):
    n = int(durata * SR)
    t = np.arange(n) / SR
    s = np.sign(np.sin(2 * np.pi * mf(m) * t)) * 0.6 + np.sin(2 * np.pi * mf(m) * t)
    return filtro(s, hi=5000) * inviluppo(n, 0.002, 0.05)


# Fa minore, i-VI-III-VII, due battute per accordo: Fm, Db, Ab, Eb.
ACCORDI = [(65, 68, 72), (61, 65, 68), (63, 68, 72), (63, 67, 70)]
RADICI = [41, 37, 44, 39]


def accordo_a(t):
    k = int(t // (2 * BAR)) % 4
    return ACCORDI[k], RADICI[k]


def main(uscita):
    batteria, basso, sopra, tappeti, effetti = (np.zeros(N) for _ in range(5))
    K, C, HC, HA = cassa(), battimani(), piatto(False), piatto(True)

    # L'apertura: il tappeto sull'accordo di Fa minore e un fruscio che sale fino al drop.
    metti(tappeti, tappeto(ACCORDI[0], DROP + 0.2, attacco=1.2), 0, 0.9)
    pezzi = 12
    for p in range(pezzi):
        a, b = p * DROP / pezzi, (p + 1) * DROP / pezzi
        n = int((b - a) * SR) + 200
        r = filtro(rng.standard_normal(n), lo=400 + 6000 * p / pezzi) * (0.05 + 0.6 * (p / pezzi) ** 2)
        metti(effetti, r * np.minimum(1, np.minimum(np.arange(n), n - np.arange(n)) / 200), a)

    nb = int((FINE - DROP) / B + 0.5)
    for k in range(nb):
        t = DROP + k * B
        if t >= FINE - 1e-6:
            break
        pausa = PAUSA[0] <= t < PAUSA[1]
        battuta = int((t - DROP) // BAR)
        accordo, radice = accordo_a(t)
        if not pausa:
            metti(batteria, K, t, 1.0)
            if battuta >= 4:                                  # le prime 4 battute dopo il drop: cassa e basso
                metti(batteria, HA, t + B / 2, 0.30)
                if k % 4 in (1, 3):
                    metti(batteria, C, t, 0.55)
                if PALESTRA[0] <= t < PALESTRA[1]:
                    for q in (1, 3):
                        metti(batteria, HC, t + q * B / 4, 0.18)
            # il basso che rotola: le tre sedicesime dopo la cassa
            for q in (1, 2, 3):
                metti(basso, nota_basso(radice, B / 4 * 0.85), t + q * B / 4, 0.55)
            if battuta >= 2 and k % 4 == 2:                   # un colpo d'accordo sul «e» del tre
                metti(sopra, accordo_colpo(accordo), t + B / 2, 0.9)
            if battuta >= 2 and k % 8 == 0:
                metti(sopra, accordo_colpo(accordo, 0.5), t, 0.7)
            if PALESTRA[0] <= t < PALESTRA[1]:                # l'arpeggio della palestra
                giro = [accordo[0] + 12, accordo[1] + 12, accordo[2] + 12, accordo[1] + 12]
                for q in range(4):
                    metti(sopra, arpeggio(giro[q]), t + q * B / 4, 0.22)
        else:
            if k % 8 == 0:
                metti(tappeti, tappeto(accordo, 2 * BAR, attacco=0.6), t, 0.8)

    for t in BLOCCHI:
        metti(effetti, crash(), t, 0.35)
    metti(effetti, crash(), DROP, 0.45)

    # Il finale: l'ultimo accordo di Fa minore, lungo, che sfuma con il nero.
    metti(tappeti, tappeto(ACCORDI[0], TOT - FINE + 0.5, attacco=0.05), FINE, 1.0)
    metti(sopra, accordo_colpo(ACCORDI[0], 1.2), FINE, 1.2)
    metti(basso, nota_basso(41, 1.5), FINE, 0.8)
    metti(effetti, crash(), FINE, 0.4)

    # Il «pompaggio»: basso, accordi e tappeti si abbassano a ogni colpo di cassa e risalgono.
    pompa = np.ones(N)
    t = np.arange(N) / SR
    for k in range(nb):
        tk = DROP + k * B
        if tk >= FINE or PAUSA[0] <= tk < PAUSA[1]:
            continue
        i = int(tk * SR)
        j = min(N, i + int(B * SR))
        pompa[i:j] = np.minimum(pompa[i:j], 1 - 0.65 * np.exp(-(t[i:j] - tk) / 0.09))

    mix = 0.9 * batteria + pompa * (0.55 * basso + 0.45 * sopra + 0.35 * tappeti) + 0.35 * effetti
    fade = np.ones(N)
    f0 = int((TOT - 1.6) * SR)
    fade[f0:] = np.linspace(1, 0, N - f0) ** 1.5
    mix *= fade
    mix = np.tanh(0.8 * mix / np.abs(mix).max()) / np.tanh(0.8)          # un limitatore leggero: a 1,4 schiacciava
    mix *= 10 ** (-1 / 20) / np.abs(mix).max()                            # picco a -1 dBFS
    with wave.open(uscita, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((mix * 32767).astype('<i2').tobytes())


if __name__ == '__main__':
    main(sys.argv[1])
