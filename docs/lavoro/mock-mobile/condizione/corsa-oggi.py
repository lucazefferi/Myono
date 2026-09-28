"""La foto della carta «In programma · oggi» di una corsa (29/09): figura intera, bianco e nero, il fondo
spinto verso il nero, il bordo sinistro sfumato in trasparenza. Come schede-palestra.webp per la palestra.

Uso:  python3 corsa-oggi.py ORIGINALE.jpg static/img/home/corsa-oggi.webp
L'originale e' la foto di Luca in pista (1290 x 2280, in piedi, con il cielo sopra): la figura va da circa
y=990 a y=1980, e il ritaglio la prende dalla testa alle scarpe con un po' d'aria.
Serve numpy e Pillow."""
import sys
import numpy as np
from PIL import Image, ImageOps

SRC, OUT = sys.argv[1], sys.argv[2]
X0, X1, Y0, Y1 = 180, 1010, 900, 2010     # il ritaglio: 830 x 1110, dalla testa alle scarpe
W, H = 360, 481                           # a 2x per una colonna di 180 punti


def build():
    im = Image.open(SRC).convert('RGB').crop((X0, Y0, X1, Y1)).resize((W, H), Image.LANCZOS)
    g = np.asarray(ImageOps.grayscale(im)).astype(float) / 255
    g = .66 * np.power(np.clip(g, 0, 1), 1.45)            # piu' scuro e piu' duro: il fondo va verso il nero
    yy, xx = np.mgrid[0:H, 0:W]
    # una vignetta ellittica intorno alla figura: fuori si scurisce (il nero che poi la maschera del foglio di
    # stile porta nel colore della carta)
    d = np.sqrt(((xx - .56 * W) / (.42 * W)) ** 2 + ((yy - .53 * H) / (.62 * H)) ** 2)
    g *= np.clip(1 - .9 * np.clip(d - .55, 0, 1) / .6, .10 / .66, 1)
    # la corridora dietro: una macchia scura e sfumata, sopra di lei ma non sul piede della figura
    d2 = np.sqrt(((xx - .235 * W) / (.085 * W)) ** 2 + ((yy - .69 * H) / (.105 * H)) ** 2)
    g *= np.clip((d2 - .6) / .5, 0, 1) * .9 + .1
    # il bordo sinistro sfuma in trasparenza su quasi mezza larghezza, e un poco in basso
    t = np.clip(xx / (.46 * W), 0, 1)
    a = t * t * (3 - 2 * t) * np.clip((H - yy) / (.12 * H), 0, 1)
    rgba = np.dstack([g * 255] * 3 + [a * 255]).astype(np.uint8)
    Image.fromarray(rgba, 'RGBA').save(OUT, 'WEBP', quality=78, method=6)


if __name__ == '__main__':
    build()
