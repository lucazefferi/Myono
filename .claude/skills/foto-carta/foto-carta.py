#!/usr/bin/env python3
"""Prepara una foto per la carta di una disciplina sulla Home (skill foto-carta).

Uso: python3 foto-carta.py ORIGINALE TESTA_Y PIEDI_Y CENTRO_X NOME
     python3 foto-carta.py ORIGINALE --viso TESTA_Y MENTO_Y CENTRO_X NOME   (un primo piano: il viso alto il 16%)
     python3 foto-carta.py ORIGINALE --fino-a TESTA_Y FONDO_Y CENTRO_X NOME (dalla testa a FONDO_Y nella carta chiusa)
     python3 foto-carta.py --solo-sfumatura FOTO_480x282 NOME   (una foto senza originale: solo la sfumatura standard)
  TESTA_Y, PIEDI_Y, CENTRO_X: in pixel dell'originale (la cima della testa, la suola, il centro del busto).
  NOME: il file che esce in src/main/resources/static/img/home/NOME.webp (sempre un nome nuovo: cache di un anno).

L'inquadratura e' quella che regge nelle due carte (misurata il 03/10): la foto sta a destra, larga l'86% della carta,
e il foglio di stile la sfuma con un'ellisse che parte dall'angolo in alto a destra. Dal 03/10 la foto e' alta 125 punti in
ogni carta (una misura sola: «le card messe una sopra l'altra non risultino diverse»): una seduta chiusa ne mostra la meta'
alta, la gara tutto. Quindi:
  - il soggetto al 72% della larghezza: nella carta all'81%, fra la fine del nome e la freccia (che sta all'88% della
    foto); al 76% toccava la freccia, al 65% restava nella sfumatura;
  - la cima della testa al 12% dell'altezza, e i fianchi al 58%: dalla testa ai fianchi nella carta bassa;
  - mai una striscia vuota a destra: se la foto non arriva al bordo si ingrandisce, il soggetto non si sposta;
  - se a sinistra o in alto lo scatto non basta, lo sfondo si genera: il bordo riflesso e sfocato;
  - bianco e nero con gli stessi toni in tutte (toned: nero 8, mezzitoni 92, luci 185, misurati sulla parte che si vede), il lato sinistro che sfuma nel nero dal 18% (24% sul fondo) per 58
    punti, a curva morbida, uguale in tutte le foto: la foto comincia nello stesso punto in ogni carta;
  - 480 x 282, WebP qualita' 72: pochi KB.
"""
import math
import os
import sys

from PIL import Image, ImageFilter, ImageOps

SUBJECT_X, HEAD_Y, HIPS_Y = 0.72, 0.12, 0.58
FACE = 0.16
# Fin dove arriva quello che deve vedersi nella carta chiusa di una seduta, che mostra la meta' alta della foto (145 righe su
# 282): un po' sopra, perche' la sfumatura sotto non lo copra (--fino-a).
CLOSED = 0.48
# Il buio che si mette sopra la testa al posto del riflesso (--fino-a), e quante righe dello scatto ci sfumano dentro.
DARK, DARK_BLEND = 14, 24
BLACK, MID, WHITE = 8, 92, 185
GAMMA = (0.55, 1.5)
FADE_START, FADE_CURVE, FADE_WIDTH = 0.18, 0.06, 0.58
OUT_W, OUT_H = 480, 282
DEST = os.path.join(os.path.dirname(__file__), '..', '..', '..', 'src', 'main', 'resources', 'static', 'img', 'home')


def trimmed(src):
    """Lo scatto senza la cornice: le colonne e le righe di bordo tutte bianche o tutte nere (uno screenshot ne ha cinque
    pixel bianchi per lato, e riflessa nello sfondo generato diventava una riga verticale: la palla di Hyrox, 03/10).
    Ritorna anche di quanto si e' tolto a sinistra e in alto, per spostare le misure."""
    g = src.convert('L')
    w, h = g.size

    def flat(box):
        stat = g.crop(box).getextrema()
        return stat[0] >= 235 or stat[1] <= 20

    left = 0
    while left < w // 10 and flat((left, 0, left + 1, h)):
        left += 1
    right = w
    while right > w - w // 10 and flat((right - 1, 0, right, h)):
        right -= 1
    top = 0
    while top < h // 10 and flat((0, top, w, top + 1)):
        top += 1
    bottom = h
    while bottom > h - h // 10 and flat((0, bottom - 1, w, bottom)):
        bottom -= 1
    return src.crop((left, top, right, bottom)), left, top


def make(path, head, feet, cx, name):
    src, cut_x, cut_y = trimmed(Image.open(path).convert('RGB'))
    head, feet, cx = head - cut_y, feet - cut_y, cx - cut_x
    w0, h0 = src.size
    body = feet - head
    # Altezza del ritaglio: testa al 12% e fianchi (meta' del corpo) al 58%.
    h = body * 0.5 / (HIPS_Y - HEAD_Y)
    # Se a destra del soggetto la foto non basta per il 24% della larghezza, si stringe il ritaglio (si ingrandisce).
    right = w0 - cx
    h = min(h, right / ((1 - SUBJECT_X) * OUT_W / OUT_H))
    w = h * OUT_W / OUT_H
    left, top = cx - SUBJECT_X * w, head - HEAD_Y * h
    box = tuple(round(v) for v in (left, top, left + w, top + h))
    # Fuori dall'originale (a sinistra, o sopra la testa) lo sfondo si genera (Luca, 03/10: «Se la foto non ha
    # abbastanza background generalo te!»). Prima si ingrandiva finche' lo scatto arrivava al 30%, e il porto, verticale,
    # diventava un primo piano; prima ancora restava nero, e la foto cominciava piu' a destra che nelle altre carte.
    crop = extended(src, box)
    g = ImageOps.grayscale(crop.resize((OUT_W, OUT_H), Image.LANCZOS))
    save(faded(toned(g)), name)


def extended(src, box):
    """Il ritaglio, con lo sfondo che manca (a sinistra, in alto, o sotto i piedi virtuali di un primo piano) generato dallo scatto stesso: il bordo riflesso come
    in uno specchio e sfocato, sempre di piu' allontanandosi dallo scatto. Sta tutto dentro la sfumatura, dove la foto
    e' gia' scura: serve a non avere un bordo dove la foto finisce, non a inventare un soggetto."""
    w0, h0 = src.size
    pad_l, pad_t = max(0, -box[0]), max(0, -box[1])
    pad_r, pad_b = max(0, box[2] - w0), max(0, box[3] - h0)
    if not (pad_l or pad_t or pad_r or pad_b):
        crop = Image.new('RGB', (box[2] - box[0], box[3] - box[1]), (0, 0, 0))
        crop.paste(src, (-box[0], -box[1]))
        return crop
    # Lo scatto riflesso su ogni lato quante volte serve, poi il ritaglio da li'.
    reps_x, reps_y = pad_l // w0 + 1, pad_t // h0 + 1
    tile = Image.new('RGB', (w0 * (reps_x + 2), h0 * (reps_y + 2)))
    for i in range(reps_x + 2):
        for j in range(reps_y + 2):
            part = src
            if (reps_x - i) % 2:
                part = ImageOps.mirror(part)
            if (reps_y - j) % 2:
                part = ImageOps.flip(part)
            tile.paste(part, (i * w0, j * h0))
    ox, oy = reps_x * w0, reps_y * h0
    crop = tile.crop((box[0] + ox, box[1] + oy, box[2] + ox, box[3] + oy))
    blurred = crop.filter(ImageFilter.GaussianBlur(max(crop.size) / 40))
    # Quanto e' sfocato: niente dentro lo scatto, tutto a un decimo del ritaglio da lui.
    mask = Image.new('L', crop.size, 0)
    ramp = max(1, crop.size[0] // 10)
    px = mask.load()
    cw, ch = crop.size
    for y in range(ch):
        dy = max(0, pad_t - y, y - (ch - 1 - pad_b))
        for x in range(cw):
            d = max(pad_l - x, x - (cw - 1 - pad_r), dy, 0)
            px[x, y] = min(255, int(255 * d / ramp))
    return Image.composite(blurred, crop, mask)


def toned(g):
    """I toni uguali in tutte le foto (Luca, 03/10: «I mezzitoni e i neri devono essere uguali, alcune sono molto scure altre
    molto chiare»). Era un filtro fisso - contrasto 1,15, luminosita' 0,62 - che lasciava a ogni scatto la sua esposizione: i
    mezzitoni andavano da 7 a 140, le luci da 52 a 199. Ora si misura la parte che la carta mostra (dal 45% in la', la meta'
    alta) e la si porta agli stessi tre punti: il nero all'1% dei pixel a BLACK, il 99% a WHITE, e la mediana del soggetto
    verso MID."""
    region = g.crop((int(OUT_W * 0.45), 0, OUT_W, int(OUT_H * 0.62)))
    hist = region.histogram()
    total = sum(hist)

    def level(fraction):
        seen = 0
        for value, count in enumerate(hist):
            seen += count
            if seen >= fraction * total:
                return value
        return 255

    lo, hi = level(0.01), level(0.99)
    hi = max(hi, lo + 1)
    # La mediana si misura sul soggetto - la striscia attorno al 72%, dalla testa ai fianchi - e non su tutto: con il cielo
    # chiaro dietro (la corsa al porto, quella controsole) la mediana era il cielo, e portarla a MID faceva del corridore una
    # sagoma nera. E la curva ha un limite (GAMMA), per la stessa ragione.
    subject = g.crop((int(OUT_W * (SUBJECT_X - 0.12)), int(OUT_H * HEAD_Y), int(OUT_W * (SUBJECT_X + 0.12)),
                      int(OUT_H * HIPS_Y))).histogram()
    seen, mid = 0, 255
    for value, count in enumerate(subject):
        seen += count
        if seen >= 0.5 * sum(subject):
            mid = value
            break
    m = min(max((mid - lo) / (hi - lo), 0.02), 0.98)
    target = (MID - BLACK) / (WHITE - BLACK)
    gamma = min(max(math.log(target) / math.log(m), GAMMA[0]), GAMMA[1])

    def curve(v):
        t = min(max((v - lo) / (hi - lo), 0.0), 1.0)
        return int(round(BLACK + (WHITE - BLACK) * t ** gamma))

    return g.point([curve(v) for v in range(256)])


def faded(g):
    """La sfumatura a sinistra, la stessa per tutte, lunga e un po' curva (Luca, 03/10: «Sfumatura piu' graduale e un
    po' curva»; poi «troppo netta, espanditi a sx»): nero fino al 18% in cima e al 24% sul fondo, foto piena 58 punti
    dopo, con una curva morbida ai due capi invece di una retta. In cima comincia prima, come l'ellisse del foglio di stile che parte dall'angolo alto."""
    fade = Image.new('L', (OUT_W, OUT_H))
    px = fade.load()
    for y in range(OUT_H):
        start = FADE_START + FADE_CURVE * (y / OUT_H) ** 2
        for x in range(OUT_W):
            t = max(0.0, min(1.0, (x / OUT_W - start) / FADE_WIDTH))
            px[x, y] = int(255 * t * t * (3 - 2 * t))
    return Image.composite(g, Image.new('L', (OUT_W, OUT_H), 0), fade)


def save(g, name):
    out = os.path.normpath(os.path.join(DEST, name + '.webp'))
    g.convert('RGB').save(out, 'WEBP', quality=72, method=6)
    print(out, os.path.getsize(out), 'byte')


def refade(path, name):
    """Una foto gia' tagliata a 480 x 282 (senza originale) riceve la sfumatura di tutte le altre."""
    g = ImageOps.grayscale(Image.open(path).convert('RGB'))
    if g.size != (OUT_W, OUT_H):
        sys.exit('serve una foto da %d x %d' % (OUT_W, OUT_H))
    save(faded(toned(g)), name)


def by_face(path, head, chin, cx, name):
    """Per i primi piani: dal viso (cima della testa e mento) invece che dal corpo. Il viso esce alto il FACE della foto, con la
    testa al 12% come nelle altre: nella carta chiusa di una seduta, che mostra la meta' alta, il viso si vede intero e della
    stessa grandezza in tutte (Luca, 03/10: «le foto sono tagliate male»; il sacco e il muro mostravano la fascia e non il
    viso). I piedi virtuali sono quelli che danno quel ritaglio."""
    h = (chin - head) / FACE
    make(path, head, head + h * (HIPS_Y - HEAD_Y) * 2, cx, name)


def down_to(path, head, bottom, cx, name):
    """Quando nella carta chiusa deve vedersi qualcosa sotto il viso: dalla testa (al 12%) a FONDO_Y (al CLOSED).

    La palestra (Luca, 06/10, con la cattura della home: «Le foto nelle card sono mal inquadrate e non si capisce il soggetto
    della foto»): la carta chiusa mostrava un viso tagliato sulla fronte, e il manubrio, che dice che e' palestra, stava sotto.
    Inquadrata dal corpo o dal viso, lo scatto - stretto, con il viso vicino al bordo destro - si ingrandiva per non lasciare
    vuoto a destra, e il manubrio usciva di nuovo. Qui comanda quello che deve vedersi: a destra lo sfondo si genera come a
    sinistra, e sopra la testa si mette il buio, che sfuma nelle prime righe dello scatto: riflessa, una testa al bordo alto
    tornava capovolta sopra se stessa, e con lei la lampada."""
    src, cut_x, cut_y = trimmed(Image.open(path).convert('RGB'))
    head, bottom, cx = head - cut_y, bottom - cut_y, cx - cut_x
    h = (bottom - head) / (CLOSED - HEAD_Y)
    w = h * OUT_W / OUT_H
    left, top = cx - SUBJECT_X * w, head - HEAD_Y * h
    above = max(0, int(math.ceil(-top)))
    if above:
        src = dark_above(src, above)
        top += above
    box = tuple(round(v) for v in (left, top, left + w, top + h))
    crop = extended(src, box)
    g = ImageOps.grayscale(crop.resize((OUT_W, OUT_H), Image.LANCZOS))
    save(faded(toned(g)), name)


def dark_above(src, rows):
    """Lo scatto con ROWS righe di buio sopra, e le sue prime DARK_BLEND righe che ci sfumano dentro."""
    w, h = src.size
    tall = Image.new('RGB', (w, h + rows), (DARK, DARK, DARK))
    tall.paste(src, (0, rows))
    px = tall.load()
    for y in range(min(DARK_BLEND, h)):
        k = (y / DARK_BLEND) ** 1.2
        for x in range(w):
            px[x, rows + y] = tuple(int(DARK * (1 - k) + c * k) for c in px[x, rows + y])
    return tall


if __name__ == '__main__':
    if len(sys.argv) == 4 and sys.argv[1] == '--solo-sfumatura':
        refade(sys.argv[2], sys.argv[3])
    elif len(sys.argv) == 7 and sys.argv[2] == '--viso':
        by_face(sys.argv[1], float(sys.argv[3]), float(sys.argv[4]), float(sys.argv[5]), sys.argv[6])
    elif len(sys.argv) == 7 and sys.argv[2] == '--fino-a':
        down_to(sys.argv[1], float(sys.argv[3]), float(sys.argv[4]), float(sys.argv[5]), sys.argv[6])
    elif len(sys.argv) == 6:
        make(sys.argv[1], float(sys.argv[2]), float(sys.argv[3]), float(sys.argv[4]), sys.argv[5])
    else:
        sys.exit(__doc__)
