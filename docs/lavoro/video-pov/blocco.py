"""Un blocco del video POV: foglio dei fotogrammi e anteprima con i numeri.

Uso: python3 -I blocco.py <cartella del blocco>   (dentro: clip/1-01.mov, clip/1-02.mov, ...)
I tagli cadono sulla griglia del brano: 140 battiti al minuto, mezzo battito = 3/14 di secondo. Ogni clip
va alla durata della griglia piu' vicina: se e' piu' corta la si taglia in fondo, se e' piu' lunga la si
rallenta appena (al piu' mezzo mezzo-battito, 0,107 s).
"""
import json, os, subprocess, sys
from fractions import Fraction
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont

# Inter da npm (`npm pack @fontsource/inter@5.1.0`, poi `tar xzf`): la cartella `package/files` si indica con INTER_DIR.
INTER = os.environ.get('INTER_DIR', '/tmp/claude-0/-home-user-Koraei/aa0a1536-8e79-5a8a-9dea-04316a758af6/scratchpad/video/font/package/files') + '/inter-latin-{}-normal.woff2'
# Gli stili delle scritte: il gancio del POV, l'ora, la voce. Tutte bianche, centrate, in alto.
STILI = {'pov': (600, 54), 'ora': (800, 56), 'voce': (700, 64), 'nota': (600, 48)}
ALTO = 100          # quasi al bordo, dove l'ha disegnato Luca (09/11): nel Reels la fascia in alto e' dei comandi di Instagram
LARGO = 920         # la colonna del testo, dentro i 1080
EMOJI = '/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf'
import re
UNA_EMOJI = re.compile('([\U0001F300-\U0001FAFF\u2600-\u27BF]\uFE0F?)')

def pezzi(riga):
    """La riga in pezzi di testo e di emoji, nell'ordine."""
    return [p for p in UNA_EMOJI.split(riga) if p]

def misura(riga, font, corpo):
    return sum(round(corpo * 1.15) if UNA_EMOJI.fullmatch(p) else font.getlength(p) for p in pezzi(riga))

def emoji(carattere, corpo):
    tela = Image.new('RGBA', (160, 160), (0, 0, 0, 0))
    ImageDraw.Draw(tela).text((10, 10), carattere, font=ImageFont.truetype(EMOJI, 109), embedded_color=True)
    tela = tela.crop(tela.getbbox())
    lato = round(corpo * 1.05)
    return tela.resize((lato, round(lato * tela.height / tela.width)), Image.LANCZOS)

MEZZO = Fraction(60, 140) / 2          # mezzo battito a 140 BPM
FONT = '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'

def durata(f):
    out = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'json', str(f)],
                         capture_output=True, text=True, check=True).stdout
    return float(json.loads(out)['format']['duration'])

def griglia(d):
    n = max(1, round(Fraction(d).limit_denominator(1000) / MEZZO))
    return n, float(n * MEZZO)

def a_capo_avido(testo, font, largo):
    righe, riga = [], ''
    for parola in testo.split():
        prova = (riga + ' ' + parola).strip()
        if misura(prova, font, font.size) <= largo or not riga:
            riga = prova
        else:
            righe.append(riga); riga = parola
    return righe + [riga]

def a_capo(testo, font, largo):
    """Le righe bilanciate: lo stesso numero di righe dell'a capo normale, ma nella colonna piu' stretta che lo
    permette, cosi' non resta una parola sola in fondo («...per stimare i / macro»)."""
    n = len(a_capo_avido(testo, font, largo))
    basso, alto = 1, largo
    while basso < alto:
        mezzo = (basso + alto) // 2
        if len(a_capo_avido(testo, font, mezzo)) <= n:
            alto = mezzo
        else:
            basso = mezzo + 1
    return a_capo_avido(testo, font, basso)

def scritta(gruppi, dove):
    """Le righe di una clip, una sotto l'altra, in alto al centro, con un'ombra morbida."""
    tela = Image.new('RGBA', (1080, 1920), (0, 0, 0, 0))
    testo = Image.new('RGBA', tela.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(testo)
    y = ALTO
    precedente = None
    for stile, frase in gruppi:
        peso, corpo = STILI[stile]
        font = ImageFont.truetype(INTER.format(peso), corpo)
        if precedente is not None:
            y += 34 if (precedente == 'pov') else 6
        for riga in a_capo(frase, font, LARGO):
            x = (1080 - misura(riga, font, corpo)) / 2
            for p in pezzi(riga):
                if UNA_EMOJI.fullmatch(p):
                    img = emoji(p, corpo)
                    testo.alpha_composite(img, (round(x + corpo * 0.05), round(y + corpo * 0.12)))
                    x += round(corpo * 1.15)
                else:
                    d.text((x, y), p, font=font, fill=(255, 255, 255, 255))
                    x += font.getlength(p)
            y += round(corpo * 1.22)
        precedente = stile
    # Due ombre: una larga e morbida che scurisce il fondo intorno, una stretta che stacca il bordo delle lettere.
    # Con una sola, leggera, «9:23» spariva sulle banane.
    alfa = testo.getchannel('A')
    for raggio, forza in ((12, 0.75), (2.5, 0.8)):
        ombra = alfa.filter(ImageFilter.GaussianBlur(raggio)).point(lambda a, k=forza: min(255, int(a * k)))
        nero = Image.new('RGBA', tela.size, (0, 0, 0, 255)); nero.putalpha(ombra)
        tela.alpha_composite(nero, (0, 2))
    tela.alpha_composite(testo)
    # Sotto a tutto, una sfumatura scura dall'alto fin poco sotto l'ultima riga: sulle bottiglie bianche e sulle
    # banane l'ombra delle lettere da sola non bastava.
    fondo = Image.new('RGBA', tela.size, (0, 0, 0, 0))
    fine = y + 160
    for yy in range(0, fine):
        a = 0.42 if yy < ALTO else 0.42 * max(0.0, 1 - (yy - ALTO) / (fine - ALTO))
        ImageDraw.Draw(fondo).line([(0, yy), (1080, yy)], fill=(0, 0, 0, int(255 * a)))
    fondo.alpha_composite(tela)
    fondo.save(dove)

def rendi(base, righe, uscita, finale):
    """L'anteprima (720x1280, con il numero della clip, leggera) o il blocco finito (1080x1920, senza numero, in
    qualita' piena, da incollare agli altri). Mai audio: la sveglia e la canzone vanno nel montaggio finale."""
    testi = json.loads((base / 'testi.json').read_text()) if (base / 'testi.json').exists() else {}
    ingressi = [x for f, *_ in righe for x in ('-i', str(f))]
    filtri = []
    for i, (f, d, n, g) in enumerate(righe):
        lento = max(1.0, g / d)
        catena = (f'[{i}:v]setpts={lento:.5f}*PTS,trim=duration={g:.5f},setpts=PTS-STARTPTS,fps=50,'
                  f'scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920,setsar=1')
        if f.stem in testi:
            png = base / f'.scritta-{f.stem}.png'
            scritta(testi[f.stem], png)
            k = len(ingressi) // 2
            ingressi += ['-i', str(png)]
            filtri.append(catena + f'[c{i}]')
            filtri.append(f'[c{i}][{k}:v]overlay=0:0')
        else:
            filtri.append(catena)
        if finale:
            filtri[-1] += f'[v{i}]'
        else:
            filtri[-1] += (f',scale=720:1280,drawtext=fontfile={FONT}:text=\'{f.stem}\':x=24:y=24:fontsize=40:'
                           f'fontcolor=white:box=1:boxcolor=black@0.55:boxborderw=10[v{i}]')
    filtri.append(''.join(f'[v{i}]' for i in range(len(righe))) + f'concat=n={len(righe)}:v=1:a=0[out]')
    # Il blocco finito resta sotto i 30 MB, il limite dei file nell'app: se la macchina si cancella, Luca lo rimanda.
    # Si parte da CRF 20 e si scende di un gradino finche' il file sta sotto i 28 MB (il blocco 4 era 30,4 MB).
    for crf in ((20, 22, 24, 26) if finale else (23,)):
        qualita = ['-crf', str(crf), '-preset', 'slow' if finale else 'medium']
        subprocess.run(['ffmpeg', '-v', 'error', '-y', *ingressi, '-filter_complex', ';'.join(filtri), '-map', '[out]',
                        '-an', '-c:v', 'libx264', *qualita, '-pix_fmt', 'yuv420p', '-r', '50',
                        '-movflags', '+faststart', str(uscita)], check=True)
        if not finale or uscita.stat().st_size < 28_000_000:
            break

def nome(base):
    """«Blocco 1 - colazione e programma»: il nome dei file che Luca riceve, che sul telefono arrivano tutti insieme."""
    f = base / 'nome.txt'
    return f.read_text().strip() if f.exists() else base.name

def main(cartella):
    base = Path(cartella)
    # L'ordine del montaggio: ordine.txt se c'e' (i numeri delle clip restano quelli dell'arrivo), se no per nome.
    ordine = base / 'ordine.txt'
    if ordine.exists():
        clip = [base / 'clip' / f'{n.strip()}.mov' for n in ordine.read_text().split() if n.strip()]
    else:
        clip = sorted((base / 'clip').glob('*.mov'))
    righe = []
    for f in clip:
        d = durata(f)
        n, g = griglia(d)
        righe.append((f, d, n, g))

    # Il foglio: un fotogramma a meta' di ogni clip, quattro per riga, con il numero e la durata.
    w, h = 270, 480
    cols = 4
    rows = (len(righe) + cols - 1) // cols
    foglio = Image.new('RGB', (cols * w + (cols + 1) * 12, rows * (h + 44) + (rows + 1) * 12), (14, 14, 18))
    font = ImageFont.truetype(FONT, 26)
    for i, (f, d, n, g) in enumerate(righe):
        png = base / f'.{f.stem}.png'
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-ss', f'{d / 2:.3f}', '-i', str(f), '-frames:v', '1',
                        '-vf', f'scale={w}:{h}', str(png)], check=True)
        x = 12 + (i % cols) * (w + 12)
        y = 12 + (i // cols) * (h + 44 + 12)
        foglio.paste(Image.open(png), (x, y))
        ImageDraw.Draw(foglio).text((x, y + h + 8), f'{f.stem}  ·  {d:.1f} s', font=font, fill=(240, 240, 245))
        png.unlink()
    foglio.save(base / f'{nome(base)} - copertine.jpg', quality=90)

    rendi(base, righe, base / f'{nome(base)} - anteprima.mp4', finale=False)
    if '--finale' in sys.argv:
        rendi(base, righe, Path(sys.argv[sys.argv.index('--finale') + 1]), finale=True)

    tot = sum(g for *_, g in righe)
    for f, d, n, g in righe:
        print(f'{f.stem}  {d:5.2f} s -> {g:5.3f} s ({n} mezzi battiti, {g - d:+.3f})')
    print(f'totale {tot:.3f} s = {sum(n for *_, n, _ in righe)} mezzi battiti')

if __name__ == '__main__':
    main(sys.argv[1])
