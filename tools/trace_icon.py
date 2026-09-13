"""Ricalca un'icona in bianco e nero e ne ricava un path SVG in un riquadro 0..24.

Esiste perche' scrivere a mano i numeri di un path guardando un'immagine e' disegnare a occhi
chiusi: due tentativi hanno prodotto un manubrio che a schermo era un papillon e una scarpa che era
una macchia, e nel diff non si vedeva niente di strano - venti numeri plausibili e una sagoma
illeggibile. Vedi docs/DECISIONS.md, 2026-09-13 (9).

    python3 tools/trace_icon.py immagine.png 7.0

Stampa il path. Poi GUARDALO, non fidarti: qui c'e' Chromium, e

    chrome --headless --screenshot=out.png --window-size=1300,400 file://.../prova.html

costa meno di un altro giro di correzioni alla cieca.

L'epsilon e' la tolleranza della semplificazione in pixel dell'immagine di partenza: piu' alto,
meno punti e path piu' corto. Attorno a 7 su un'immagine da 800 pixel il contorno resta
indistinguibile dall'originale a occhio.
"""
import sys, math
from PIL import Image

def ink_mask(path, thr=128):
    """I pixel d'inchiostro, con il trasparente trattato come sfondo.

    Il passaggio sull'alfa non e' un dettaglio: un PNG con lo sfondo trasparente convertito
    direttamente in grigi da' nero dove non c'e' niente, e il contorno esce con centinaia di anse
    invece di una. Si e' visto subito - 559 anse per un manubrio - perche' il numero di anse viene
    stampato; senza quello sarebbe arrivato fino allo schermo.
    """
    im = Image.open(path)
    if im.mode in ("RGBA", "LA", "P"):
        im = im.convert("RGBA")
        sfondo = Image.new("RGBA", im.size, (255, 255, 255, 255))
        im = Image.alpha_composite(sfondo, im)
    im = im.convert("L")
    w, h = im.size
    px = im.load()
    return w, h, [[1 if px[x, y] < thr else 0 for x in range(w)] for y in range(h)]

def loops(w, h, m):
    """Bordi diretti dei pixel d'inchiostro, con l'interno sempre a destra."""
    edges = {}
    def add(a, b):
        edges.setdefault(a, []).append(b)
    for y in range(h):
        for x in range(w):
            if not m[y][x]:
                continue
            if y == 0 or not m[y-1][x]:   add((x, y), (x+1, y))
            if x == w-1 or not m[y][x+1]: add((x+1, y), (x+1, y+1))
            if y == h-1 or not m[y+1][x]: add((x+1, y+1), (x, y+1))
            if x == 0 or not m[y][x-1]:   add((x, y+1), (x, y))
    out = []
    while edges:
        start = next(iter(edges))
        loop = [start]
        cur = start
        while True:
            nxts = edges.get(cur)
            if not nxts:
                break
            nxt = nxts.pop()
            if not nxts:
                del edges[cur]
            cur = nxt
            if cur == start:
                break
            loop.append(cur)
        if len(loop) > 8:
            out.append(loop)
    return out

def rdp(pts, eps):
    if len(pts) < 3:
        return pts
    ax, ay = pts[0]
    bx, by = pts[-1]
    dx, dy = bx-ax, by-ay
    n = math.hypot(dx, dy)
    worst, wi = -1.0, 0
    for i in range(1, len(pts)-1):
        px, py = pts[i]
        d = abs(dx*(ay-py) - (ax-px)*dy) / n if n else math.hypot(px-ax, py-ay)
        if d > worst:
            worst, wi = d, i
    if worst <= eps:
        return [pts[0], pts[-1]]
    return rdp(pts[:wi+1], eps)[:-1] + rdp(pts[wi:], eps)

def smooth(pts, sharp=1.05):
    """Catmull-Rom -> cubiche, con gli spigoli veri lasciati spigolosi."""
    n = len(pts)
    out = ["M%s %s" % fmt(pts[0])]
    for i in range(n):
        p0, p1, p2, p3 = pts[(i-1) % n], pts[i], pts[(i+1) % n], pts[(i+2) % n]
        if angle(p0, p1, p2) > sharp or angle(p1, p2, p3) > sharp:
            out.append("L%s %s" % fmt(p2))
            continue
        c1 = (p1[0] + (p2[0]-p0[0])/6, p1[1] + (p2[1]-p0[1])/6)
        c2 = (p2[0] - (p3[0]-p1[0])/6, p2[1] - (p3[1]-p1[1])/6)
        out.append("C%s %s %s %s %s %s" % (fmt(c1) + fmt(c2) + fmt(p2)))
    out.append("Z")
    return "".join(out)

def angle(a, b, c):
    v1 = (b[0]-a[0], b[1]-a[1]); v2 = (c[0]-b[0], c[1]-b[1])
    n1 = math.hypot(*v1); n2 = math.hypot(*v2)
    if n1 == 0 or n2 == 0:
        return 0.0
    cos = max(-1.0, min(1.0, (v1[0]*v2[0] + v1[1]*v2[1]) / (n1*n2)))
    return math.acos(cos)

def fmt(p):
    return (trim(p[0]), trim(p[1]))

def trim(v):
    s = "%.2f" % v
    s = s.rstrip("0").rstrip(".")
    return s if s not in ("-0", "") else "0"

def convert(path, eps_px, box=24.0, pad=0.6):
    w, h, m = ink_mask(path)
    ls = loops(w, h, m)
    simple = [rdp(l + [l[0]], eps_px)[:-1] for l in ls]
    simple = [l for l in simple if len(l) >= 3]
    xs = [p[0] for l in simple for p in l]; ys = [p[1] for l in simple for p in l]
    x0, x1, y0, y1 = min(xs), max(xs), min(ys), max(ys)
    scale = (box - 2*pad) / max(x1-x0, y1-y0)
    ox = pad + (box - 2*pad - (x1-x0)*scale) / 2
    oy = pad + (box - 2*pad - (y1-y0)*scale) / 2
    placed = [[((p[0]-x0)*scale + ox, (p[1]-y0)*scale + oy) for p in l] for l in simple]
    return "".join(smooth(l) for l in placed), len(placed)

if __name__ == "__main__":
    d, n = convert(sys.argv[1], float(sys.argv[2]))
    print(n, len(d))
    print(d)
