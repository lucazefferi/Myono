#!/usr/bin/env python3
"""Prepara una foto per la carta di una disciplina sulla Home (skill foto-carta).

Uso: python3 foto-carta.py ORIGINALE TESTA_Y PIEDI_Y CENTRO_X NOME
     python3 foto-carta.py --solo-sfumatura FOTO_480x282 NOME   (una foto senza originale: solo la sfumatura standard)
  TESTA_Y, PIEDI_Y, CENTRO_X: in pixel dell'originale (la cima della testa, la suola, il centro del busto).
  NOME: il file che esce in src/main/resources/static/img/home/NOME.webp (sempre un nome nuovo: cache di un anno).

L'inquadratura e' quella che regge nelle due carte (misurata il 03/10): la foto sta a destra, larga il 68% della carta,
e il foglio di stile la sfuma con un'ellisse che parte dall'angolo in alto a destra; la carta di una seduta ne mostra
il 62% alto, quella della gara l'87%. Quindi:
  - il soggetto al 72% della larghezza: nella carta all'81%, fra la fine del nome e la freccia (che sta all'88% della
    foto); al 76% toccava la freccia, al 65% restava nella sfumatura;
  - la cima della testa al 12% dell'altezza, e i fianchi al 58%: dalla testa ai fianchi nella carta bassa;
  - mai una striscia vuota a destra: se la foto non arriva al bordo si ingrandisce, il soggetto non si sposta;
  - e a sinistra lo scatto arriva almeno al 30%, dove comincia la sfumatura: se no si ingrandisce anche qui;
  - bianco e nero, contrasto 1,15, luminosita' 0,62, il lato sinistro che sfuma nel nero dal 30% al 60%, uguale in
    tutte le foto: la foto comincia nello stesso punto in ogni carta;
  - 480 x 282, WebP qualita' 72: pochi KB.
"""
import os
import sys

from PIL import Image, ImageEnhance, ImageOps

SUBJECT_X, HEAD_Y, HIPS_Y = 0.72, 0.12, 0.58
FADE_START, FADE_END = 0.30, 0.60
OUT_W, OUT_H = 480, 282
DEST = os.path.join(os.path.dirname(__file__), '..', '..', '..', 'src', 'main', 'resources', 'static', 'img', 'home')


def make(path, head, feet, cx, name):
    src = Image.open(path).convert('RGB')
    w0, h0 = src.size
    body = feet - head
    # Altezza del ritaglio: testa al 12% e fianchi (meta' del corpo) al 58%.
    h = body * 0.5 / (HIPS_Y - HEAD_Y)
    # Se a destra del soggetto la foto non basta per il 24% della larghezza, si stringe il ritaglio (si ingrandisce).
    right = w0 - cx
    h = min(h, right / ((1 - SUBJECT_X) * OUT_W / OUT_H))
    # E a sinistra lo scatto deve arrivare almeno al punto dove comincia la sfumatura (FADE_START): se finisce dopo, si
    # ingrandisce. Cosi' la foto comincia nello stesso punto in tutte le carte (Luca, 03/10: «La posizione delle
    # sfumature deve essere standardizzata in tutte le card»); prima la sfumatura partiva dal bordo dello scatto, e il
    # porto, verticale, cominciava al 61%.
    h = min(h, cx / ((SUBJECT_X - FADE_START) * OUT_W / OUT_H))
    w = h * OUT_W / OUT_H
    left, top = cx - SUBJECT_X * w, head - HEAD_Y * h
    box = tuple(round(v) for v in (left, top, left + w, top + h))
    # Fuori dall'originale (a sinistra, o sopra la testa) e' nero: a sinistra lo copre comunque la sfumatura.
    crop = Image.new('RGB', (box[2] - box[0], box[3] - box[1]), (0, 0, 0))
    crop.paste(src, (-box[0], -box[1]))
    g = ImageOps.grayscale(crop.resize((OUT_W, OUT_H), Image.LANCZOS))
    g = ImageEnhance.Brightness(ImageEnhance.Contrast(g).enhance(1.15)).enhance(0.62)
    save(faded(g), name)


def faded(g):
    """La sfumatura a sinistra, la stessa per tutte: nero fino al 30%, foto piena dal 60%."""
    fade = Image.new('L', (OUT_W, 1))
    for x in range(OUT_W):
        t = (x / OUT_W - FADE_START) / (FADE_END - FADE_START)
        fade.putpixel((x, 0), int(255 * max(0.0, min(1.0, t)) ** 1.6))
    return Image.composite(g, Image.new('L', (OUT_W, OUT_H), 0), fade.resize((OUT_W, OUT_H)))


def save(g, name):
    out = os.path.normpath(os.path.join(DEST, name + '.webp'))
    g.convert('RGB').save(out, 'WEBP', quality=72, method=6)
    print(out, os.path.getsize(out), 'byte')


def refade(path, name):
    """Una foto gia' tagliata a 480 x 282 (senza originale) riceve la sfumatura di tutte le altre."""
    g = ImageOps.grayscale(Image.open(path).convert('RGB'))
    if g.size != (OUT_W, OUT_H):
        sys.exit('serve una foto da %d x %d' % (OUT_W, OUT_H))
    save(faded(g), name)


if __name__ == '__main__':
    if len(sys.argv) == 4 and sys.argv[1] == '--solo-sfumatura':
        refade(sys.argv[2], sys.argv[3])
    elif len(sys.argv) == 6:
        make(sys.argv[1], float(sys.argv[2]), float(sys.argv[3]), float(sys.argv[4]), sys.argv[5])
    else:
        sys.exit(__doc__)
