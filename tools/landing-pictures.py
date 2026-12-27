"""The pictures of the landing, from the two places they come from.

    python3 tools/landing-pictures.py athletes
    python3 tools/landing-pictures.py pieces FOLDER

athletes: cut out of the slides of the launch carousel (docs/lavoro/carosello-lancio), where they are already lit in magenta and
cyan. The black of the slide is taken down to zero, because the page lays them in «screen» and what is black goes away.

pieces: the PNGs of tools/landing-pieces.mjs. In the app their glass lets the page through; here it would let the athlete behind
them through, and the words with it. So the colour of the page goes under the glass, and only under it: between one piece and the
next the picture stays empty.
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SLIDES = ROOT / 'docs/lavoro/carosello-lancio'
OUT = ROOT / 'src/main/resources/static/img/landing'

# name: (slide, box in the slide, width, strength). The box starts just above the head and leaves out the phone and every word.
ATHLETES = {
    'atleta-corsa': ('02-si-adatta', (1216, 990, 2160, 2670), 720, 1.45),
    'atleta-trail': ('03-venerdi', (0, 930, 944, 2670), 720, 1.6),
    'atleta-squat': ('08-serie-per-serie', (1226, 1000, 2160, 2670), 720, 1.5),
    'tavola': ('13-alimentazione', (0, 1170, 960, 2670), 720, 1.5),
    'atleta-scarpa': ('04-coach', (1262, 1250, 2160, 2560), 720, 1.8),
    'atleta-front': ('10-progressi', (1226, 1000, 2160, 2670), 720, 1.6),
    'atleta-stacco': ('01-copertina', (0, 910, 2160, 2530), 1440, 1.35),
}
# name in the page: name of the PNG
PIECES = {'app-telefono': 'phone', 'app-settimana': 'week', 'app-dal-vivo': 'live', 'app-pasti': 'food', 'app-chat': 'chat',
          'app-scheda': 'schedule', 'app-home': 'home'}
PAGE = (15, 29, 56)   # --page of Vetro in pink
UNDER = .94           # how much of it goes under the glass


def athletes():
    for name, (slide, box, wide, strength) in ATHLETES.items():
        cut = Image.open(SLIDES / f'{slide}.jpg').convert('RGB').crop(box)
        cut = cut.resize((wide, round(cut.height * wide / cut.width)), Image.LANCZOS).filter(ImageFilter.GaussianBlur(.6))
        light = np.clip((np.asarray(cut).astype(np.float32) - 9) / 246, 0, 1) ** .88 * strength
        Image.fromarray((np.clip(light, 0, 1) * 255).round().astype(np.uint8)).save(OUT / f'{name}.webp', quality=62, method=6)
        print(name, cut.size)


def pieces(folder):
    for name, png in PIECES.items():
        source = Path(folder) / f'{png}.png'
        if source.exists():
            backed(Image.open(source)).save(OUT / f'{name}.webp', quality=90, method=6)
            print(name)


def backed(picture):
    """Cropped to what is painted, and with the page under the glass; what is opaque stays as it is."""
    rgba = np.asarray(picture.convert('RGBA').crop(picture.convert('RGBA').getbbox())).astype(np.float32) / 255
    glass, own = rgba[..., :3], rgba[..., 3:]
    under = UNDER * np.clip(own / .03, 0, 1)
    whole = own + under * (1 - own)
    page = np.array(PAGE, np.float32) / 255
    colour = (glass * own + page * under * (1 - own)) / np.maximum(whole, 1e-4)
    return Image.fromarray((np.dstack([colour, whole]) * 255).round().astype(np.uint8), 'RGBA')


if __name__ == '__main__':
    athletes() if sys.argv[1] == 'athletes' else pieces(sys.argv[2])
