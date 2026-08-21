"""Builds the logo as a self-contained SVG: real outlines for the word, a real circle for the ring.

Everything is placed from the font's own metrics rather than from numbers I liked the look of, so the
mark can be regenerated at any size and come out the same.
"""
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.transformPen import TransformPen

FONT = "/home/user/Koraei/src/main/resources/static/fonts/manrope-latin-800-normal.woff2"
WORD = "Koræi"
# The tracking the stylesheet has always applied to the wordmark: -0.4px at 21px, -1px at 54px.
# Both are about -0.019em, which at 2000 units to the em is this.
TRACKING = -38

font = TTFont(FONT)
upem = font["head"].unitsPerEm
glyphset = font.getGlyphSet()
cmap = font.getBestCmap()
hmtx = font["hmtx"]

pen_x = 0
paths, ink = [], [None, None, None, None]
for ch in WORD:
    name = cmap[ord(ch)]
    # The advance is baked into the outline rather than applied as a per-path transform. A gradient
    # in user space resolves against the space of the element that references it, so a path carrying
    # its own transform sits in its own coordinate system - and the one gradient meant to cross the
    # word would be evaluated five times, in five different spaces. One space, one gradient.
    pen = SVGPathPen(glyphset)
    glyphset[name].draw(TransformPen(pen, (1, 0, 0, 1, pen_x, 0)))
    d = pen.getCommands()
    bounds = BoundsPen(glyphset)
    glyphset[name].draw(bounds)
    if bounds.bounds and d:
        x0, y0, x1, y1 = bounds.bounds
        box = (pen_x + x0, y0, pen_x + x1, y1)
        ink = [box[0] if ink[0] is None else min(ink[0], box[0]),
               box[1] if ink[1] is None else min(ink[1], box[1]),
               box[2] if ink[2] is None else max(ink[2], box[2]),
               box[3] if ink[3] is None else max(ink[3], box[3])]
    if d:
        paths.append((ch, pen_x, d))
    pen_x += hmtx[name][0] + TRACKING

wx0, wy0, wx1, wy1 = ink
word_w, word_h = wx1 - wx0, wy1 - wy0
print(f"word ink: {word_w} x {word_h} units, baseline offset y0={wy0} y1={wy1}")

# The ring is drawn to the word's full height, which is how the mark reads in the original: a circle
# about as tall as the capital plus the descender of the word beside it.
RING_D = word_h * 1.16          # outer diameter
RING_STROKE = RING_D * 0.085    # the original is a thin ring, not a donut
GAP = word_h * 0.42             # air between ring and word
PAD = RING_STROKE * 2.2         # room for the glow so nothing is clipped

ring_cx = PAD + RING_D / 2
ring_cy = PAD + RING_D / 2
word_x = PAD + RING_D + GAP
# SVG y grows downwards and font y grows upwards, so the word is flipped and sat on a baseline that
# centres its ink against the ring.
baseline = ring_cy + word_h / 2 + wy0
total_w = word_x + word_w + PAD
total_h = RING_D + PAD * 2

print(f"viewBox: {total_w:.0f} x {total_h:.0f}")

glyphs = "\n".join(f'      <path d="{d}"/>' for ch, at, d in paths)

svg = f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {total_w:.0f} {total_h:.0f}"
     width="{total_w:.0f}" height="{total_h:.0f}" role="img" aria-label="Koræi">
  <title>Koræi</title>
  <!--
    The mark, as outlines. Nothing here needs a font to be installed: these are the contours of
    Manrope 800, the face the wordmark has always been set in, taken from the file the application
    itself serves. Scale it to any size - it is the same drawing at 16 px and on a poster.

    Two gradients rather than one. The ring runs from the accent at its foot to the second brand
    colour at its head, and the word runs the same way across its own width, which is what makes
    "Kor" read pink and the "i" read blue.
  -->
  <defs>
    <!--
      userSpaceOnUse, and it is the difference between one logo and five.

      A gradient defaults to objectBoundingBox, which means every path gets its own copy of it: the
      first attempt drew pink-to-blue across the K, then again across the o, then again across the r -
      five little rainbows instead of one run over the word. In user space the coordinates below are
      the word's own left and right edges, so the run crosses all five letters once.
    -->
    <linearGradient id="koraeiRing" gradientUnits="userSpaceOnUse"
                    x1="{ring_cx - RING_D / 2:.0f}" y1="{ring_cy + RING_D / 2:.0f}"
                    x2="{ring_cx + RING_D / 2:.0f}" y2="{ring_cy - RING_D / 2:.0f}">
      <stop offset="0" stop-color="#ff2d95"/>
      <stop offset="1" stop-color="#6ea8ff"/>
    </linearGradient>
    <linearGradient id="koraeiWord" gradientUnits="userSpaceOnUse"
                    x1="{wx0:.0f}" y1="0" x2="{wx1:.0f}" y2="0">
      <!--
        Four stops, not three, and the extra one is the pink hold. Across five letters an even run
        turns the "o" violet and the "ae" blue, which is a letter early: in the mark as drawn, "Kor"
        is pink, the ligature is where the violet lives and only the "i" is properly blue.
      -->
      <stop offset="0" stop-color="#ff2d95"/>
      <stop offset="0.30" stop-color="#ff2d95"/>
      <stop offset="0.66" stop-color="#a97ae0"/>
      <stop offset="1" stop-color="#6ea8ff"/>
    </linearGradient>
    <filter id="koraeiGlow" x="-50%" y="-50%" width="200%" height="200%">
      <feGaussianBlur stdDeviation="{RING_STROKE * 0.55:.1f}" result="blur"/>
      <feMerge><feMergeNode in="blur"/><feMergeNode in="SourceGraphic"/></feMerge>
    </filter>
  </defs>

  <circle cx="{ring_cx:.0f}" cy="{ring_cy:.0f}" r="{(RING_D - RING_STROKE) / 2:.0f}"
          fill="none" stroke="url(#koraeiRing)" stroke-width="{RING_STROKE:.0f}"
          filter="url(#koraeiGlow)"/>

  <!-- One flip and one placement for the whole word, so every letter shares a coordinate space. -->
  <g transform="translate({word_x - wx0:.0f} {baseline:.0f}) scale(1 -1)" fill="url(#koraeiWord)">
{glyphs}
  </g>
</svg>
'''
open("koraei-logo.svg", "w").write(svg)
print("written koraei-logo.svg", len(svg), "bytes")
