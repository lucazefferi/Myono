#!/usr/bin/env python3
"""Le immagini degli esercizi del catalogo: le foto di free-exercise-db (26/10) e le illustrazioni di RepDB (24/11).

Luca, 25/10: «Vorrei mettere anche le img? È possibile?», poi «a colori, com'erano» e «il movimento»: le due foto della
sorgente, partenza e arrivo, che si alternano. Il 04/10 il catalogo era nato senza foto («non importare le foto»,
docs/lavoro/CATALOGO-ESERCIZI.md §3); la sorgente le ha nello stesso commit dei dati, con la stessa licenza (Unlicense).

Il 24/11, «Trova un GitHub per CrossFit con immagini degli esercizi e caricalo sull'app», poi «Sostituisci tutte le
immagini realistiche per avere un solo stile» e «Ogni esercizio deve avere un immagine correlata SEMPRE»: ogni esercizio
con `"illustration"` nel catalogo prende il disegno di RepDB, dal commit fissato (`-start` e `-peak` per due pose, `-main`
per una), e la foto resta solo ai sedici di free-exercise-db che in RepDB non hanno un equivalente. La licenza di RepDB
chiede la citazione visibile (il piè di pagina dell'app, `footer.exerciseData`), vieta di ridistribuire i file come
raccolta (restano nel repository privato e nell'app) e vieta di usarli con modelli generativi.

Per ogni esercizio scrive due misure in WebP, con il nome dell'id nostro, nella cartella che il catalogo gli dà
(`CatalogExercise.picture`): i disegni in `static/img/esercizi/disegni/`, le foto in `static/img/esercizi/`:
- <cartella>/<id>-<n>.webp, larga 480: il foglio che si apre toccando la miniatura;
- <cartella>/mini/<id>-<n>.webp, larga 256: la miniatura da 56 punti, a tre pixel per punto.
<n> è 0 per la partenza (o la posa sola) e 1 per l'arrivo.

Chi aggiunge un esercizio al catalogo gli dà un disegno (o, della sorgente, la foto) e rilancia questo strumento:
`EveryCatalogPhotoIsThereTest` è rossa finché i file non ci sono, e anche se un esercizio resta senza immagine. Un file
già scritto non si riscrive, e uno che non serve più si toglie a mano: la prova lo segna. Le immagini restano in cache
un anno (src/main/resources/static/CLAUDE.md): un'immagine cambiata prende un nome nuovo, per questo i disegni hanno una
cartella loro.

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
PHOTOS = ROOT / "src/main/resources/static/img/esercizi"
DRAWINGS = PHOTOS / "disegni"
SOURCE = "https://raw.githubusercontent.com/yuhonas/free-exercise-db/f00c92c7/exercises/{id}/{n}.jpg"
REPDB = "https://raw.githubusercontent.com/RepDB/exercise-dataset/f12da458a90f353a86c953f204304d5a8bd98275/images/flat/{id}-{pose}.webp"


def sources(exercise):
    """La cartella e gli indirizzi delle immagini di un esercizio, nell'ordine dei numeri dei file: il disegno vince
    sulla foto, come in CatalogExercise.picture; nessuno se non ne ha."""
    drawing = exercise.get("illustration")
    if drawing and drawing["repdb"].startswith("own-"):
        # Un disegno nostro (04/12, il thruster con kettlebell mandato da Luca): i file sono nel repository, e RepDB non
        # l'ha. Non si scarica niente.
        return DRAWINGS, []
    if drawing:
        poses = ("start", "peak") if drawing["poses"] == 2 else ("main",)
        return DRAWINGS, [REPDB.format(id=drawing["repdb"], pose=pose) for pose in poses]
    if exercise.get("source") == "free-exercise-db":
        return PHOTOS, [SOURCE.format(id=exercise["id"], n=n) for n in (0, 1)]
    return None, []


def main():
    exercises = json.loads(CATALOG.read_text(encoding="utf-8"))["exercises"]
    counted = written = 0
    for exercise in exercises:
        folder, urls = sources(exercise)
        counted += bool(urls)
        if not urls:
            continue
        sizes = {folder: 480, folder / "mini": 256}
        for path in sizes:
            path.mkdir(parents=True, exist_ok=True)
        for n, url in enumerate(urls):
            targets = [(where / f"{exercise['id']}-{n}.webp", width) for where, width in sizes.items()]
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
