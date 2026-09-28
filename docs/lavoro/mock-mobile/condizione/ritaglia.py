"""Ritagli delle due foto per le schede del mockup.

Il soggetto sta a destra nella scheda: a sinistra ci sono i numeri. Le posizioni vengono dalla griglia
sulle foto originali (grid.png), in frazioni del lato. Trattamento: bianco e nero morbido, contrasto
un po' sotto l'originale come nelle prime versioni; nessun livello e nessuna tinta.
"""
from PIL import Image, ImageOps, ImageFilter, ImageEnhance

S = 'docs/lavoro/mock-mobile/condizione'  # dove scrive
U = 'originali/'  # le foto originali, fuori dal repository
W, H = 360, 230


def soften(im):
    g = ImageOps.grayscale(im)
    return ImageEnhance.Contrast(g).enhance(.9).filter(ImageFilter.GaussianBlur(.8))


def tile(src, out, subject_x, subject_at, top, height_frac):
    """subject_x: centro del soggetto nella foto; subject_at: dove deve cadere nella scheda.
    Se per metterlo li' serve piu' foto a sinistra di quella che c'e', il bordo sinistro si allunga
    con la sua copia specchiata e sfocata: sotto i numeri, e a questa intensita', non si vede."""
    im = Image.open(U + src).convert('RGB')
    w, h = im.size
    ch = int(h * height_frac)
    cw = int(ch * W / H)
    y = max(0, min(int(h * top), h - ch))
    x = int(w * subject_x - cw * subject_at)
    canvas = Image.new('RGB', (cw, ch))
    if x >= 0:
        x = min(x, w - cw)
        canvas.paste(im.crop((x, y, x + cw, y + ch)), (0, 0))
    else:
        pad = -x
        right = im.crop((0, y, cw - pad, y + ch))
        canvas.paste(right, (pad, 0))
        mirror = ImageOps.mirror(im.crop((0, y, pad, y + ch))).filter(ImageFilter.GaussianBlur(10))
        canvas.paste(mirror, (0, 0))
    print(src, (w, h), 'x', x, 'larghezza', cw, 'soggetto a', subject_at if x < 0 else round((w * subject_x - x) / cw, 2))
    g = soften(canvas.resize((W, H), Image.LANCZOS))
    g.save(f'{S}/{out}.webp', 'WEBP', quality=72)
    return g


# Corsa in pista: il corpo fra 0,25 e 0,65 in larghezza, la testa a 0,44 in altezza. Dalla testa alle
# ginocchia, e a destra nella scheda (il disegno di Luca, 28/09).
a = tile('4cd7ae47-image.jpg', 'st-tile-corsa', subject_x=.46, subject_at=.72, top=.43, height_frac=.34)
# Lo scatto: braccia da 0,25 a 0,72, testa a 0,26, ginocchia a 0,65. Dalla testa alle ginocchia.
b = tile('4fa495fa-image.jpg', 'st-tile-sprint', subject_x=.49, subject_at=.64, top=.235, height_frac=.39)

c = Image.new('L', (W * 2 + 20, H), 255)
c.paste(a, (0, 0))
c.paste(b, (W + 20, 0))
c.save(f'{S}/../st-check.png')

# Lo sfondo della carta: la pista vuota, tutta la larghezza, in bianco e nero morbido.
pista = Image.open(U + 'e4ec4577-image.jpg').convert('RGB')
pw, ph = pista.size
bh = int(pw * 600 / 716)
by = max(0, min(int(ph * .62 - bh / 2), ph - bh))
fondo = pista.crop((0, by, pw, by + bh)).resize((716, 600), Image.LANCZOS)
fondo = ImageEnhance.Contrast(ImageOps.grayscale(fondo)).enhance(.9).filter(ImageFilter.GaussianBlur(1.2))
fondo.save(f'{S}/st-bg-pista.webp', 'WEBP', quality=55)
