#!/usr/bin/env python3
"""Le foto degli esercizi del catalogo, da free-exercise-db (26/10).

Luca, 25/10: «Vorrei mettere anche le img? È possibile?», poi «a colori, com'erano» e «il movimento»: le due foto della
sorgente, partenza e arrivo, che si alternano. Il 04/10 il catalogo era nato senza foto («non importare le foto»,
docs/lavoro/CATALOGO-ESERCIZI.md §3); la sorgente le ha nello stesso commit dei dati, con la stessa licenza (Unlicense).

Per ogni esercizio del catalogo con `"source": "free-exercise-db"` scarica `exercises/<id>/0.jpg` e `1.jpg` dal commit
fissato e ne scrive due misure in WebP:
- src/main/resources/static/img/esercizi/<id>-<n>.webp, larga 480: il foglio che si apre toccando la miniatura;
- src/main/resources/static/img/esercizi/mini/<id>-<n>.webp, larga 256: la miniatura da 56 punti, a tre pixel per punto.

Gli esercizi nostri (`hybrx_…`) non hanno foto e restano senza. Chi aggiunge al catalogo un esercizio della sorgente
rilancia questo strumento: `EveryCatalogPhotoIsThereTest` è rossa finché le quattro foto non ci sono. Un file già
scritto non si riscrive: le immagini restano in cache un anno (src/main/resources/static/CLAUDE.md), e una foto
cambiata prende un nome nuovo.

    python3 tools/exercise-photos.py

Serve Pillow, e la rete verso raw.githubusercontent.com.
"""

import io
import json
import urllib.request
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
CATALOG = ROOT / "src/main/resources/catalogo/esercizi.json"
OUT = ROOT / "src/main/resources/static/img/esercizi"
SOURCE = "https://raw.githubusercontent.com/yuhonas/free-exercise-db/f00c92c7/exercises/{id}/{n}.jpg"
SIZES = {OUT: 480, OUT / "mini": 256}


def main():
    exercises = json.loads(CATALOG.read_text(encoding="utf-8"))["exercises"]
    ids = [e["id"] for e in exercises if e.get("source") == "free-exercise-db"]
    for folder in SIZES:
        folder.mkdir(parents=True, exist_ok=True)
    written = 0
    for exercise_id in ids:
        for n in (0, 1):
            targets = [(folder / f"{exercise_id}-{n}.webp", width) for folder, width in SIZES.items()]
            if all(path.exists() for path, _ in targets):
                continue
            with urllib.request.urlopen(SOURCE.format(id=exercise_id, n=n), timeout=30) as answer:
                photo = Image.open(io.BytesIO(answer.read())).convert("RGB")
            for path, width in targets:
                small = photo.resize((width, round(photo.height * width / photo.width)), Image.LANCZOS)
                small.save(path, "WEBP", quality=72, method=6)
                written += 1
    print(f"{len(ids)} esercizi con foto, {written} file scritti")


if __name__ == "__main__":
    main()
