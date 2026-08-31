#!/usr/bin/env python3
"""Build the PNG app icons from the canonical Hybrx ring.

Chrome installs a site as an application only if the manifest offers raster icons, and the icon it
mints is the one thing an athlete sees on their home screen from then on. favicon.svg is the same
drawing and stays the source of truth for the shape; this writes it out at the sizes a launcher
asks for, so the two can never drift.

Ring only, no wordmark. fragments/brand.html states the rule for the mark and it applies hardest
here: five letters inside a 48-density-pixel launcher tile is a smudge, and a mark that reduces is
a mark that drops the word rather than one that shrinks it.

No dependency and no browser. The mark is a rounded square and an annulus with a linear gradient
across it, which is a handful of distance functions - so this draws them directly and antialiases
by coverage, sharper than the supersampling tools/build-favicon.mjs needs a headless Chromium for.

    python tools/build-app-icons.py
"""

import math
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/static/img"

# The brand's own run, spelled out rather than read from app.css for the same reason favicon.svg
# spells it out: an icon is fetched on its own, with no stylesheet around it.
PINK = (255, 45, 149)
BLUE = (110, 168, 255)
TILE = (8, 8, 11)

# Everything below is in the 64-unit space of favicon.svg, scaled to the size being written.
GRADIENT = (14, 50, 50, 14)  # x1 y1 -> x2 y2, the run from the ring's foot to its head
GLOW = 2.6                   # how far the neon spills past the stroke
GLOW_STRENGTH = 0.46


def _clamp(value, low=0.0, high=1.0):
    return low if value < low else high if value > high else value


def _coverage(distance):
    """How much of a pixel an edge covers, from the signed distance to it in pixels."""
    return _clamp(0.5 - distance)


def render(size, ring_radius, stroke, corner):
    """One icon.

    ``corner`` is the tile's corner radius, or None for a full-bleed square - which is what a
    maskable icon and an iOS icon both need, because the launcher applies its own mask and a
    rounded tile inside a rounded mask leaves a dark rim.
    """
    k = size / 64.0
    centre = size / 2.0
    radius = ring_radius * k
    half_stroke = stroke * k / 2.0
    glow = GLOW * k
    x1, y1, x2, y2 = (value * k for value in GRADIENT)
    span = (x2 - x1) ** 2 + (y2 - y1) ** 2

    rows = []
    for y in range(size):
        py = y + 0.5
        row = bytearray()
        for x in range(size):
            px = x + 0.5

            # The tile.
            if corner is None:
                tile_alpha = 1.0
            else:
                cr = corner * k
                qx = abs(px - centre) - (centre - cr)
                qy = abs(py - centre) - (centre - cr)
                outside = math.hypot(max(qx, 0.0), max(qy, 0.0))
                tile_alpha = _coverage(outside + min(max(qx, qy), 0.0) - cr)

            # Premultiplied, so the corners fade to transparent instead of to black.
            red, green, blue = (channel * tile_alpha for channel in TILE)
            alpha = tile_alpha

            # The ring: the signed distance to the stroke's surface, negative inside it.
            edge = abs(math.hypot(px - centre, py - centre) - radius) - half_stroke
            ink = _clamp(((px - x1) * (x2 - x1) + (py - y1) * (y2 - y1)) / span)
            colour = tuple(PINK[i] + (BLUE[i] - PINK[i]) * ink for i in range(3))

            # The neon, spilling both ways off the stroke and only where the tile is.
            if edge > 0:
                halo = GLOW_STRENGTH * math.exp(-((edge / glow) ** 2)) * tile_alpha
                red += colour[0] * halo
                green += colour[1] * halo
                blue += colour[2] * halo

            ring_alpha = _coverage(edge)
            if ring_alpha > 0:
                red = colour[0] * ring_alpha + red * (1 - ring_alpha)
                green = colour[1] * ring_alpha + green * (1 - ring_alpha)
                blue = colour[2] * ring_alpha + blue * (1 - ring_alpha)
                alpha = ring_alpha + alpha * (1 - ring_alpha)

            if alpha > 0:
                row += bytes((
                    min(255, round(red / alpha)),
                    min(255, round(green / alpha)),
                    min(255, round(blue / alpha)),
                    round(alpha * 255),
                ))
            else:
                row += b"\x00\x00\x00\x00"
        rows.append(row)
    return rows


def write_png(path, size, rows):
    raw = b"".join(b"\x00" + bytes(row) for row in rows)

    def chunk(tag, data):
        body = tag + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body))

    path.write_bytes(
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(raw, 9))
        + chunk(b"IEND", b"")
    )


# name, size, ring radius, stroke, corner radius (None = full bleed)
#
# The maskable ring is drawn smaller: a launcher may crop a maskable icon to a circle inscribed in
# 80% of the tile, so anything past 0.4 of the width from the centre is not guaranteed to survive.
ICONS = (
    ("icon-192.png", 192, 18.0, 6.0, 14.0),
    ("icon-512.png", 512, 18.0, 6.0, 14.0),
    ("icon-maskable-512.png", 512, 15.5, 5.2, None),
    ("apple-touch-icon.png", 180, 18.0, 6.0, None),
)

if __name__ == "__main__":
    for name, size, ring_radius, stroke, corner in ICONS:
        target = OUT / name
        write_png(target, size, render(size, ring_radius, stroke, corner))
        print(f"{name}: {size}x{size}, {target.stat().st_size} bytes")
