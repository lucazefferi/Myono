"""La copertina del Reel POV (13/11): il fotogramma della palestra con l'app in mano (3-09), scurito sopra, e l'attacco
del video in Jost, con «Myono» nella sfumatura del marchio. Il testo sta nella fascia che la griglia del profilo, a 3:4, non
taglia (240-1680 px). La palestra con l'app perché sul profilo la schermata della Home ha fatto 875 visualizzazioni e la
foto senza app 132: chi guarda vuole vedere il prodotto.

Uso: python3 -I copertina.py <fotogramma 1080x1920.png> <uscita.jpg>
(il fotogramma: ffmpeg -ss <s> -i clip/3-09.mov -frames:v 1 -vf "scale=1080:1920:force_original_aspect_ratio=increase,
crop=1080:1920" fotogramma.png; per quella approvata, al 30% della clip)
"""
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent))
import spot
from PIL import Image, ImageDraw, ImageEnhance, ImageFont

foto = Image.open(sys.argv[1]).convert('RGB')
foto = ImageEnhance.Contrast(ImageEnhance.Color(foto).enhance(0.9)).enhance(1.05)
tela = foto.convert('RGBA')
velo = Image.new('RGBA', tela.size, (0, 0, 0, 0))
d = ImageDraw.Draw(velo)
for y in range(1920):
    a = 0.0
    if y < 860:                      # sopra, dietro il testo
        a = 0.78 * min(1.0, (860 - y) / 420)
    if y > 1500:                     # sotto, verso il bordo
        a = max(a, 0.55 * (y - 1500) / 420)
    d.line([(0, y), (1080, y)], fill=(0, 0, 0, int(255 * a)))
tela.alpha_composite(velo)

testo = Image.new('RGBA', tela.size, (0, 0, 0, 0))
f = ImageFont.truetype(spot.JOST.format(700), 96)
dt = ImageDraw.Draw(testo)
dt.text(((1080 - f.getlength('POV:')) / 2, 300), 'POV:', font=f, fill=(255, 255, 255, 255))
y = 300 + 96 + 34
for riga in ['Ti alleni con *Myono*', 'mentre gestisci posto fisso', 'e progetti personali']:
    y = spot.titolo(testo, y, riga, 70, peso=600, largo=980)
tela.alpha_composite(spot.con_ombra(testo))
tela.convert('RGB').save(sys.argv[2], quality=93)
print('ultima riga finisce a', y)
