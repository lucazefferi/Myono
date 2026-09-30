"""Le foto delle carte «In programma · oggi» (29/09): una per disciplina, tutte 480 x 282, in bianco e nero,
scure, con il nero che a sinistra prende il posto dello sfondo. Come schede-palestra.webp per la palestra.

Uso:  python3 foto-oggi.py CARTELLA_ORIGINALI static/img/home
Gli originali sono le foto di Luca (corsa in pista) e quelle che ha mandato il 29/09 (wall ball per Hyrox, squat per
CrossFit, nuotatore, camminata sul tapis roulant), e dal 30/09 la padella della carta «Dettagli alimentazione»: cambiare un
ritaglio vuol dire cambiare i numeri qui sotto. Serve numpy e Pillow.

Corsa: figura intera con il muro e la pista a sinistra, la corridora dietro coperta. Le altre: l'inquadratura intera, tagliata
alla forma della carta (1,7 per 1). Tutte con una vignetta e una curva che spinge il fondo verso il nero, cosi'
restano scure anche dove l'originale e' chiaro (l'acqua del nuoto)."""
import sys
import numpy as np
from PIL import Image, ImageOps

W, H = 480, 282


def tone(g, gamma, gain):
    return gain * np.power(np.clip(g, 0, 1), gamma)


def finish(g, out, fade=.42, floor=.05):
    """g: grigi in [0,1], forma (H, W). Nero a sinistra (sfuma sul primo `fade`) e un poco in basso."""
    yy, xx = np.mgrid[0:H, 0:W]
    t = np.clip(xx / (fade * W), 0, 1)
    g = g * (t * t * (3 - 2 * t))
    g = g * np.clip((H - yy) / (.14 * H), floor, 1)
    Image.fromarray((np.clip(g, 0, 1) * 255).astype(np.uint8), 'L').convert('RGB').save(out, 'WEBP', quality=78, method=6)


def landscape(src, box, gamma, gain, vig, cx, cy, out):
    im = Image.open(src).convert('RGB').crop(box).resize((W, H), Image.LANCZOS)
    g = tone(np.asarray(ImageOps.grayscale(im)).astype(float) / 255, gamma, gain)
    yy, xx = np.mgrid[0:H, 0:W]
    d = np.sqrt(((xx - cx * W) / (.55 * W)) ** 2 + ((yy - cy * H) / (.75 * H)) ** 2)
    g = g * np.clip(1 - vig * np.clip(d - .5, 0, 1) / .7, .18, 1)
    finish(g, out)


def run(src, out):
    """La corsa e' un ritaglio (1290 x 1110: tutta la larghezza della foto, cosi' c'e' la pista e il muro anche a sinistra
    della figura, e la sfumatura verso il colore della carta ha qualcosa da sfumare) messo a destra di una tela nera."""
    im = Image.open(src).convert('RGB').crop((0, 900, 1290, 2010))
    h = H
    w = int(im.width * h / im.height)
    im = im.resize((w, h), Image.LANCZOS)
    g = tone(np.asarray(ImageOps.grayscale(im)).astype(float) / 255, 1.45, .66)
    yy, xx = np.mgrid[0:h, 0:w]
    d = np.sqrt(((xx - .56 * w) / (.42 * w)) ** 2 + ((yy - .53 * h) / (.62 * h)) ** 2)
    g *= np.clip(1 - .9 * np.clip(d - .55, 0, 1) / .6, .10 / .66, 1)
    # la corridora dietro: una macchia scura e sfumata, sopra di lei ma non sul piede della figura
    d2 = np.sqrt(((xx - .30 * w) / (.075 * w)) ** 2 + ((yy - .765 * h) / (.19 * h)) ** 2)
    g *= np.clip((d2 - .6) / .5, 0, 1) * .98 + .02
    canvas = np.zeros((H, W))
    canvas[:, W - w:] = g
    # il bordo sinistro del ritaglio non deve fare un gradino: sfuma su un terzo della sua larghezza
    t = np.clip((xx / (.5 * w)), 0, 1)
    canvas[:, W - w:] *= t * t * (3 - 2 * t)
    finish(canvas, out, fade=.12)


if __name__ == '__main__':
    src, dst = sys.argv[1], sys.argv[2]
    run(f'{src}/corsa.jpg', f'{dst}/corsa-oggi.webp')
    landscape(f'{src}/hyrox.jpg', (114, 0, 1408, 768), 1.5, .8, .8, .55, .5, f'{dst}/hyrox-oggi.webp')
    landscape(f'{src}/crossfit.jpg', (54, 0, 1354, 768), 1.4, .95, .8, .5, .5, f'{dst}/crossfit-oggi.webp')
    landscape(f'{src}/nuoto.jpg', (102, 0, 1408, 768), 1.7, .72, .8, .7, .5, f'{dst}/nuoto-oggi.webp')
    landscape(f'{src}/camminata.jpg', (100, 0, 1408, 768), 1.8, .85, .85, .6, .5, f'{dst}/camminata-oggi.webp')
    landscape(f'{src}/alimentazione.jpg', (100, 0, 1408, 768), 1.7, .85, .8, .63, .5, f'{dst}/alimentazione-oggi.webp')
