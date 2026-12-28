"""Draws the refraction map of a glass capsule (`#vetro-capsula` in layout.html, DECISIONI 2026-12-28 (9)).

    python3 tools/glass-lens.py src/main/resources/static/img/vetro-capsula-mappa.png

Red moves the picture behind sideways, green up and down, 128 leaves it still: neutral along the middle of the pill, stronger towards
its rim, the way a thick glass bends what is behind its edge. Drawn at the size of a capsule on a 402 point phone, twice.
"""
import sys

import numpy as np
from PIL import Image

WIDTH, HEIGHT, FINE = 156, 58, 4
RIM = 18.0     # how far inside the edge the glass still bends
CURVE = 1.7    # how fast it stops bending

y, x = np.mgrid[0:HEIGHT * FINE, 0:WIDTH * FINE].astype(float)
x, y = (x + .5) / FINE, (y + .5) / FINE
radius = HEIGHT / 2
across, down = np.clip(x, radius, WIDTH - radius) - x, radius - y   # towards the spine of the pill
far = np.maximum(np.hypot(across, down), 1e-6)
push = 120 * np.clip(1 - np.clip(radius - far, 0, None) / RIM, 0, 1) ** CURVE / far
red, green = (np.clip(128 + push * way, 0, 255) for way in (across, down))
lens = Image.fromarray(np.dstack([red, green, np.full_like(red, 128)]).round().astype('uint8'), 'RGB')
lens.resize((WIDTH * 2, HEIGHT * 2), Image.LANCZOS).save(sys.argv[1], optimize=True)
