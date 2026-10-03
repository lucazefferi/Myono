#!/usr/bin/env python3
"""Prepara una foto per la carta di una disciplina sulla Home (skill foto-carta).

Uso: python3 foto-carta.py ORIGINALE TESTA_Y PIEDI_Y CENTRO_X NOME
  TESTA_Y, PIEDI_Y, CENTRO_X: in pixel dell'originale (la cima della testa, la suola, il centro del busto).
  NOME: il file che esce in src/main/resources/static/img/home/NOME.webp (sempre un nome nuovo: cache di un anno).

L'inquadratura e' quella che regge nelle due carte (misurata il 03/10): la foto sta a destra, larga il 68% della carta,
e il foglio di stile la vela da sinistra fino a circa il 77% e da sotto dal 65%; la carta di una seduta ne mostra il 62%
alto, quella della gara l'87%. Quindi:
  - il soggetto al 72% della larghezza: nella carta all'81%, fra la fine del nome e la freccia (che sta all'88% della
    foto); al 76% toccava la freccia, al 65% restava nel velo;
  - la cima della testa al 12% dell'altezza, e i fianchi al 58%: dalla testa ai fianchi nella carta bassa;
  - mai una striscia vuota a destra: se la foto non arriva al bordo si ingrandisce, il soggetto non si sposta;
  - bianco e nero, contrasto 1,15, luminosita' 0,62, il lato sinistro che sfuma nel nero dal 30% al 60%, o dal bordo
    dello scatto se finisce prima, lunga almeno il 18% (fino all'80%: il taglio fra foto e nero non deve vedersi);
  - 480 x 282, WebP qualita' 72: pochi KB.
"""
import os
import sys

from PIL import Image, ImageEnhance, ImageOps

SUBJECT_X, HEAD_Y, HIPS_Y = 0.72, 0.12, 0.58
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
    w = h * OUT_W / OUT_H
    left, top = cx - SUBJECT_X * w, head - HEAD_Y * h
    box = tuple(round(v) for v in (left, top, left + w, top + h))
    # Fuori dall'originale (a sinistra, o sopra la testa) e' nero: a sinistra lo copre comunque la sfumatura.
    crop = Image.new('RGB', (box[2] - box[0], box[3] - box[1]), (0, 0, 0))
    crop.paste(src, (-box[0], -box[1]))
    g = ImageOps.grayscale(crop.resize((OUT_W, OUT_H), Image.LANCZOS))
    g = ImageEnhance.Brightness(ImageEnhance.Contrast(g).enhance(1.15)).enhance(0.62)
    # La sfumatura parte dal bordo vero della foto, se lo scatto finisce prima del 30%: altrimenti il taglio fra la foto
    # e il nero si vede. Ed e' lunga almeno il 18% della larghezza: con il 12% il porto, uno scatto verticale che comincia
    # al 61%, aveva ancora la sua riga (03/10). Finisce entro l'80%.
    edge = max(0.0, -box[0] / w)
    start = max(0.30, edge)
    end = min(0.80, max(0.60, edge + 0.18))
    fade = Image.new('L', (OUT_W, 1))
    for x in range(OUT_W):
        t = (x / OUT_W - start) / (end - start)
        fade.putpixel((x, 0), int(255 * max(0.0, min(1.0, t)) ** 1.6))
    g = Image.composite(g, Image.new('L', (OUT_W, OUT_H), 0), fade.resize((OUT_W, OUT_H)))
    out = os.path.normpath(os.path.join(DEST, name + '.webp'))
    g.convert('RGB').save(out, 'WEBP', quality=72, method=6)
    print(out, os.path.getsize(out), 'byte')


if __name__ == '__main__':
    if len(sys.argv) != 6:
        sys.exit(__doc__)
    make(sys.argv[1], float(sys.argv[2]), float(sys.argv[3]), float(sys.argv[4]), sys.argv[5])
