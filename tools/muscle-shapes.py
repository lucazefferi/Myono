#!/usr/bin/env python3
"""Le forme dei gruppi muscolari sulle quattro silhouette di «Muscoli al lavoro» (10/12, Davide: «i colori dei gruppi
muscolari devono essere aderenti alle linee presenti nel disegno»). Dal disegno che ha mandato lui (le quattro figure su
fondo scuro, 2576 x 1449): per ogni gruppo un seme al centro, uno spartiacque che si ferma sulle linee del disegno, un
limite attorno al gruppo dove una linea manca, i due lati mediati (la figura è simmetrica), e i contorni come tracciati
SVG nelle coordinate delle immagini alte 700 di static/img/corpo. Scrive src/main/java/app/myono/dto/MuscleShapes.java.

    python3 tools/muscle-shapes.py <disegno.jpg>

Serve OpenCV (cv2) e numpy. Le figure ritagliate in static/img/corpo vengono dallo stesso disegno, con lo stesso margine.
"""
import json, sys
from pathlib import Path
import cv2
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/java/app/myono/dto/MuscleShapes.java"
boxes={'maschio-fronte':(183,593,129,1319),'maschio-retro':(806,1216,129,1318),'femmina-fronte':(1453,1817,172,1319),'femmina-retro':(2028,2392,172,1318)}
# seeds: (muscle, fx, fy, rx, ry) - discs at muscle centres, mirrored when fx != .5
FRONT=[('SHOULDERS',.13,.24,.03,.02),('CHEST',.38,.29,.06,.02),('BICEPS',.12,.33,.015,.03),('FOREARMS',.07,.44,.012,.035),
 ('ABDOMINALS',.5,.39,.05,.06),('ADDUCTORS',.44,.60,.012,.025),('QUADRICEPS',.36,.66,.04,.07),('TIBIALIS',.38,.85,.012,.03),('NECK',.44,.165,.01,.008)]
BACK=[('TRAPS',.5,.23,.06,.02),('SHOULDERS',.13,.24,.03,.02),('MIDDLE_BACK',.43,.30,.025,.02),('LATS',.30,.36,.035,.035),
 ('LOWER_BACK',.5,.45,.03,.02),('TRICEPS',.11,.33,.015,.03),('FOREARMS',.07,.44,.012,.035),('GLUTES',.38,.55,.06,.03),
 ('HAMSTRINGS',.37,.69,.03,.06),('CALVES',.37,.83,.025,.04)]
NEUTRAL_FRONT=[(.5,.05),(.5,.10),(.05,.57),(.06,.51),(.10,.385),(.37,.97),(.38,.92),(.37,.76),(.5,.52),(.46,.50),(.25,.47),(.30,.40),(.38,.20)]
NEUTRAL_BACK=[(.5,.05),(.5,.10),(.05,.57),(.06,.51),(.10,.385),(.37,.97),(.38,.92),(.37,.765),(.5,.38),(.22,.45),(.5,.60)]
ENV={'SHOULDERS':(.075,.05),'CHEST':(.14,.05),'BICEPS':(.05,.065),'FOREARMS':(.045,.075),'ABDOMINALS':(.12,.11),'ADDUCTORS':(.04,.065),
 'QUADRICEPS':(.11,.14),'TIBIALIS':(.04,.075),'NECK':(.04,.03),'TRAPS':(.16,.07),'MIDDLE_BACK':(.08,.065),'LATS':(.10,.09),
 'LOWER_BACK':(.08,.055),'TRICEPS':(.05,.07),'GLUTES':(.13,.07),'HAMSTRINGS':(.09,.12),'CALVES':(.07,.08)}
def segment(im, name, spec, neutral):
    x0,x1,y0,y1=boxes[name]; pad=4
    c=im[y0-pad:y1+pad+1, x0-pad:x1+pad+1].copy()
    h,w=c.shape[:2]; W=x1-x0; H=y1-y0
    g=cv2.cvtColor(c,cv2.COLOR_BGR2GRAY)
    fig=(g>150).astype(np.uint8)
    fig=cv2.morphologyEx(fig,cv2.MORPH_CLOSE,np.ones((5,5),np.uint8))
    markers=np.zeros((h,w),np.int32)
    markers[cv2.erode(fig,np.ones((3,3),np.uint8))==0]=0
    markers[cv2.dilate(fig,np.ones((7,7),np.uint8))==0]=1
    labels={}
    for k,(m,fx,fy,rx,ry) in enumerate(spec):
        lab=labels.setdefault(m,10+len(labels))
        for x in ([fx] if abs(fx-.5)<.01 else [fx,1-fx]):
            cv2.ellipse(markers,(int(pad+x*W),int(pad+fy*H)),(max(2,int(rx*W)),max(2,int(ry*H))),0,0,360,lab,-1)
    for fx,fy in neutral:
        for x in ([fx] if abs(fx-.5)<.01 else [fx,1-fx]):
            cv2.circle(markers,(int(pad+x*W),int(pad+fy*H)),4,2,-1)
    markers[fig==0]=np.where(markers[fig==0]==1,1,1)
    # emphasise the drawing's lines: darker = edge
    edge=cv2.cvtColor(255-np.clip((255-g.astype(np.int32))*4,0,255).astype(np.uint8),cv2.COLOR_GRAY2BGR)
    ws=cv2.watershed(edge,markers.copy())
    # each group stays near where it is: the watershed follows the lines, the envelope stops a leak where a line is missing
    for m,lab in labels.items():
        env=np.zeros((h,w),np.uint8)
        for (mm,fx,fy,rx,ry) in spec:
            if mm!=m: continue
            ex,ey=ENV[m]
            for x in ([fx] if abs(fx-.5)<.01 else [fx,1-fx]):
                cv2.ellipse(env,(int(pad+x*W),int(pad+fy*H)),(int(ex*W*1.25),int(ey*H*1.25)),0,0,360,1,-1)
        ws[(ws==lab)&(env==0)]=2
    ws[fig==0]=1

    return ws,labels,(h,w,W,H,pad)

KEYS = {'maschio-fronte': 'MALE_FRONT', 'maschio-retro': 'MALE_BACK', 'femmina-fronte': 'FEMALE_FRONT', 'femmina-retro': 'FEMALE_BACK'}


def shapes(im, name):
    front = name.endswith('fronte')
    ws, labels, (h, w, W, H, pad) = segment(im, name, FRONT if front else BACK, NEUTRAL_FRONT if front else NEUTRAL_BACK)
    x0, x1, y0, y1 = boxes[name]
    g = cv2.cvtColor(im[y0-pad:y1+pad+1, x0-pad:x1+pad+1], cv2.COLOR_BGR2GRAY)
    fig = (g > 150).astype(np.uint8)
    scale = 700 / h
    out = {}
    for m, lab in labels.items():
        mask = (ws == lab).astype(np.float32)
        mask = (mask + mask[:, ::-1]) / 2
        mask = cv2.GaussianBlur(mask, (0, 0), 7)
        mask = ((mask > 0.5) & (fig > 0)).astype(np.uint8)
        mask = cv2.morphologyEx(mask, cv2.MORPH_OPEN, np.ones((5, 5), np.uint8))
        contours, _ = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
        parts = []
        for c in contours:
            if cv2.contourArea(c) < 60:
                continue
            c = cv2.approxPolyDP(c, 1.2, True)
            parts.append('M' + ' L'.join('%.1f %.1f' % (p[0][0] * scale, p[0][1] * scale) for p in c) + 'Z')
        if parts:
            out[m] = ''.join(parts)
    return out


def main():
    im = cv2.imread(sys.argv[1])
    blocks = []
    for name, key in KEYS.items():
        entries = ',\n'.join(f'            Map.entry(Muscle.{m}, "{d}")' for m, d in sorted(shapes(im, name).items()))
        blocks.append(f'    static final Map<Muscle, String> {key} = Map.ofEntries(\n{entries});\n')
    head = OUT.read_text(encoding='utf-8').split('    static final Map<Muscle, String>')[0]
    OUT.write_text(head + '\n'.join(blocks) + '}\n', encoding='utf-8')
    print('scritto', OUT)


if __name__ == '__main__':
    main()
