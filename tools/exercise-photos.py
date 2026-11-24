#!/usr/bin/env python3
"""Le immagini degli esercizi del catalogo: le foto di free-exercise-db (26/10) e le illustrazioni di RepDB (24/11).

Luca, 25/10: «Vorrei mettere anche le img? È possibile?», poi «a colori, com'erano» e «il movimento»: le due foto della
sorgente, partenza e arrivo, che si alternano. Il 04/10 il catalogo era nato senza foto («non importare le foto»,
docs/lavoro/CATALOGO-ESERCIZI.md §3); la sorgente le ha nello stesso commit dei dati, con la stessa licenza (Unlicense).

Il 24/11, «Trova un GitHub per CrossFit con immagini degli esercizi e caricalo sull'app»: gli esercizi nostri (`own_…`),
quasi tutti del CrossFit e dell'Hyrox, erano senza immagine perché free-exercise-db non li ha. Quelli con
`"illustration"` nel catalogo la prendono da RepDB, dal commit fissato: `-start` e `-peak` per due pose, `-main` per una.
La licenza di RepDB chiede la citazione visibile (il piè di pagina dell'app, `footer.exerciseData`) e vieta di
ridistribuire i file come raccolta: restano nel repository privato e nell'app.

Per ogni esercizio con le immagini ne scrive due misure in WebP, con il nome dell'id nostro:
- src/main/resources/static/img/esercizi/<id>-<n>.webp, larga 480: il foglio che si apre toccando la miniatura;
- src/main/resources/static/img/esercizi/mini/<id>-<n>.webp, larga 256: la miniatura da 56 punti, a tre pixel per punto.
<n> è 0 per la partenza (o la posa sola) e 1 per l'arrivo.

Gli esercizi nostri senza illustrazione restano senza. Chi aggiunge al catalogo un esercizio della sorgente, o
un'illustrazione, rilancia questo strumento: `EveryCatalogPhotoIsThereTest` è rossa finché i file non ci sono. Un file
già scritto non si riscrive: le immagini restano in cache un anno (src/main/resources/static/CLAUDE.md), e una foto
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
REPDB = "https://raw.githubusercontent.com/RepDB/exercise-dataset/f12da458a90f353a86c953f204304d5a8bd98275/images/flat/{id}-{pose}.webp"
SIZES = {OUT: 480, OUT / "mini": 256}


def sources(exercise):
    """Gli indirizzi delle immagini di un esercizio, nell'ordine dei numeri dei file: nessuno se non ne ha."""
    if exercise.get("source") == "free-exercise-db":
        return [SOURCE.format(id=exercise["id"], n=n) for n in (0, 1)]
    drawing = exercise.get("illustration")
    if drawing:
        poses = ("start", "peak") if drawing["poses"] == 2 else ("main",)
        return [REPDB.format(id=drawing["repdb"], pose=pose) for pose in poses]
    return []


def main():
    exercises = json.loads(CATALOG.read_text(encoding="utf-8"))["exercises"]
    for folder in SIZES:
        folder.mkdir(parents=True, exist_ok=True)
    counted = written = 0
    for exercise in exercises:
        urls = sources(exercise)
        counted += bool(urls)
        for n, url in enumerate(urls):
            targets = [(folder / f"{exercise['id']}-{n}.webp", width) for folder, width in SIZES.items()]
            if all(path.exists() for path, _ in targets):
                continue
            with urllib.request.urlopen(url, timeout=30) as answer:
                photo = Image.open(io.BytesIO(answer.read())).convert("RGB")
            for path, width in targets:
                small = photo.resize((width, round(photo.height * width / photo.width)), Image.LANCZOS)
                small.save(path, "WEBP", quality=72, method=6)
                written += 1
    print(f"{counted} esercizi con le immagini, {written} file scritti")


if __name__ == "__main__":
    main()
