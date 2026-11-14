#!/usr/bin/env python3
"""Mette gli screenshot dell'applicazione dentro il deck, come dati e non come collegamenti.

Perche' incorporati e non file accanto all'HTML: il deck viaggia. Finisce in allegato a un'email,
aperto da una cartella scaricata, stampato in PDF, pubblicato come pagina singola. In tutti questi
casi un <img src="img/home.png"> e' un rettangolo rotto, e un rettangolo rotto in un deck per un
investitore vale meno di nessuna immagine.

Ogni <img> del deck porta un data-shot con il nome dello scatto. Questo script ridimensiona il PNG
corrispondente e ne riscrive il src come data: URI. E' ripetibile: rilanciarlo dopo aver rifatto gli
screenshot aggiorna le immagini e lascia stare tutto il resto del file.

    python3 tools/embed-shots.py <cartella-degli-screenshot>

Gli scatti si fanno a 390x844 con deviceScaleFactor 2, cioe' 780 pixel di larghezza. Nel deck i
telefoni sono larghi circa 200, quindi 440 e' gia' il doppio di quello che serve: piu' di cosi'
sarebbero megabyte di file per pixel che nessuno vede.
"""
import base64
import io
import re
import sys
from pathlib import Path

from PIL import Image

DECK = Path(__file__).resolve().parent.parent / "docs" / "prodotto" / "pitch" / "myono-deck.html"
LARGHEZZA = 440

# src="..." dentro un tag che porta un data-shot, in qualunque ordine i due attributi compaiano.
IMG = re.compile(r'<img\b[^>]*?>', re.S)
SHOT = re.compile(r'data-shot="([^"]+)"')
SRC = re.compile(r'src="[^"]*"')


def dati(png: Path) -> str:
    """Il PNG ridimensionato, come data: URI."""
    with Image.open(png) as immagine:
        altezza = round(immagine.height * LARGHEZZA / immagine.width)
        piccola = immagine.convert("RGB").resize((LARGHEZZA, altezza), Image.LANCZOS)
        buffer = io.BytesIO()
        # optimize da solo, senza palette: l'interfaccia e' scura e piena di sfumature, e ridurla
        # a 256 colori le trasforma in fasce visibili proprio dove il prodotto sembra curato.
        piccola.save(buffer, format="PNG", optimize=True)
    return "data:image/png;base64," + base64.b64encode(buffer.getvalue()).decode("ascii")


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__)
        return 2
    cartella = Path(sys.argv[1])
    testo = DECK.read_text(encoding="utf-8")
    messi, mancanti = 0, []

    def sostituisci(match: "re.Match[str]") -> str:
        nonlocal messi
        tag = match.group(0)
        nome = SHOT.search(tag)
        if not nome:
            return tag
        png = cartella / f"{nome.group(1)}.png"
        if not png.exists():
            mancanti.append(png.name)
            return tag
        messi += 1
        return SRC.sub(lambda _: f'src="{dati(png)}"', tag, count=1)

    DECK.write_text(IMG.sub(sostituisci, testo), encoding="utf-8")
    print(f"{messi} immagini incorporate, {DECK.stat().st_size // 1024} KB in tutto")
    if mancanti:
        print("mancano:", ", ".join(mancanti))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
