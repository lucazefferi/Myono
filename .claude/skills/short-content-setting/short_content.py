"""Short content setting: il video in loop di 4 secondi per i social, da una foto.

Il fumo della foto scorre lentamente e torna identico alla fine (loop senza stacchi), l'atleta resta fermo e il fumo sopra
il corpo ondeggia appena; il logo myono e' in alto con un glitch lungo al secondo zero e uno cortissimo a 3 secondi, a
tempo con la musica (musica.py, 120 BPM: 4 secondi sono due battute). Le scelte, con il perche', sono in SKILL.md.

Uso:
  python short_content.py FOTO CARTELLA_USCITA --modello selfie_multiclass.tflite --logo logo.png
                          [--sagoma sagoma.json] [--musica musica.wav]

--sagoma: un JSON con la sagoma dell'atleta, una lista di punti [x, y] in frazioni del fotogramma 1080x1920 (0..1).
Senza, la sagoma la cerca il modello: su una foto stilizzata trova solo pezzi dell'atleta, quindi si guarda sempre
`maschera.png` prima di mandare il video.
"""
import argparse
import json
import os
import subprocess

import cv2
import numpy as np

# ---------- le impostazioni decise (Davide, 11/11)
OUT_W, OUT_H, FPS = 1080, 1920, 30      # verticale per i social
T = 8 * 60 / 120                        # 4 s: due battute a 120 BPM, come musica.py (Davide, 11/11; prima 3 s, e per qualche ora 2)
DIST = 0.16                            # quanto scorre il fumo in un giro, in frazioni della larghezza: il video
                                        # «perfetto» dell'11/11 aveva 0,15, «abbassa di un 10%»
SWAY = 0.018                            # quanto ondeggiano le volute sul posto, in frazioni della larghezza (0,02 - 10%)
LOGO_W, LOGO_Y = 0.56, 0.13             # il logo: larghezza e distanza dall'alto, in frazioni. Al 7,5% la scritta «Reels»
                                        # e la barra in alto di Instagram lo coprivano (Davide, 12/11, dal reel pubblicato)
GLITCH = [(0.0, 0.60, 1.0),             # (quando, quanto dura, quanto forte): al secondo zero, lungo
          (6 * 60 / 120, 0.12, 1.0)]    # al 75% del giro (3 s), sul rullante della musica, cortissimo: «quasi un fastidio»
                                        # (Davide). Musica.py ha gli stessi due tempi: chi cambia qui cambia anche li'
ZOOM = 1.0                              # niente zoom: si muove solo il fumo
CUT = 0.18                              # il taglio finale: negli ultimi 0,18 s l'immagine e la musica si rompono. Instagram
                                        # a ogni ripartenza si ferma ~190 ms (audio muto, immagine ferma): cosi' la pausa cade
                                        # dentro un taglio voluto e non a meta' del suono (Davide, 12/11: «si sente stacco»)

ap = argparse.ArgumentParser()
ap.add_argument('foto')
ap.add_argument('uscita')
ap.add_argument('--modello', required=True, help='selfie_multiclass_256x256.tflite di MediaPipe')
ap.add_argument('--logo', required=True, help='il logo myono rosa-ciano in PNG con trasparenza')
ap.add_argument('--sagoma', help='JSON con la sagoma dell\'atleta, punti in frazioni del fotogramma')
ap.add_argument('--musica', help='il WAV di musica.py, da montare sotto il video')
ap.add_argument('--seme', type=int, default=7)
args = ap.parse_args()
os.makedirs(os.path.join(args.uscita, 'fotogrammi'), exist_ok=True)
rng = np.random.default_rng(args.seme)
N = int(round(FPS * T))

# ---------- la foto a 1080 di larghezza, tagliata a 1920 di altezza al centro
src = cv2.imread(args.foto)
img = cv2.resize(src, (OUT_W, int(round(src.shape[0] * OUT_W / src.shape[1]))), interpolation=cv2.INTER_LANCZOS4)
if img.shape[0] < OUT_H:
    img = cv2.resize(src, (int(round(src.shape[1] * OUT_H / src.shape[0])), OUT_H), interpolation=cv2.INTER_LANCZOS4)
    left = (img.shape[1] - OUT_W) // 2
    img = img[:, left:left + OUT_W]
top = (img.shape[0] - OUT_H) // 2
img = img[top:top + OUT_H]
h, w = img.shape[:2]
f = img.astype(np.float32) / 255

# ---------- l'atleta: resta fermo
# --sagoma e' una lista di punti (l'atleta, 11/11) oppure {"fermi": [poligoni], "ondeggia": false}: piu' poligoni per
# le foto con un attrezzo dietro il fumo (la pressa al multipower, 12/11: montanti, bilanciere e dischi non si piegano)
ONDEGGIA = True
VELO = None
if args.sagoma:
    with open(args.sagoma) as fh:
        sg = json.load(fh)
    polys = sg['fermi'] if isinstance(sg, dict) else [sg]
    ONDEGGIA = sg.get('ondeggia', True) if isinstance(sg, dict) else True
    VELO = sg.get('velo') if isinstance(sg, dict) else None
    solid = np.zeros((h, w), np.uint8)
    for pts in polys:                   # uno alla volta: in una sola chiamata fillPoly svuota dove i poligoni si sovrappongono
        cv2.fillPoly(solid, [np.int32([(x * w, y * h) for x, y in pts])], 1)
else:
    import mediapipe as mp
    from mediapipe.tasks import python as mpt
    from mediapipe.tasks.python import vision
    seg = vision.ImageSegmenter.create_from_options(vision.ImageSegmenterOptions(
        base_options=mpt.BaseOptions(model_asset_path=args.modello), output_confidence_masks=True))
    res = seg.segment(mp.Image(image_format=mp.ImageFormat.SRGB, data=cv2.cvtColor(img, cv2.COLOR_BGR2RGB)))
    person = cv2.resize(1.0 - res.confidence_masks[0].numpy_view().astype(np.float32), (w, h))
    solid = (person > 0.5).astype(np.uint8)
    solid = cv2.morphologyEx(solid, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (31, 31)))
    n, lab, stats, _ = cv2.connectedComponentsWithStats(solid)
    if n > 1:
        solid = (lab == 1 + np.argmax(stats[1:, cv2.CC_STAT_AREA])).astype(np.uint8)
    pad = cv2.copyMakeBorder(1 - solid, 1, 1, 1, 1, cv2.BORDER_CONSTANT, value=1)
    cv2.floodFill(pad, None, (0, 0), 2)
    solid = np.where(pad[1:-1, 1:-1] == 1, 1, solid).astype(np.uint8)
keep = cv2.GaussianBlur(cv2.dilate(solid, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (25, 25))).astype(np.float32),
                        (0, 0), 12)
# il fumo sopra il corpo (gamba e fianco, Davide: «anima un pochino anche il fumo su gamba e fianco»): solo un ondeggiare
# sul posto di una decina di pixel, nessuno scorrimento (scorrendo, le due copie del loop sdoppierebbero il corpo), e solo
# dove sopra il corpo c'e' fumo; testa e cappellino, calza, scarpa e mani restano fermi
BODY_SWAY = 12
SHARP = 0.0   # contrasto locale sul fumo che si muove: zero, morbido (Davide: «va bene morbido il fumo, anzi meglio»)
lum_b = cv2.GaussianBlur(cv2.cvtColor(img, cv2.COLOR_BGR2GRAY).astype(np.float32) / 255, (0, 0), 6)
smokeness = np.clip((lum_b - 0.10) / 0.25, 0, 1)
hsv0 = cv2.cvtColor(img, cv2.COLOR_BGR2HSV)
vivid0 = cv2.dilate(((hsv0[..., 1] > 160) & (hsv0[..., 2] > 150)).astype(np.uint8), np.ones((21, 21), np.uint8))
yy0, xx0 = np.mgrid[0:h, 0:w]
still = (vivid0 > 0) | ((yy0 < h * 0.44) & (xx0 > w * 0.40)) | ((yy0 > h * 0.68) & (xx0 > w * 0.45))
# dove c'e' un bordo netto (il contorno del braccio, della gamba) l'ondeggiare si spegne: si muove il velo, non il corpo
lg = cv2.GaussianBlur(cv2.cvtColor(img, cv2.COLOR_BGR2GRAY).astype(np.float32) / 255, (0, 0), 2)
edge = np.sqrt(cv2.Sobel(lg, cv2.CV_32F, 1, 0, ksize=3) ** 2 + cv2.Sobel(lg, cv2.CV_32F, 0, 1, ksize=3) ** 2)
calm = cv2.GaussianBlur(np.clip(1.6 - cv2.dilate(edge, np.ones((7, 7), np.uint8)) / 0.12, 0, 1), (0, 0), 4)
body_w = cv2.GaussianBlur((cv2.erode(solid, np.ones((9, 9), np.uint8)) * smokeness * (~still) * calm).astype(np.float32), (0, 0), 15)
if not ONDEGGIA:                                # sopra un attrezzo il fumo non ondeggia: piegherebbe le sbarre
    body_w = np.zeros_like(body_w)
check = img.copy()
check[..., 1] = np.maximum(check[..., 1], (keep * 150).astype(np.uint8))
cv2.imwrite(os.path.join(args.uscita, 'maschera.png'), cv2.resize(check, (540, 960)))
cv2.imwrite(os.path.join(args.uscita, 'corpo-mosso.png'), cv2.resize((body_w * 255).astype(np.uint8), (540, 960)))

# ---------- il fondo senza l'atleta: il buco si riempie di fumo, cosi' la deformazione non trascina pezzi di lui
# a piena risoluzione e solo sotto l'atleta: a meta' risoluzione e con 30 pixel di margine il bordo intorno al corpo
# perdeva tre quarti della nitidezza (misurato l'11/11)
hole = cv2.dilate(solid, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (15, 15)))
plate = cv2.inpaint(img, hole, 15, cv2.INPAINT_TELEA).astype(np.float32) / 255
hb = cv2.GaussianBlur(hole.astype(np.float32), (0, 0), 2)[..., None]
bgplate = f * (1 - hb) + plate * hb
# si muove il fumo: le zone chiare o colorate; il nero e il pavimento poco
lum = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY).astype(np.float32) / 255
moves = np.clip((cv2.GaussianBlur(lum, (0, 0), 8) - 0.05) / 0.25, 0, 1) * (1 - keep)
moves[int(h * 0.9):] *= np.linspace(1, 0.2, h - int(h * 0.9))[:, None]

# ---------- il flusso: lento, verso l'alto e un poco in fuori, con volute
def noise(scale_px):
    sh = (int(h / scale_px) + 3, int(w / scale_px) + 3)
    return cv2.resize(rng.random(sh).astype(np.float32), (w, h), interpolation=cv2.INTER_CUBIC)
pot = cv2.GaussianBlur(noise(w * 0.45) + 0.5 * noise(w * 0.2), (0, 0), 6)
vx = cv2.Sobel(pot, cv2.CV_32F, 0, 1, ksize=5)
vy = -cv2.Sobel(pot, cv2.CV_32F, 1, 0, ksize=5)
m = np.percentile(np.sqrt(vx * vx + vy * vy), 95) + 1e-6
yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
# in fuori dal centro, con il cambio di verso graduale: con np.sign il fumo si strappava al 55% della
# larghezza e lasciava una riga verticale (Davide, 12/11, nell'anteprima di Instagram)
vx = vx / m * 0.6 + np.tanh((xx - w * 0.55) / (w * 0.06)) * 0.25
vy = vy / m * 0.6 - 0.55
sw1, sw2 = (noise(w * 0.3) - 0.5) * 2, (noise(w * 0.3) - 0.5) * 2

# ---------- il velo (12/11, la pressa: «velo di fumo davanti»): dove tutto e' fermo, un fumo che passa davanti. La trama e'
# il fumo vero della foto (le zone chiare e poco sature fuori dalle sagome), ripetuta piu' in basso dove manca; si muove
# con lo stesso flusso e lo stesso loop, ma senza zone ferme; prende il colore del fumo vicino; il viso resta libero
if VELO:
    hsv_v = cv2.cvtColor(img, cv2.COLOR_BGR2HSV).astype(np.float32) / 255
    # il fumo e' chiaro e poco saturo; quello gia' colorato (il ciano della pressa) e' saturo a meta': si tiene anche lui
    smoke = np.clip((hsv_v[..., 2] - 0.18) / 0.5, 0, 1) * np.clip(1.3 - hsv_v[..., 1] * 1.4, 0, 1) * (1 - keep)
    tex = smoke.copy()
    for dy, k in VELO.get('ripeti', [[550, 1.0], [1000, 0.8]]):
        tex = np.maximum(tex, np.roll(smoke, int(dy), axis=0) * k * (yy0 >= dy))
    tex = cv2.GaussianBlur(tex.astype(np.float32), (0, 0), 1.5)
    smoke_col = cv2.GaussianBlur(f * smoke[..., None], (0, 0), 60) / (cv2.GaussianBlur(smoke, (0, 0), 60)[..., None] + 1e-3)
    smoke_col = np.clip(smoke_col / (smoke_col.max(2, keepdims=True) + 1e-3) * 0.85, 0, 1)
    free = np.zeros((h, w), np.uint8)
    for pts in VELO.get('libera', []):
        cv2.fillPoly(free, [np.int32([(x * w, y * h) for x, y in pts])], 1)
    velo_w = cv2.GaussianBlur(keep * (1 - free), (0, 0), 25) * VELO.get('forza', 0.35)
    cv2.imwrite(os.path.join(args.uscita, 'velo.png'), cv2.resize(np.hstack([tex, velo_w / max(velo_w.max(), 1e-3)]) * 255, (1080, 960)).astype(np.uint8))


def veiled(phase):
    """La trama del velo spostata lungo il flusso, dappertutto (le zone ferme qui non contano)."""
    d = phase * DIST * w
    return cv2.remap(tex, (xx - vx * d).astype(np.float32), (yy - vy * d).astype(np.float32), cv2.INTER_CUBIC,
                     borderMode=cv2.BORDER_REFLECT)


def flowed(phase, sx, sy):
    """Il fondo spostato lungo il flusso di phase (0..1) del tragitto, piu' l'ondeggiare del momento."""
    d = phase * DIST * w * moves
    return cv2.remap(bgplate, (xx - vx * d - sx).astype(np.float32), (yy - vy * d - sy).astype(np.float32),
                     cv2.INTER_CUBIC, borderMode=cv2.BORDER_REFLECT)

# ---------- il logo
logo = cv2.imread(args.logo, cv2.IMREAD_UNCHANGED)
ys, xs = np.where(logo[..., 3] > 0)
logo = logo[ys.min():ys.max() + 1, xs.min():xs.max() + 1]
lw = int(w * LOGO_W)
logo = cv2.resize(logo, (lw, int(logo.shape[0] * lw / logo.shape[1])), interpolation=cv2.INTER_AREA)
lh = logo.shape[0]
lx, ly = (w - lw) // 2, int(h * LOGO_Y)
lrgb = logo[..., :3].astype(np.float32) / 255
la = logo[..., 3].astype(np.float32) / 255
halo = np.zeros((h, w), np.float32); halo[ly:ly + lh, lx:lx + lw] = la
halo = np.clip(cv2.GaussianBlur(halo, (0, 0), 18) * 2.2, 0, 1)[..., None]
glowcol = np.zeros((h, w, 3), np.float32); glowcol[ly:ly + lh, lx:lx + lw] = lrgb
glowcol = cv2.GaussianBlur(glowcol, (0, 0), 18)
full = np.zeros((h, w, 3), np.float32); A = np.zeros((h, w), np.float32)
full[ly:ly + lh, lx:lx + lw] = lrgb * la[..., None]; A[ly:ly + lh, lx:lx + lw] = la

def put_logo(frame, t):
    start, dur, power = max((g for g in GLITCH if g[0] <= t), key=lambda g: g[0])
    t = t - start
    out = 1 - (1 - frame) * (1 - glowcol * halo * (0.35 + 0.65 * min(power, 1.0) * np.exp(-t / 0.35)))
    if t >= dur:
        return out * (1 - A[..., None]) + full
    return logo_glitch(out, (1 - t / dur) * power)


def logo_glitch(out, k):
    """Il logo rotto con forza k (0..1) sopra il fotogramma out."""
    s_ = max(1, int(16 * k))
    red = np.roll(full, -s_, axis=1) * np.array([0, 0, 1], np.float32)   # una copia rossa a sinistra
    cyan = np.roll(full, s_, axis=1) * np.array([1, 1, 0], np.float32)   # una ciano a destra, sommate come luce
    ghost = 1 - (1 - red) * (1 - cyan)
    main, mA = full.copy(), A.copy()
    for _ in range(5):                                                   # strisce orizzontali che scivolano
        y0 = ly + int(rng.integers(0, lh - 8)); y1 = min(ly + lh, y0 + int(rng.integers(5, max(8, lh // 4))))
        dx = int(rng.integers(-28, 29) * k)
        main[y0:y1] = np.roll(main[y0:y1], dx, axis=1); mA[y0:y1] = np.roll(mA[y0:y1], dx, axis=1)
        ghost[y0:y1] = np.roll(ghost[y0:y1], dx, axis=1)
    flicker = 0.35 if rng.random() < 0.3 * k else 1.0
    out = 1 - (1 - out) * (1 - ghost * min(0.95, 0.9 * k))
    return np.clip(out * (1 - (mA * flicker)[..., None]) + main * flicker, 0, 1)

def cut(frame, t):
    """Gli ultimi CUT secondi del giro: tutta l'immagine si spezza (rosso e blu che si separano, strisce che scivolano,
    un po' di buio) e il logo e' gia' nel glitch che continua al secondo zero. Instagram si ferma su uno di questi
    fotogrammi: la pausa sembra parte del glitch."""
    u = (t - (T - CUT)) / CUT
    k = 0.6 + 0.4 * u
    f = frame.copy()
    s_ = int(6 + 10 * u)
    f[..., 2] = np.roll(frame[..., 2], -s_, axis=1)
    f[..., 0] = np.roll(frame[..., 0], s_, axis=1)
    for _ in range(7):
        y0 = int(rng.integers(0, h - 20)); y1 = min(h, y0 + int(rng.integers(10, 90)))
        f[y0:y1] = np.roll(f[y0:y1], int(rng.integers(-40, 41) * k), axis=1)
    f *= 1 - 0.25 * u
    out = 1 - (1 - f) * (1 - glowcol * halo * (0.35 + 0.65 * k))
    return logo_glitch(out, k)


# ---------- i fotogrammi: tutto e' periodico su T, quindi il fotogramma dopo l'ultimo e' il primo
smoke = {}
for i in range(N):
    t = i / FPS
    p = t / T
    ang = 2 * np.pi * p
    sx = (sw1 * np.cos(ang) + sw2 * np.sin(ang)) * SWAY * w * moves
    sy = (sw2 * np.cos(ang) - sw1 * np.sin(ang)) * SWAY * w * moves
    # il movimento del video «perfetto», com'era (Davide: «all'inizio era perfetto il loop del fumo»): due copie del fondo
    # sfasate di mezzo giro, con il passaggio lento e continuo; ognuna ricomincia quando pesa zero, mentre l'altra e' piena
    a1, a2 = p % 1.0, (p + 0.5) % 1.0
    w1 = 1 - abs(2 * a1 - 1)
    frame = flowed(a1, sx, sy) * w1 + flowed(a2, sx, sy) * (1 - w1)
    bx = (sw1 * np.cos(ang) + sw2 * np.sin(ang)) * BODY_SWAY * body_w
    by = (sw2 * np.cos(ang) - sw1 * np.sin(ang)) * BODY_SWAY * body_w
    body = cv2.remap(f, (xx - bx).astype(np.float32), (yy - by).astype(np.float32), cv2.INTER_CUBIC,
                     borderMode=cv2.BORDER_REFLECT)
    # le tre copie mescolate ammorbidiscono: un po' di contrasto locale, solo sul fumo che si muove, riporta il dettaglio
    if SHARP:
        soft = cv2.GaussianBlur(frame, (0, 0), 1.6)
        frame = np.clip(frame + SHARP * (frame - soft) * moves[..., None], 0, 1)
    frame = frame * (1 - keep[..., None]) + body * keep[..., None]
    if VELO:
        v = veiled(a1) * w1 + veiled(a2) * (1 - w1)
        al = (np.clip(v, 0, 1) * velo_w)[..., None]
        frame = frame * (1 - al) + smoke_col * al
    if ZOOM != 1.0:
        z = 1 + (ZOOM - 1) * (1 - np.cos(ang)) / 2
        fx, fy = w * 0.55, h * 0.47
        frame = cv2.warpAffine(frame, np.float32([[z, 0, fx * (1 - z)], [0, z, fy * (1 - z)]]), (w, h),
                               borderMode=cv2.BORDER_REFLECT)
    if i in (N - 2, N - 1, 0):
        smoke[i] = frame.copy()                       # il fumo prima del logo e del taglio, per il controllo del loop
    frame = cut(frame, t) if t >= T - CUT else put_logo(frame, t)
    cv2.imwrite(os.path.join(args.uscita, 'fotogrammi', f'f{i:03d}.png'),
                np.clip(frame * 255, 0, 255).astype(np.uint8))

# ---------- il controllo del loop: il passaggio dall'ultimo al primo deve valere quanto un passo qualsiasi. Si misura
# sul fumo prima del logo e del taglio finale, che saltano di proposito
fr = [smoke[i] * 255 for i in (N - 2, N - 1, 0)]
band = slice(int(h * 0.25), h)
step = np.abs(fr[0][band] - fr[1][band]).mean()
wrap = np.abs(fr[1][band] - fr[2][band]).mean()
print(f'passo normale {step:.2f}, passaggio ultimo->primo {wrap:.2f} (devono essere simili)')

out = os.path.join(args.uscita, f'short-loop-{T:g}s.mp4')
muto = os.path.join(args.uscita, 'senza-audio.mp4') if args.musica else out
subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-framerate', str(FPS),
                '-i', os.path.join(args.uscita, 'fotogrammi', 'f%03d.png'), '-c:v', 'libx264', '-pix_fmt', 'yuv420p',
                '-crf', '12', '-preset', 'slow', '-tune', 'film', '-movflags', '+faststart', muto], check=True)
if args.musica:
    # la musica dura esattamente un giro (musica.py): sotto il video, e nella prova di quattro giri ripetuta con lui
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', muto, '-i', args.musica, '-map', '0:v', '-map', '1:a',
                    '-c:v', 'copy', '-c:a', 'aac', '-b:a', '256k', '-shortest', '-movflags', '+faststart', out], check=True)
giri = 4
prova = os.path.join(args.uscita, f'short-loop-prova-{giri * T:g}s.mp4')
if args.musica:
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-stream_loop', str(giri - 1), '-i', muto,
                    '-stream_loop', str(giri - 1), '-i', args.musica, '-map', '0:v', '-map', '1:a', '-c:v', 'copy',
                    '-c:a', 'aac', '-b:a', '256k', '-t', f'{giri * T:g}', '-movflags', '+faststart', prova], check=True)
else:
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-stream_loop', str(giri - 1), '-i', out, '-c', 'copy', prova],
                   check=True)
print('fatto:', out)
