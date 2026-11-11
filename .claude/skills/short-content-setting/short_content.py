"""Short content setting: il video in loop di 3 secondi per i social, da una foto.

Il fumo della foto scorre lentamente e torna identico alla fine (loop senza stacchi), l'atleta resta fermo, il logo
myono e' in alto con un glitch marcato al secondo zero e uno uguale a 1,4 secondi. Le scelte, con il perche', sono
in SKILL.md accanto a questo file.

Uso:
  python short_content.py FOTO CARTELLA_USCITA --modello selfie_multiclass.tflite --logo logo.png [--sagoma sagoma.json]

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
T = 3.0                                 # il loop dura 3 secondi (Davide; per qualche ora 2)
DIST = 0.135                            # quanto scorre il fumo in un giro, in frazioni della larghezza: il video
                                        # «perfetto» dell'11/11 aveva 0,15, «abbassa di un 10%»
SWAY = 0.018                            # quanto ondeggiano le volute sul posto, in frazioni della larghezza (0,02 - 10%)
LOGO_W, LOGO_Y = 0.56, 0.075            # il logo: larghezza e distanza dall'alto, in frazioni
GLITCH = [(0.0, 0.35, 1.0),             # (quando, quanto dura, quanto forte): al secondo zero
          (1.4, 0.35, 1.0)]             # e uguale a 1,4 s, sempre (Davide); nel video «perfetto» era a 1,5
ZOOM = 1.0                              # niente zoom: si muove solo il fumo

ap = argparse.ArgumentParser()
ap.add_argument('foto')
ap.add_argument('uscita')
ap.add_argument('--modello', required=True, help='selfie_multiclass_256x256.tflite di MediaPipe')
ap.add_argument('--logo', required=True, help='il logo myono rosa-ciano in PNG con trasparenza')
ap.add_argument('--sagoma', help='JSON con la sagoma dell\'atleta, punti in frazioni del fotogramma')
ap.add_argument('--seme', type=int, default=7)
args = ap.parse_args()
os.makedirs(os.path.join(args.uscita, 'fotogrammi'), exist_ok=True)
rng = np.random.default_rng(args.seme)
N = int(FPS * T)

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
if args.sagoma:
    with open(args.sagoma) as fh:
        pts = json.load(fh)
    solid = np.zeros((h, w), np.uint8)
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
check = img.copy()
check[..., 1] = np.maximum(check[..., 1], (keep * 150).astype(np.uint8))
cv2.imwrite(os.path.join(args.uscita, 'maschera.png'), cv2.resize(check, (540, 960)))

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
vx = vx / m * 0.6 + np.sign(xx - w * 0.55) * 0.25
vy = vy / m * 0.6 - 0.55
sw1, sw2 = (noise(w * 0.3) - 0.5) * 2, (noise(w * 0.3) - 0.5) * 2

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
    k = (1 - t / dur) * power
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

# ---------- i fotogrammi: tutto e' periodico su T, quindi il fotogramma dopo l'ultimo e' il primo
for i in range(N):
    t = i / FPS
    p = t / T
    ang = 2 * np.pi * p
    sx = (sw1 * np.cos(ang) + sw2 * np.sin(ang)) * SWAY * w * moves
    sy = (sw2 * np.cos(ang) - sw1 * np.sin(ang)) * SWAY * w * moves
    # due copie del fondo sfasate di mezzo giro: ognuna ricomincia quando pesa zero, mentre l'altra e' piena
    a1, a2 = p % 1.0, (p + 0.5) % 1.0
    # le due copie si mescolano solo nei passaggi: mescolate sempre, il fumo perdeva meta' dei dettagli
    tri = 1 - abs(2 * a1 - 1)
    w1 = np.clip((tri - 0.25) / 0.5, 0, 1)
    w1 = w1 * w1 * (3 - 2 * w1)
    frame = flowed(a1, sx, sy) * w1 + flowed(a2, sx, sy) * (1 - w1)
    frame = frame * (1 - keep[..., None]) + f * keep[..., None]
    if ZOOM != 1.0:
        z = 1 + (ZOOM - 1) * (1 - np.cos(ang)) / 2
        fx, fy = w * 0.55, h * 0.47
        frame = cv2.warpAffine(frame, np.float32([[z, 0, fx * (1 - z)], [0, z, fy * (1 - z)]]), (w, h),
                               borderMode=cv2.BORDER_REFLECT)
    frame = put_logo(frame, t)
    cv2.imwrite(os.path.join(args.uscita, 'fotogrammi', f'f{i:03d}.png'),
                np.clip(frame * 255, 0, 255).astype(np.uint8))

# ---------- il controllo del loop: il passaggio dall'ultimo al primo deve valere quanto un passo qualsiasi
fr = [cv2.imread(os.path.join(args.uscita, 'fotogrammi', f'f{i:03d}.png')).astype(int) for i in (N - 2, N - 1, 0)]
band = slice(int(h * 0.2), h)                                          # sotto il logo, che al secondo zero salta
step = np.abs(fr[0][band] - fr[1][band]).mean()
wrap = np.abs(fr[1][band] - fr[2][band]).mean()
print(f'passo normale {step:.2f}, passaggio ultimo->primo {wrap:.2f} (devono essere simili)')

out = os.path.join(args.uscita, f'short-loop-{T:g}s.mp4')
subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-framerate', str(FPS),
                '-i', os.path.join(args.uscita, 'fotogrammi', 'f%03d.png'), '-c:v', 'libx264', '-pix_fmt', 'yuv420p',
                '-crf', '12', '-preset', 'slow', '-tune', 'film', '-movflags', '+faststart', out], check=True)
giri = int(round(12 / T))
subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-stream_loop', str(giri - 1), '-i', out, '-c', 'copy',
                os.path.join(args.uscita, 'short-loop-prova-12s.mp4')], check=True)
print('fatto:', out)
