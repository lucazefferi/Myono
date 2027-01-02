#!/usr/bin/env python3
"""Ogni icona di myono, dai disegni ufficiali (docs/lavoro/logo-myono/ufficiale).

Luca, 09/11, all'avvio del rebranding: «per la web app utilizza la favicon. Per l'app mobile utilizza il logo per l'app
che abbiamo». Quindi due sorgenti:
- la favicon ufficiale (``favicon-rosa-16``, ``-32``, ``-48``), disegnata apposta per ogni misura: si copia com'è, perché
  a 16 punti un ridimensionamento della grande perde la «o»;
- l'icona dell'app (``icona-rosa.svg``) a tutta tela, resa da ``tools/render-myono.mjs`` in due inquadrature
  (``tools/art/myono-icona-piena.png`` e ``-larga.png``): iPhone e Android mettono la loro maschera, e un'icona con gli
  angoli già tagliati avrebbe sotto gli spigoli neri.

Le inquadrature:
- PIENA, la «o» al 65% del lato come nel file ufficiale: icone del sito, iPhone e le icone Android di prima della 8;
- LARGA, la «o» al 47%: l'icona maskable del sito e il primo piano dell'icona adattiva di Android, che ritagliano un
  cerchio e tengono sicuro solo il 61% centrale.

I nomi delle immagini sotto /img sono nuovi apposta: restano in cache un anno (src/main/resources/static/CLAUDE.md), e con il nome di
prima i telefoni terrebbero l'icona vecchia. /favicon.ico ha il nome fisso che i browser chiedono da soli.

    node tools/render-myono.mjs && python3 tools/build-icons.py

Serve Pillow.
"""

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
UFFICIALE = ROOT / "docs/lavoro/logo-myono/ufficiale"
IMG = ROOT / "src/main/resources/static/img"
MOBILE = ROOT / "mobile/assets"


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


full = Image.open(ROOT / "tools/art/myono-icona-piena.png").convert("RGB")
wide = Image.open(ROOT / "tools/art/myono-icona-larga.png").convert("RGB")

# Il sito: il manifest e l'icona di iOS per la schermata Home.
save(full, 192, IMG / "icon-myono-192.png")
save(full, 512, IMG / "icon-myono-512.png")
save(wide, 512, IMG / "icon-myono-maskable-512.png")
save(full, 180, IMG / "apple-touch-icon-myono.png")

# La favicon: quella ufficiale, una per misura, con la sua trasparenza agli angoli, e una per tavolozza (Luca, 09/11: «fai
# anche le varianti di colore per le varie palette»): layout.html sceglie quella della tavolozza dell'atleta. I nomi sono
# gli id di Accent; rosa è «pink», e tiffany non ha un file ufficiale, la fa tools/render-myono.mjs.
SOURCES = {"pink": UFFICIALE / "favicon-rosa-{size}.png", "atomic": UFFICIALE / "favicon-atomic-{size}.png",
           "chrome": UFFICIALE / "favicon-chrome-{size}.png", "neon": UFFICIALE / "favicon-neon-{size}.png",
           "tiffany": ROOT / "tools/art/favicon-tiffany-{size}.png"}
for accent, source in SOURCES.items():
    path = IMG / f"favicon-myono-{accent}-32.png"
    Image.open(str(source).format(size=32)).convert("RGBA").save(path, optimize=True)
    print(f"{path.relative_to(ROOT)}: 32x32")
# /favicon.ico la chiede il browser da sé, senza sapere chi è: quella della tavolozza di partenza.
favicons = {size: Image.open(UFFICIALE / f"favicon-rosa-{size}.png").convert("RGBA") for size in (16, 32, 48)}
ico = ROOT / "src/main/resources/static/favicon.ico"
favicons[48].save(ico, sizes=[(16, 16), (32, 32), (48, 48)], append_images=[favicons[16], favicons[32]])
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

# La schermata di avvio (02/01): il modello di Capacitor porta la sua, bianca con il suo logo, e a ogni apertura si vedeva
# quella. Il fondo della pagina (--bg della tavolozza di partenza) e la parola ufficiale al centro, stretta abbastanza da
# restare intera quando iOS ritaglia il quadrato sullo schermo alto. Le misure di Android sono quelle del modello.
SPLASH_BG = (0x0F, 0x1D, 0x38)
WORD = Image.open(IMG / "myono-story.png").convert("RGBA")


def splash(width, height, path):
    out = Image.new("RGB", (width, height), SPLASH_BG)
    w = round(min(width, height) * (0.2 if width == height else 0.43))
    word = WORD.resize((w, round(w * WORD.height / WORD.width)), Image.LANCZOS)
    out.paste(word, ((width - word.width) // 2, (height - word.height) // 2), word)
    path.parent.mkdir(parents=True, exist_ok=True)
    out.save(path, optimize=True)
    print(f"{path.relative_to(ROOT)}: {width}x{height}")


splash(2732, 2732, MOBILE / "splash" / "ios-2732.png")
splash(480, 320, MOBILE / "splash" / "drawable" / "splash.png")
for density, short, long in (("mdpi", 320, 480), ("hdpi", 480, 800), ("xhdpi", 720, 1280),
                             ("xxhdpi", 960, 1600), ("xxxhdpi", 1280, 1920)):
    splash(short, long, MOBILE / "splash" / f"drawable-port-{density}" / "splash.png")
    splash(long, short, MOBILE / "splash" / f"drawable-land-{density}" / "splash.png")
