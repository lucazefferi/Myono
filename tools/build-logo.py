"""Build the Hybrx ring-and-wordmark as self-contained SVG outlines."""

import os
from pathlib import Path

from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parents[1]
FONT = Path(os.environ.get(
    "HYBRX_LOGO_FONT",
    ROOT / "src/main/resources/static/fonts/manrope-latin-800-normal.woff2",
))
OUTPUT = Path(os.environ.get(
    "HYBRX_LOGO_OUTPUT",
    ROOT / "src/main/resources/static/img/hybrx-logo.svg",
))
WORD = "Hybrx"
TRACKING = -38

font = TTFont(FONT)
glyphset = font.getGlyphSet()
cmap = font.getBestCmap()
hmtx = font["hmtx"]

pen_x = 0
paths = []
ink = [None, None, None, None]
for char in WORD:
    name = cmap[ord(char)]
    pen = SVGPathPen(glyphset)
    glyphset[name].draw(TransformPen(pen, (1, 0, 0, 1, pen_x, 0)))
    path = pen.getCommands()
    bounds = BoundsPen(glyphset)
    glyphset[name].draw(bounds)
    if bounds.bounds and path:
        x0, y0, x1, y1 = bounds.bounds
        box = (pen_x + x0, y0, pen_x + x1, y1)
        ink = [
            box[0] if ink[0] is None else min(ink[0], box[0]),
            box[1] if ink[1] is None else min(ink[1], box[1]),
            box[2] if ink[2] is None else max(ink[2], box[2]),
            box[3] if ink[3] is None else max(ink[3], box[3]),
        ]
        paths.append(path)
    pen_x += hmtx[name][0] + TRACKING

word_x0, word_y0, word_x1, word_y1 = ink
word_width = word_x1 - word_x0
word_height = word_y1 - word_y0
ring_diameter = word_height * 1.16
ring_stroke = ring_diameter * 0.085
gap = word_height * 0.42
padding = ring_stroke * 2.2

ring_cx = padding + ring_diameter / 2
ring_cy = padding + ring_diameter / 2
word_left = padding + ring_diameter + gap
baseline = ring_cy + word_height / 2 + word_y0
total_width = word_left + word_width + padding
total_height = ring_diameter + padding * 2
glyphs = "\n".join(f'      <path d="{path}"/>' for path in paths)

svg = f'''<svg xmlns="http://www.w3.org/2000/svg"
     viewBox="0 0 {total_width:.0f} {total_height:.0f}"
     width="{total_width:.0f}" height="{total_height:.0f}"
     role="img" aria-label="Hybrx">
  <title>Hybrx</title>
  <defs>
    <linearGradient id="hybrxRing" gradientUnits="userSpaceOnUse"
                    x1="{ring_cx - ring_diameter / 2:.0f}" y1="{ring_cy + ring_diameter / 2:.0f}"
                    x2="{ring_cx + ring_diameter / 2:.0f}" y2="{ring_cy - ring_diameter / 2:.0f}">
      <stop offset="0" stop-color="#ff2d95"/>
      <stop offset="1" stop-color="#6ea8ff"/>
    </linearGradient>
    <linearGradient id="hybrxWord" gradientUnits="userSpaceOnUse"
                    x1="{word_x0:.0f}" y1="0" x2="{word_x1:.0f}" y2="0">
      <stop offset="0" stop-color="#ff2d95"/>
      <stop offset="0.35" stop-color="#ff2d95"/>
      <stop offset="0.68" stop-color="#a97ae0"/>
      <stop offset="1" stop-color="#6ea8ff"/>
    </linearGradient>
    <filter id="hybrxGlow" x="-50%" y="-50%" width="200%" height="200%">
      <feGaussianBlur stdDeviation="{ring_stroke * 0.55:.1f}" result="blur"/>
      <feMerge><feMergeNode in="blur"/><feMergeNode in="SourceGraphic"/></feMerge>
    </filter>
  </defs>
  <circle cx="{ring_cx:.0f}" cy="{ring_cy:.0f}"
          r="{(ring_diameter - ring_stroke) / 2:.0f}"
          fill="none" stroke="url(#hybrxRing)" stroke-width="{ring_stroke:.0f}"
          filter="url(#hybrxGlow)"/>
  <g transform="translate({word_left - word_x0:.0f} {baseline:.0f}) scale(1 -1)"
     fill="url(#hybrxWord)">
{glyphs}
  </g>
</svg>
'''
OUTPUT.parent.mkdir(parents=True, exist_ok=True)
OUTPUT.write_text(svg, encoding="utf-8")
print(OUTPUT)
