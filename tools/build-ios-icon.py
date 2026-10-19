#!/usr/bin/env python3
"""Build the iPhone app icon from the icon the site already puts on a home screen.

Apple wants one 1024x1024 PNG with no transparency, and Capacitor's template ships its own logo there: TestFlight
takes it, App Review does not (19/10, Luca: «recupera tu l'icona»). The source is src/main/resources/static/img/icon-512.png,
the full-bleed one - not the maskable, whose artwork is a square with a visible hard edge on its dark field, and which
exists for Android's circle. There is no larger original in the repository, so this enlarges with Lanczos: softer
than a drawing made at 1024, and the day one exists it replaces the source here.

    python3 tools/build-ios-icon.py

Writes mobile/assets/AppIcon-1024.png, which mobile/scripts/prepare.mjs copies into the generated Xcode project.
Needs Pillow.
"""

from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/resources/static/img/icon-512.png"
OUT = ROOT / "mobile/assets/AppIcon-1024.png"

icon = Image.open(SOURCE).convert("RGB").resize((1024, 1024), Image.LANCZOS)
OUT.parent.mkdir(parents=True, exist_ok=True)
icon.save(OUT, optimize=True)
print(f"{OUT.relative_to(ROOT)}: {icon.size[0]}x{icon.size[1]} {icon.mode}")
