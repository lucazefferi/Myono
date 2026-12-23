#!/usr/bin/env python3
"""Le figure e le forme dei gruppi muscolari di «Cosa hai allenato» (13/12, i due disegni di Luca).

Due disegni, quattro figure ciascuno (uomo fronte e retro, donna fronte e retro, su fondo bianco):

- il disegno PIATTO (muscoli grigi pieni, linee bianche fra l'uno e l'altro, 1536 x 1024) per la carta: ogni muscolo è
  una macchia scura a sé, e il gruppo è l'elenco delle sue macchie (GROUPS, per numero di componente);
- il disegno STRIATO (muscoli con le fibre, 1536 x 1024) per la vista grande: i gruppi da un seme per gruppo (SEEDS) e uno
  spartiacque sul disegno sfocato; i lombari sono la zona chiara al centro della schiena (LUMBAR).

Scrive in static/img/corpo le figure piatte (alte 700), le figure striate e il loro strato delle fibre (alti 955), e
src/main/java/app/myono/dto/MuscleShapes.java con i tracciati SVG nelle coordinate delle immagini.

    python3 tools/muscle-shapes.py <disegno-piatto.png> <disegno-striato.png>

Un'immagine che cambia prende un nome nuovo: sotto /img un file resta un anno nella cache del telefono (13/12, la
sagoma bianca rimasta sotto i muscoli nuovi; src/main/resources/static/CLAUDE.md).

Serve OpenCV (cv2), numpy e Pillow. Un numero di componente cambia solo se cambia il disegno: allora si rifà l'elenco
guardando le macchie numerate (il terzo argomento facoltativo, una cartella, ne scrive le immagini).
"""
import sys
from pathlib import Path
import cv2
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/java/app/myono/dto/MuscleShapes.java"
IMG = ROOT / "src/main/resources/static/img/corpo"
FILES = {'male_front': 'maschio-fronte', 'male_back': 'maschio-retro',
         'female_front': 'femmina-fronte', 'female_back': 'femmina-retro'}
KEYS = {'male_front': 'MALE_FRONT', 'male_back': 'MALE_BACK', 'female_front': 'FEMALE_FRONT', 'female_back': 'FEMALE_BACK'}

# Seen from the front, the outer band of the lower leg is the tibialis and the side of the calf in one piece: it lights with the
# calves too (Luca, 23/12, circling it grey: «i polpacci devono essere tutti illuminati anche da davanti»).
SHARED = {'CALVES': 'TIBIALIS'}

# --- the flat drawing: one component per muscle
FLAT_BOX = {'male_front': (57, 422), 'male_back': (452, 800), 'female_front': (848, 1157), 'female_back': (1191, 1498)}
FLAT_Y = (25, 978)
FLAT_HEIGHT = 700
GROUPS = {
    'male_front': {'NECK': [1, 2], 'TRAPS': [3, 4], 'SHOULDERS': [5, 6], 'CHEST': [7, 8], 'BICEPS': [9, 10], 'TRICEPS': [11, 12],
                   'FOREARMS': [19, 20, 23, 24, 25, 26], 'ABDOMINALS': [13, 14, 15, 16, 17, 18, 21, 22, 27, 28],
                   'ADDUCTORS': [31, 32], 'QUADRICEPS': [29, 30, 33, 34, 35, 36, 38, 39], 'TIBIALIS': [40, 41],
                   'CALVES': [42, 43, 44, 45]},
    'male_back': {'TRAPS': [1, 2, 3, 4, 11, 12], 'SHOULDERS': [7, 8, 9, 10], 'MIDDLE_BACK': [13, 14], 'LATS': [17, 18],
                  'LOWER_BACK': [21, 22], 'TRICEPS': [15, 16], 'FOREARMS': [19, 20, 23, 24, 25], 'ABDUCTORS': [26, 27],
                  'GLUTES': [28, 29], 'HAMSTRINGS': [30, 31, 32, 33, 34, 35], 'CALVES': [36, 37, 38, 39, 40, 41, 42, 43, 44, 45]},
    'female_front': {'NECK': [1, 2], 'TRAPS': [3, 4], 'SHOULDERS': [5, 6], 'CHEST': [7, 8], 'BICEPS': [9, 10],
                     'TRICEPS': [11, 12], 'FOREARMS': [19, 20, 23, 24, 25, 26],
                     'ABDOMINALS': [13, 14, 15, 16, 17, 18, 21, 22, 27, 28], 'ADDUCTORS': [31, 32],
                     'QUADRICEPS': [29, 30, 35, 36, 37, 38, 39, 40], 'TIBIALIS': [41, 42], 'CALVES': [43, 44]},
    # The right arm's triceps and forearm are one piece in the drawing: cut where the left forearm (13) begins.
    'female_back': {'TRAPS': [2, 4], 'SHOULDERS': [5, 6], 'MIDDLE_BACK': [7, 8], 'LATS': [11, 12], 'TRICEPS': [10, '9top'],
                    'FOREARMS': [13, 14, 15, 16, '9bottom'], 'ABDUCTORS': [17, 18], 'GLUTES': [19, 20],
                    'HAMSTRINGS': [22, 23, 24, 25, 26, 27], 'CALVES': [28, 29, 30, 31, 32, 33, 34, 35, 36, 37]},
}

# --- the striated drawing: a seed per group, left side, mirrored
STRIPED_BOX = {'male_front': (80, 432), 'male_back': (473, 823), 'female_front': (859, 1156), 'female_back': (1201, 1506)}
STRIPED_CENTRE = {'male_front': 256, 'male_back': 648, 'female_front': 1007.5, 'female_back': 1353.5}
STRIPED_Y = (20, 975)
SEEDS = {
    'male_front': {'TRAPS': [(120, 167)], 'NECK': [(152, 150)], 'SHOULDERS': [(60, 207)], 'CHEST': [(123, 227)],
                   'BICEPS': [(67, 293)], 'TRICEPS': [(37, 287)], 'FOREARMS': [(37, 383), (17, 420)],
                   'ABDOMINALS': [(153, 287), (153, 400), (113, 333)], 'QUADRICEPS': [(93, 510), (123, 570), (137, 490)],
                   'TIBIALIS': [(73, 747)], 'CALVES': [(110, 760)]},
    'male_back': {'TRAPS': [(120, 153), (160, 280)], 'SHOULDERS': [(45, 215), (70, 200)], 'MIDDLE_BACK': [(113, 213)],
                  'LATS': [(127, 287), (140, 347)], 'TRICEPS': [(40, 285), (60, 280), (45, 315)],
                  'FOREARMS': [(25, 400), (45, 380), (15, 420), (30, 440)], 'GLUTES': [(133, 453)],
                  'HAMSTRINGS': [(107, 587), (140, 587), (87, 550)],
                  'CALVES': [(87, 747), (123, 747), (93, 833), (120, 833)]},
    'female_front': {'TRAPS': [(107, 200)], 'NECK': [(130, 173)], 'SHOULDERS': [(57, 227)], 'CHEST': [(107, 253)],
                     'BICEPS': [(57, 300)], 'FOREARMS': [(37, 400), (27, 433)],
                     'ABDOMINALS': [(127, 320), (133, 433), (93, 347)], 'QUADRICEPS': [(80, 520), (105, 500), (115, 600)],
                     'TIBIALIS': [(83, 767)], 'CALVES': [(117, 753)]},
    'female_back': {'TRAPS': [(120, 200), (143, 240)], 'SHOULDERS': [(67, 220)], 'MIDDLE_BACK': [(107, 260)],
                    'LATS': [(117, 313)], 'TRICEPS': [(60, 287)], 'FOREARMS': [(40, 400), (27, 427)],
                    'GLUTES': [(113, 480)], 'HAMSTRINGS': [(87, 633), (120, 633), (70, 600)],
                    'CALVES': [(83, 760), (113, 760), (87, 847), (110, 847)]},
}
LUMBAR = {'male_back': (30, 300, 395), 'female_back': (28, 280, 410)}


def silhouette_alpha(grey):
    """The figure's own outline, filled, as an alpha channel: the white lines inside it stay part of the figure."""
    full = (cv2.GaussianBlur(grey, (0, 0), 0.8) < 246).astype(np.uint8)
    n, labels, stats, _ = cv2.connectedComponentsWithStats(full)
    full = (labels == 1 + np.argmax(stats[1:, 4])).astype(np.uint8)
    flood = full.copy()
    cv2.floodFill(flood, np.zeros((grey.shape[0] + 2, grey.shape[1] + 2), np.uint8), (0, 0), 2)
    return cv2.GaussianBlur(((flood != 2) * 255).astype(np.uint8), (0, 0), 0.7)


def path(mask, scale, epsilon, min_area):
    """The outline of a mask as an SVG path, smoothed on a four-times grid."""
    big = cv2.resize(mask.astype(np.uint8) * 255, None, fx=4, fy=4, interpolation=cv2.INTER_LINEAR)
    big = (cv2.GaussianBlur(big, (0, 0), 2) > 127).astype(np.uint8)
    contours, _ = cv2.findContours(big, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
    parts = []
    for c in contours:
        if cv2.contourArea(c) < min_area * 16:
            continue
        c = cv2.approxPolyDP(c, epsilon * 4, True)
        parts.append('M' + ' L'.join('%.1f %.1f' % (p[0][0] * scale / 4, p[0][1] * scale / 4) for p in c) + 'Z')
    return ''.join(parts)


def shared(groups):
    """The masks of the groups, each with the piece it lights together with another one."""
    return {m: mask | groups[SHARED[m]] if SHARED.get(m) in groups else mask for m, mask in groups.items()}


def save_grey(grey, alpha, file):
    Image.fromarray(np.dstack([grey, alpha]), 'LA').save(file, optimize=True)


def flat(drawing, name, debug):
    x0, x1 = FLAT_BOX[name]
    grey = drawing[FLAT_Y[0]:FLAT_Y[1], x0:x1]
    h, w = grey.shape
    muscles = (cv2.GaussianBlur(grey, (0, 0), 0.8) < 165).astype(np.uint8)
    n, labels, stats, centres = cv2.connectedComponentsWithStats(muscles, connectivity=4)
    if debug:
        vis = cv2.resize(cv2.cvtColor(grey, cv2.COLOR_GRAY2BGR), None, fx=2, fy=2)
        for i in range(1, n):
            if stats[i, 4] >= 30:
                cv2.putText(vis, str(i), (int(centres[i][0] * 2) - 8, int(centres[i][1] * 2) + 5),
                            cv2.FONT_HERSHEY_SIMPLEX, 0.45, (0, 0, 255), 1)
        cv2.imwrite(str(Path(debug) / f'macchie-{name}.png'), vis)
    split = np.nonzero(labels == 13)[0].min() if name == 'female_back' else 0
    used, groups = set(), {}
    for muscle, ids in GROUPS[name].items():
        mask = np.zeros((h, w), bool)
        for i in ids:
            if i == '9top':
                piece = labels == 9
                piece[split:] = False
            elif i == '9bottom':
                piece = labels == 9
                piece[:split] = False
            else:
                piece = labels == i
            used.add(9 if isinstance(i, str) else i)
            mask |= piece
        groups[muscle] = mask
    missed = [i for i in range(1, n) if i not in used and stats[i, 4] >= 30]
    if missed:
        sys.exit(f'{name}: macchie senza gruppo {missed}: il disegno è cambiato, rifai GROUPS')
    out = {m: path(mask, FLAT_HEIGHT / h, 0.5, 12) for m, mask in shared(groups).items()}
    width = round(w * FLAT_HEIGHT / h)
    small = cv2.resize(grey, (width, FLAT_HEIGHT), interpolation=cv2.INTER_AREA)
    alpha = cv2.resize(silhouette_alpha(grey), (width, FLAT_HEIGHT), interpolation=cv2.INTER_AREA)
    save_grey(small, alpha, IMG / f'{FILES[name]}-piatta.png')
    return width, FLAT_HEIGHT, out


def striped(drawing, name):
    x0, x1 = STRIPED_BOX[name]
    grey = cv2.cvtColor(drawing, cv2.COLOR_BGR2GRAY)[STRIPED_Y[0]:STRIPED_Y[1], x0:x1]
    h, w = grey.shape
    cx = STRIPED_CENTRE[name] - x0
    blurred = cv2.GaussianBlur(grey, (0, 0), 1.0)
    figure = blurred < 238
    muscles = cv2.morphologyEx((blurred < 192).astype(np.uint8), cv2.MORPH_OPEN, np.ones((3, 3), np.uint8)).astype(bool)
    markers = np.zeros((h, w), np.int32)
    labels = {}
    for muscle, points in SEEDS[name].items():
        labels[muscle] = 10 + len(labels)
        for (x, y) in points:
            for xx in (x, 2 * cx - x):
                cv2.circle(markers, (int(xx), int(y)), 3, labels[muscle], -1)
    markers[~muscles] = 1
    ws = cv2.watershed(cv2.cvtColor(blurred, cv2.COLOR_GRAY2BGR), markers)
    ring = np.ones((3, 3), np.uint8)
    groups = {m: (ws == l) | ((ws == -1) & muscles & (cv2.dilate((ws == l).astype(np.uint8), ring) > 0))
              for m, l in labels.items()}
    # A piece no seed reached goes to the nearest group.
    owner = np.zeros((h, w), np.int32)
    names = list(groups)
    for i, m in enumerate(names):
        owner[groups[m]] = i + 1
    alone = muscles & (owner == 0)
    if alone.any():
        _, nearest = cv2.distanceTransformWithLabels((owner == 0).astype(np.uint8), cv2.DIST_L2, 5,
                                                     labelType=cv2.DIST_LABEL_PIXEL)
        ys, xs = np.nonzero(owner > 0)
        lut = np.zeros(nearest.max() + 1, np.int32)
        lut[nearest[ys, xs]] = owner[ys, xs]
        for i, m in enumerate(names):
            groups[m] = groups[m] | (alone & (lut[nearest] == i + 1))
    if name in LUMBAR:
        half, top, bottom = LUMBAR[name]
        box = np.zeros((h, w), bool)
        box[top:bottom, int(cx - half):int(cx + half)] = True
        lumbar = cv2.morphologyEx((figure & ~muscles & box).astype(np.uint8), cv2.MORPH_OPEN, np.ones((5, 5), np.uint8))
        groups['LOWER_BACK'] = lumbar.astype(bool)
    out = {m: path(mask, 1, 0.5, 6) for m, mask in shared(groups).items()}
    alpha = silhouette_alpha(grey)
    save_grey(grey, alpha, IMG / f'{FILES[name]}-striato.png')
    # The fibres: the muscles brightened so that their middle grey is white, alone; multiplied onto the colour they keep the
    # drawing's lines and shading, and as the colour's mask they keep the white separations white.
    fibre_alpha = ((cv2.GaussianBlur(grey, (0, 0), 1.0) < 196) * 255).astype(np.uint8)
    lumbar_alpha = (groups.get('LOWER_BACK', np.zeros((h, w), bool)) * 255).astype(np.uint8)
    fibres = np.clip(grey.astype(np.float32) * 255 / 176, 0, 255).astype(np.uint8)
    fibres[lumbar_alpha > 0] = 255
    save_grey(fibres, np.maximum(fibre_alpha, lumbar_alpha), IMG / f'{FILES[name]}-fibre.png')
    return w, h, out


def literal(d, width=600):
    """A path as Java string literals of at most `width` characters joined with +: one literal of thousands of characters
    overflows the regex of the tests that read the sources (TheBudgetLockDoesNotPinTest)."""
    chunks, rest = [], d
    while len(rest) > width:
        cut = rest.rfind(' ', 0, width) + 1
        chunks.append(rest[:cut])
        rest = rest[cut:]
    chunks.append(rest)
    return '\n                            + '.join(f'"{c}"' for c in chunks)


def block(key, width, height, shapes):
    entries = ',\n'.join(f'                    Map.entry(Muscle.{m}, {literal(d)})' for m, d in sorted(shapes.items()) if d)
    return (f'    static final MuscleFigure.Drawn {key} = new MuscleFigure.Drawn({width}, {height},\n'
            f'            Map.ofEntries(\n{entries}));\n')


def main():
    flat_drawing = cv2.imread(sys.argv[1], cv2.IMREAD_GRAYSCALE)
    striped_drawing = cv2.imread(sys.argv[2])
    debug = sys.argv[3] if len(sys.argv) > 3 else None
    blocks = []
    for name, key in KEYS.items():
        blocks.append(block(key, *flat(flat_drawing, name, debug)))
    for name, key in KEYS.items():
        blocks.append(block(key + '_STRIPED', *striped(striped_drawing, name)))
    head = '''package app.myono.dto;

import java.util.Map;

import app.myono.dto.CatalogExercise.Muscle;

/**
 * The four figures of «Cosa hai allenato», twice: flat for the card, striated for the large view (13/12, Luca's two
 * drawings). Each muscle group as an SVG path in the coordinates of its image in {@code static/img/corpo}. Generated by
 * {@code tools/muscle-shapes.py}: do not edit by hand, run the tool again.
 */
final class MuscleShapes {

    private MuscleShapes() {
    }

'''
    OUT.write_text(head + '\n'.join(blocks) + '}\n', encoding='utf-8')
    print('scritto', OUT)


if __name__ == '__main__':
    main()
