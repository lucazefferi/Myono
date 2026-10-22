#!/usr/bin/env python3
"""Ogni icona di Hybrx, ricavata dall'anello consegnato da Luca il 22/10 (tools/art/hybrx-anello.jpg).

Luca, 22/10: «Sostituisci la favicon del sito e l'immagine dell'app con questa». L'immagine è l'anello con le due
tacche, bagliore su fondo scuro, 2048 px: si ritaglia e si ridimensiona e basta, come per il marchio del 11/09
(DECISIONI 2026-09-11 (4)). Ridisegnarlo a mano è la strada che è costata quattro segnalazioni.

Tre inquadrature, misurate sull'originale (anello centrato, diametro esterno 1516 px, cioè il 74% del lato):
- PIENA, l'immagine com'è: icone del sito, iPhone e le icone Android di prima di Android 8. Il sistema mette la sua
  maschera, e il 74% resta dentro.
- STRETTA, l'anello al 94%: le favicon, dove a 16 px ogni pixel di fondo è anello perso.
- LARGA, l'anello al 58% su fondo allargato con lo stesso colore: l'icona maskable del sito e il primo piano
  dell'icona adattiva di Android, che ritagliano un cerchio e tengono sicuro solo il 61% centrale.

I nomi delle immagini sotto /img sono nuovi apposta: restano in cache un anno (src/main/resources/static/CLAUDE.md), e con il nome di
prima i telefoni terrebbero l'icona vecchia. /favicon.ico ha il nome fisso che i browser chiedono da soli.

    python3 tools/build-icons.py

Serve Pillow.
"""

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/art/hybrx-anello.jpg"
IMG = ROOT / "src/main/resources/static/img"
MOBILE = ROOT / "mobile/assets"

# Misure dell'originale: il centro dell'anello e il suo diametro esterno, in pixel.
CENTRE = 1023
RING = 1516
# Il fondo dell'originale, letto nei quattro angoli: con questo si allarga la tela, senza un bordo che si veda.
BACKGROUND = (11, 10, 16)


def framed(art, ring_share):
    """Un quadrato con l'anello che ne occupa ``ring_share`` del lato, centrato."""
    side = round(RING / ring_share)
    canvas = Image.new("RGB", (side, side), BACKGROUND)
    canvas.paste(art, (side // 2 - CENTRE, side // 2 - CENTRE))
    return canvas


def save(image, size, path, mode="RGB"):
    path.parent.mkdir(parents=True, exist_ok=True)
    out = image.resize((size, size), Image.LANCZOS).convert(mode)
    out.save(path, optimize=True)
    print(f"{path.relative_to(ROOT)}: {size}x{size}")
    return out


def round_cut(image):
    """L'icona rotonda di Android prima della 8: fuori dal cerchio è trasparente."""
    size = image.size[0]
    scale = 4
    mask = Image.new("L", (size * scale, size * scale), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, size * scale - 1, size * scale - 1), fill=255)
    out = image.convert("RGBA")
    out.putalpha(mask.resize((size, size), Image.LANCZOS))
    return out


art = Image.open(SOURCE).convert("RGB")
full = art
tight = framed(art, 0.94)
wide = framed(art, 0.58)

# Il sito: il manifest, l'icona di iOS per la schermata Home, la favicon.
save(full, 192, IMG / "icon-anello-192.png")
save(full, 512, IMG / "icon-anello-512.png")
save(wide, 512, IMG / "icon-anello-maskable-512.png")
save(full, 180, IMG / "apple-touch-icon-anello.png")
save(tight, 32, IMG / "favicon-anello-32.png")
ico = ROOT / "src/main/resources/static/favicon.ico"
tight.resize((48, 48), Image.LANCZOS).save(ico, sizes=[(16, 16), (32, 32), (48, 48)])
print(f"{ico.relative_to(ROOT)}: 16/32/48")

# L'app su iPhone: un 1024 senza trasparenza, che mobile/scripts/prepare.mjs mette nel catalogo di Xcode.
save(full, 1024, MOBILE / "AppIcon-1024.png")

# L'app su Android: le cinque densità, ognuna con l'icona quadrata, quella rotonda e il primo piano dell'icona adattiva
# (108 dp, il fondo è il colore in values/ic_launcher_background.xml, che prepare.mjs scrive).
for density, legacy, foreground in (("mdpi", 48, 108), ("hdpi", 72, 162), ("xhdpi", 96, 216),
                                    ("xxhdpi", 144, 324), ("xxxhdpi", 192, 432)):
    folder = MOBILE / "android-icons" / f"mipmap-{density}"
    square = save(full, legacy, folder / "ic_launcher.png")
    path = folder / "ic_launcher_round.png"
    round_cut(square).save(path, optimize=True)
    print(f"{path.relative_to(ROOT)}: {legacy}x{legacy}")
    save(wide, foreground, folder / "ic_launcher_foreground.png")
