"""Prepara una foto per short_content.py: l'inquadratura 9:16 a 1080x1920, il logo stampato tolto, gli oggetti
ricolorati come un riferimento, e un po' di atmosfera. Le scelte di ogni foto stanno in un JSON (esempio:
pressa.json, la foto della spinta al multipower del 12/11), cosi' la stessa foto si rifa' identica.

Uso: python prepara.py FOTO IMPOSTAZIONI.json USCITA.png

Il JSON, in pixel della foto originale:
  "ritaglio": [x0, x1]            le colonne tenute; l'altezza 9:16 manca o avanza
  "finestra": [x0, y0, x1]        in alternativa, la finestra precisa (in alto a sinistra e bordo destro): l'altezza e'
                                  il 9:16, quello che esce dalla foto si genera
  "sopra": px                     quanto della parte che manca si genera in alto (il resto in basso)
  "togli": [[x0, y0, x1, y1]]     zone con un logo stampato: i pixel colorati e il loro alone si ricostruiscono
  "ricolora": {"riferimento": [[x0, y0, x1, y1]], "oggetti": [[x0, y0, x1, y1]], "tinta": [min, max]}
                                  i pixel di quella tinta (HSV di OpenCV, 0-180) negli oggetti prendono tinta, saturazione
                                  e luminosita' mediana del riferimento; le ombre restano ombre
  "atmosfera": {"vignetta": 0..1, "contrasto": 1.x, "foschia": [B, G, R], "foschia_forza": 0..1,
                "colora": {"colore": [B, G, R], "verso": "basso", "da": 0..1, "forza": 0..1}}
                                  colora: il colore anche sul soggetto, dal lato «verso» (basso, alto, destra, sinistra)
                                  a partire da «da»; luminosita' tenuta
"""
import json
import sys

import cv2
import numpy as np

foto, imp_path, uscita = sys.argv[1:4]
with open(imp_path) as fh:
    imp = json.load(fh)
src = cv2.imread(foto)
H, W = src.shape[:2]
hsv = cv2.cvtColor(src, cv2.COLOR_BGR2HSV).astype(np.float32)

# ---------- il logo stampato: i pixel colorati e l'alone, ricostruiti dal fumo intorno. Il logo nuovo, con i glitch, lo
# mette short_content.py (Davide, 12/11: sulla foto della pressa il logo c'era gia', fermo)
# Due passi (12/11: la prima versione, un inpaint largo, lasciava blocchi grigi e una macchia, coperti nel video dal logo
# animato ma visibili nella foto statica): l'alone e' luce colorata sommata a un fondo grigio, quindi il minimo dei tre
# canali lo toglie e lascia il fumo che c'era sotto; le lettere piene si ricostruiscono dal fondo, ormai scuro e grigio.
img = src.copy()
for x0, y0, x1, y1 in imp.get('togli', []):
    r = img[y0:y1, x0:x1].astype(np.float32)
    rh = hsv[y0:y1, x0:x1]
    glow = cv2.GaussianBlur(np.clip((rh[..., 1] - 25) / 60, 0, 1), (0, 0), 2)[..., None]
    grey = np.repeat(r.min(2, keepdims=True), 3, axis=2)
    r = r * (1 - glow) + grey * glow
    letters = ((rh[..., 1] > 110) & (rh[..., 2] > 110)).astype(np.uint8)
    # l'alone vicino alle lettere e' quasi bianco, e il minimo dei canali lo lascia chiaro: con le lettere si ricostruisce
    # anche lui, o la loro sagoma resta disegnata in scuro dentro un bordo chiaro
    letters = cv2.dilate(letters, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (27, 27)))
    filled = cv2.inpaint(np.clip(r, 0, 255).astype(np.uint8), letters, 15, cv2.INPAINT_TELEA).astype(np.float32)
    soft = cv2.GaussianBlur(letters.astype(np.float32), (0, 0), 6)[..., None]
    smooth = cv2.GaussianBlur(filled, (0, 0), 5)                 # dentro, liscio come il nero intorno
    img[y0:y1, x0:x1] = np.clip(r * (1 - soft) + smooth * soft, 0, 255).astype(np.uint8)

# ---------- ricolorare: gli oggetti prendono il colore del riferimento (12/11: «i dischi stesso gradiente ciano delle
# polsiere»). La luminosita' si scala, non si copia: un disco in ombra resta piu' scuro di uno in luce
rc = imp.get('ricolora')
if rc:
    lo, hi = rc['tinta']
    def pixels(boxes):
        out = []
        for x0, y0, x1, y1 in boxes:
            r = hsv[y0:y1, x0:x1].reshape(-1, 3)
            out.append(r[(r[:, 1] > 70) & (r[:, 0] >= lo) & (r[:, 0] <= hi)])
        return np.concatenate(out)
    ref, obj = pixels(rc['riferimento']), pixels(rc['oggetti'])
    hue, sat = np.median(ref[:, 0]), np.median(ref[:, 1])
    k = np.median(ref[:, 2]) / max(np.median(obj[:, 2]), 1)
    out = cv2.cvtColor(img, cv2.COLOR_BGR2HSV).astype(np.float32)
    for x0, y0, x1, y1 in rc['oggetti']:
        r = out[y0:y1, x0:x1]
        # solo l'oggetto: il pezzo saturo piu' grande della zona, con i suoi buchi chiusi. Con la sola tinta si
        # schiariva anche il fumo ciano intorno, e si vedeva il bordo del riquadro (12/11)
        m = ((r[..., 1] > 120) & (r[..., 0] >= lo) & (r[..., 0] <= hi)).astype(np.uint8)
        m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (25, 25)))
        n, lab, st, _ = cv2.connectedComponentsWithStats(m)
        m = (lab == 1 + np.argmax(st[1:, cv2.CC_STAT_AREA])).astype(np.uint8)
        cs, _ = cv2.findContours(m, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
        m = cv2.drawContours(np.zeros_like(m), cs, -1, 1, -1)
        m = cv2.GaussianBlur(cv2.erode(m, np.ones((3, 3), np.uint8)).astype(np.float32), (0, 0), 1.5)[..., None]
        new = r.copy()
        new[..., 0] = hue
        new[..., 1] = np.minimum(r[..., 1], sat)
        new[..., 2] = np.clip(r[..., 2] * k, 0, 255)
        out[y0:y1, x0:x1] = r * (1 - m) + new * m
    img = cv2.cvtColor(out.astype(np.uint8), cv2.COLOR_HSV2BGR)
    print(f'ricolorati: tinta {hue:.0f}, saturazione {sat:.0f}, luminosita\' x{k:.2f}')

# ---------- l'inquadratura: le colonne tenute, e l'altezza che manca per il 9:16 generata riflettendo il bordo e
# sfocandolo, sempre piu' scura verso il margine (come foto-carta): su un fondo nero con il fumo non si vede come tale
if 'finestra' in imp:
    # una finestra precisa sulla foto, [x0, y0, x1] (12/11, la pressa stretta sul soggetto «taglia così»): l'altezza e'
    # quella del 9:16; quello che esce sopra o sotto la foto si genera come sotto
    x0, y0, x1 = imp['finestra']
    cw = x1 - x0
    y1 = y0 + int(round(cw * 16 / 9))
    img = img[max(y0, 0):min(y1, H), x0:x1]
    top, bot = max(0, -y0), max(0, y1 - H)
    need = top + bot
else:
    x0, x1 = imp['ritaglio']
    img = img[:, x0:x1]
    cw = x1 - x0
    need = int(round(cw * 16 / 9)) - H
    top = min(imp.get('sopra', need // 2), need) if need > 0 else 0
    bot = need - top if need > 0 else 0
if need > 0:
    # la parte generata e' lo specchio del bordo, sfocata e sempre piu' scura verso il margine; e la giunta si sfuma per
    # 50 pixel dentro la foto, o si vede la riga (12/11, in basso)
    st = np.vstack([img[:top][::-1], img, img[img.shape[0] - bot:][::-1]]).astype(np.float32)
    bl = cv2.GaussianBlur(st, (0, 0), 9)
    n_ = st.shape[0]; y = np.arange(n_, dtype=np.float32)
    wgt = np.zeros(n_, np.float32)
    if top:
        wgt = np.maximum(wgt, np.clip((top + 50 - y) / 50, 0, 1))
    if bot:
        wgt = np.maximum(wgt, np.clip((y - (n_ - bot - 50)) / 50, 0, 1))
    dark = np.ones(n_, np.float32)
    if top:
        dark[:top] = 0.35 + 0.65 * (y[:top] / top)
    if bot:
        dark[n_ - bot:] = 0.35 + 0.65 * ((n_ - 1 - y[n_ - bot:]) / bot)
    img = ((st * (1 - wgt[:, None, None]) + bl * wgt[:, None, None]) * dark[:, None, None]).astype(np.uint8)
elif need < 0:
    cut = (-need) // 2
    img = img[cut:cut + int(round(cw * 16 / 9))]
img = cv2.resize(img, (1080, 1920), interpolation=cv2.INTER_AREA)

# ---------- l'atmosfera: un po' di contrasto, una vignetta, una foschia colorata che sale dal basso (12/11: «modifica
# un po' per rendere più evocativo»)
at = imp.get('atmosfera', {})
f = img.astype(np.float32) / 255
c = at.get('contrasto', 1.0)
f = np.clip((f - 0.5) * c + 0.5, 0, 1)
yy, xx = np.mgrid[0:1920, 0:1080].astype(np.float32)
d = np.sqrt(((xx - 540) / 540) ** 2 + ((yy - 900) / 1100) ** 2)
f *= (1 - at.get('vignetta', 0.0) * np.clip(d - 0.55, 0, 1) ** 1.3)[..., None]
if 'foschia' in at:
    col = np.array(at['foschia'], np.float32) / 255
    g = np.clip((yy / 1920 - 0.55) / 0.45, 0, 1) ** 1.6 * at.get('foschia_forza', 0.3)
    f = 1 - (1 - f) * (1 - col * g[..., None])
if 'colora' in at:
    # il colore anche sul soggetto (12/11: «il gradiente deve prendere anche sul soggetto»): la foschia schiarisce solo il
    # fumo, sul corpo scuro non si vede. Qui ogni pixel tiene la sua luminosita' e prende il colore, sempre di piu' verso
    # il lato scelto: una luce colorata che entra da li', su fumo, panca e atleta insieme
    cl = at['colora']
    col = np.array(cl['colore'], np.float32) / 255
    lum_col = 0.114 * col[0] + 0.587 * col[1] + 0.299 * col[2]
    L = (0.114 * f[..., 0] + 0.587 * f[..., 1] + 0.299 * f[..., 2])[..., None]
    tinted = np.clip(L * col / lum_col, 0, 1)
    # da dove entra il colore: «basso» (sale), «destra» o «sinistra» (dal lato), «alto» (scende). Sulla pressa, dopo averlo
    # visto dal basso: «deve prendere lato dx» (12/11)
    pos = {'basso': yy / 1920, 'alto': 1 - yy / 1920, 'destra': xx / 1080, 'sinistra': 1 - xx / 1080}[cl.get('verso', 'basso')]
    g = np.clip((pos - cl.get('da', 0.4)) / (1 - cl.get('da', 0.4)), 0, 1) ** 1.2 * cl.get('forza', 0.5)
    f = f * (1 - g[..., None]) + tinted * g[..., None]
cv2.imwrite(uscita, np.clip(f * 255, 0, 255).astype(np.uint8))
print('fatto:', uscita)
