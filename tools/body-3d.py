#!/usr/bin/env python3
"""Il corpo in 3D della Home (recovery-3d.js), dal modello human-muscle-rig.

    python3 -I tools/body-3d.py <cartella con la release maschile> <cartella con quella femminile>

Legge di ogni release la superficie leggera (`*.lite.glb`) e i suoi metadati (`*.json`), e scrive
`src/main/resources/static/img/corpo/corpo-3d-{maschio,femmina}-<versione>.bin`: un'intestazione JSON e i vertici
compatti (un quarto del GLB, che porta anche scheletro e pesi che qui non servono).

Tutta l'anatomia sta qui, non nello script della pagina: quali celle del modello sono ogni `Muscle` di Myono, e dove sta
sulla pelle ogni `BodyPlace`. `TheRecoveryIn3dTest` chiede che nei due file ci siano tutti.

Il modello è di Robin Neubauer, CC BY 4.0, adattato da BodyParts3D (CC BY 4.0): il credito sta nel piede dell'app
(`footer.bodyModel`) e nell'intestazione di ogni file. Una versione nuova prende un nome nuovo: le immagini si tengono
in cache un anno. Serve numpy.
"""
import json
import struct
import sys
from pathlib import Path

import numpy as np

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/static/img/corpo"

# Each Muscle of Myono as groups of the model, or single structures of it (without the side).
MUSCLES = {
    "ABDOMINALS": ["abs", "obliques"],
    "ABDUCTORS": ["hip_abductors"],
    "ADDUCTORS": ["adductors"],
    "BICEPS": ["biceps"],
    "CALVES": ["calves"],
    "CHEST": ["chest"],
    "FOREARMS": ["forearm_flexors", "forearm_extensors"],
    "GLUTES": ["gluteus_maximus", "gluteus_medius"],
    "HAMSTRINGS": ["hamstrings"],
    "LATS": ["lats"],
    "LOWER_BACK": ["lower_back"],
    "MIDDLE_BACK": ["upper_back", "trapezius_middle", "trapezius_lower"],
    "NECK": ["neck"],
    "QUADRICEPS": ["quads"],
    "SHOULDERS": ["shoulders"],
    "TRAPS": ["trapezius_upper"],
    "TRICEPS": ["triceps"],
    "TIBIALIS": ["shins"],
}

# The spinal muscles run the whole back: as the lower back they show only under the lumbar fascia and the lats.
LUMBAR_COVERS = ("thoracolumbar_fascia", "latissimus_dorsi")

# Each BodyPlace on the right side of the body: between two joints (a, b, how far), then metres outwards and upwards,
# and the faces it is seen from. `paired` as in RecoveryFigure.PLACES: the others sit on the middle when no side is said.
F, B = "front", "back"
PLACES = {
    "HEAD": (False, "head", "head", 0, 0, .11, (F, B)),
    "FACE": (False, "head", "head", 0, 0, .07, (F,)),
    "NECK": (False, "neck_01", "neck_02", .5, .03, 0, (F, B)),
    "SHOULDER": (True, "upper_arm", "upper_arm", 0, .015, .01, (F, B)),
    "COLLARBONE": (True, "clavicle", "upper_arm", .7, 0, .03, (F, B)),
    "SHOULDER_BLADE": (True, "scapula", "upper_arm", .45, 0, -.04, (B,)),
    "CHEST": (False, "spine_05", "upper_arm", .5, 0, .02, (F,)),
    "STERNUM": (False, "spine_05", "spine_05", 0, 0, .03, (F,)),
    "RIBS": (True, "spine_04", "upper_arm", .6, 0, -.1, (F, B)),
    "UPPER_BACK": (False, "spine_05", "upper_arm", .2, 0, -.03, (B,)),
    "LOWER_BACK": (False, "spine_02", "thigh", .45, 0, .08, (B,)),
    "TAILBONE": (False, "pelvis", "pelvis", 0, 0, .02, (B,)),
    "CORE": (False, "spine_03", "thigh", .4, 0, .1, (F,)),
    "UPPER_ARM": (True, "upper_arm", "forearm", .55, 0, 0, (F, B)),
    "BICEPS": (True, "upper_arm", "forearm", .6, 0, 0, (F,)),
    "TRICEPS": (True, "upper_arm", "forearm", .5, 0, 0, (B,)),
    "ELBOW": (True, "forearm", "forearm", 0, 0, 0, (F, B)),
    "FOREARM": (True, "forearm", "hand", .45, 0, 0, (F, B)),
    "WRIST": (True, "forearm", "hand", .95, 0, 0, (F, B)),
    "HAND": (True, "forearm", "hand", 1.3, 0, 0, (F, B)),
    "HIP": (True, "thigh", "thigh", 0, .05, .06, (F, B)),
    "GROIN": (True, "thigh", "pelvis", .45, 0, -.07, (F,)),
    "GLUTES": (True, "thigh", "thigh", 0, 0, .02, (B,)),
    "THIGH": (True, "thigh", "shin", .55, 0, 0, (F, B)),
    "QUADS": (True, "thigh", "shin", .5, 0, 0, (F,)),
    "HAMSTRINGS": (True, "thigh", "shin", .55, 0, 0, (B,)),
    "KNEE": (True, "shin", "shin", 0, 0, 0, (F, B)),
    "SHIN": (True, "shin", "foot", .45, 0, 0, (F,)),
    "CALF": (True, "shin", "foot", .35, 0, 0, (F, B)),
    "ACHILLES": (True, "shin", "foot", .85, 0, 0, (B,)),
    "ANKLE_FOOT": (True, "shin", "foot", .97, 0, 0, (F, B)),
    "FOOT": (True, "foot", "foot", 0, 0, -.045, (F, B)),
}

LIFT = .006    # and how far off the skin it floats, so the body does not hide it


def glb(path):
    """The mesh of a GLB with one primitive: positions, normals, texture coordinates, indices."""
    raw = path.read_bytes()
    length = struct.unpack_from("<I", raw, 12)[0]
    doc = json.loads(raw[20:20 + length])
    binary = raw[28 + length:]
    kinds = {5120: "i1", 5121: "u1", 5122: "<i2", 5123: "<u2", 5125: "<u4", 5126: "<f4"}
    width = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}

    def read(index):
        accessor = doc["accessors"][index]
        view = doc["bufferViews"][accessor["bufferView"]]
        kind, n = np.dtype(kinds[accessor["componentType"]]), width[accessor["type"]]
        start = view.get("byteOffset", 0) + accessor.get("byteOffset", 0)
        stride = view.get("byteStride") or kind.itemsize * n
        rows = np.lib.stride_tricks.as_strided(np.frombuffer(binary, np.uint8, offset=start),
                                               (accessor["count"], kind.itemsize * n), (stride, 1))
        return np.ascontiguousarray(rows).view(kind).reshape(accessor["count"], n)

    (mesh,) = doc["meshes"]
    (primitive,) = mesh["primitives"]
    attributes = primitive["attributes"]
    return (read(attributes["POSITION"]).astype(np.float64), read(attributes["NORMAL"]).astype(np.float64),
            read(attributes["TEXCOORD_0"]).astype(np.float64), read(primitive["indices"]).reshape(-1))


def side_of(structure):
    return structure["side"] if structure.get("side") in ("right", "left") else "mid"


def muscles(meta):
    """The palette cells of each Muscle, by side: its structures, the fascia over them, the patches they show through."""
    by_id = {s["id"]: s for s in meta["structures"]}
    in_group = {g["id"]: set(g["structures"]) for g in meta["groups"]}
    patches = [p for p in meta["patches"] if "lite" in p.get("variants", ["lite"])]
    out = {}
    for muscle, names in MUSCLES.items():
        ids = set()
        for name in names:
            found = in_group.get(name) or {s["id"] for s in meta["structures"] if s.get("base", s["id"]) == name}
            if not found:
                raise SystemExit(f"{muscle}: il modello non ha né un gruppo né una struttura «{name}»")
            ids |= found
        cells = {"right": set(), "left": set(), "mid": set()}
        for sid in ids:
            s = by_id[sid]
            cells[side_of(s)].add(s["cell"])
            for over in s.get("surface", []):
                cells[side_of(s)].add(by_id[over]["cell"])
        for p in patches:
            lumbar_only = muscle == "LOWER_BACK" and not p["covering"].startswith(LUMBAR_COVERS)
            if p["covering"] in ids or (not lumbar_only and ids & set(p["deep"])):
                cells[side_of(by_id[p["covering"]])].add(p["cell"])
        out[muscle] = {side: sorted(found) for side, found in cells.items() if found}
    return out


def spots(meta, positions, indices):
    """Where each place is on the skin: for the right, the left and (the places the body has one of) the middle."""
    joints = {j["name"]: np.array(j["position"]) for j in meta["joints"]}

    def joint(name):
        return joints[name] if name in joints else joints[name + "_r"]

    corners = positions[indices.reshape(-1, 3)]
    first, edge1, edge2 = corners[:, 0], corners[:, 1] - corners[:, 0], corners[:, 2] - corners[:, 0]
    area = edge1[:, 0] * edge2[:, 1] - edge1[:, 1] * edge2[:, 0]
    flat = np.abs(area) < 1e-12

    def on_skin(x, y, face):
        """The skin a line through (x, y) meets first from that face; off the body, the nearest vertex."""
        with np.errstate(divide="ignore", invalid="ignore"):
            u = ((x - first[:, 0]) * edge2[:, 1] - (y - first[:, 1]) * edge2[:, 0]) / area
            v = (edge1[:, 0] * (y - first[:, 1]) - edge1[:, 1] * (x - first[:, 0])) / area
        met = np.flatnonzero(~flat & (u >= 0) & (v >= 0) & (u + v <= 1))
        if met.size:
            z = first[met, 2] + u[met] * edge1[met, 2] + v[met] * edge2[met, 2]
            depth = float(z.max() if face == F else z.min())
        else:
            x, y, depth = (float(c) for c in positions[int(np.argmin((positions[:, 0] - x) ** 2 + (positions[:, 1] - y) ** 2))])
        return [round(float(x), 4), round(float(y), 4), round(depth + (LIFT if face == F else -LIFT), 4), 1 if face == F else -1]

    out = {}
    for place, (paired, a, b, along, outwards, up, faces) in PLACES.items():
        at = joint(a) + (joint(b) - joint(a)) * along
        # The right of the body is on -X: outwards is further that way, and a point on the middle line still takes a side.
        x, y = min(at[0], -.0) - outwards, at[1] + up
        entry = {"right": [on_skin(x, y, f) for f in faces], "left": [on_skin(-x, y, f) for f in faces]}
        if not paired:
            entry["mid"] = [on_skin(0, y, f) for f in faces]
        out[place] = entry
    return out


def build(release, name):
    (model,) = release.glob("*.lite.glb")
    (described,) = [p for p in release.glob("*.json") if not p.name.endswith(".build.json")]
    meta = json.loads(described.read_text(encoding="utf-8"))
    positions, normals, uv, indices = glb(model)
    palette = meta["palette"]
    if len(positions) > 65535:
        raise SystemExit(f"{model.name}: troppi vertici per indici a 16 bit")

    low, high = positions.min(axis=0), positions.max(axis=0)
    packed = np.round((positions - low) / (high - low) * 65535).astype("<u2")
    cell = np.floor(uv[:, 0] * palette["cells"]).astype("<u2")
    shade = np.clip((uv[:, 1] * palette["rows"] - .5) / (palette["rows"] - 1), 0, 1)
    lit = np.empty((len(positions), 4), np.uint8)
    lit[:, :3] = np.round(normals / np.linalg.norm(normals, axis=1, keepdims=True) * 127).astype(np.int8).view(np.uint8)
    lit[:, 3] = np.round(shade * 255)

    head = {
        "model": meta["name"], "version": meta["version"], "attribution": meta["attribution"],
        "changes": "Adapted for Myono: the lite surface only, positions and normals quantised, no skeleton.",
        "vertices": len(positions), "indices": len(indices), "cells": palette["cells"], "shadeMin": palette["shadeMin"],
        "low": [round(float(v), 5) for v in low], "high": [round(float(v), 5) for v in high],
        "muscles": muscles(meta), "places": spots(meta, positions, indices),
    }
    text = json.dumps(head, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    text += b" " * (-len(text) % 4)

    def padded(data):
        return data + b"\0" * (-len(data) % 4)

    target = OUT / f"corpo-3d-{name}-{meta['version']}.bin"
    target.write_bytes(b"MY3D" + struct.pack("<I", len(text)) + text + padded(packed.tobytes()) + lit.tobytes()
                       + padded(cell.tobytes()) + indices.astype("<u2").tobytes())
    print(f"{target.name}: {len(positions)} vertici, {len(indices) // 3} triangoli, {target.stat().st_size // 1024} KB")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    build(Path(sys.argv[1]), "maschio")
    build(Path(sys.argv[2]), "femmina")
