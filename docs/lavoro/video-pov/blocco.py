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
# 290: sotto la fascia alta che Instagram copre con i suoi comandi (Meta tiene liberi i primi 270 px, il 14%; il feed,
# se mostra il Reel a 4:5, ne taglia 285). Era 100, dove l'aveva disegnato Luca il 09/11; spostato il 10/11.
ALTO = 290
LARGO = 920         # la colonna del testo, dentro i 1080
EMOJI = '/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf'
import re
UNA_EMOJI = re.compile('([\U0001F300-\U0001FAFF\u2600-\u27BF]\uFE0F?)')

def pezzi(riga):
    """La riga in pezzi di testo e di emoji, nell'ordine."""
    return [p for p in UNA_EMOJI.split(riga) if p]

def misura(riga, font, corpo):
    return sum(round(corpo * 1.15) if UNA_EMOJI.fullmatch(p) else font.getlength(p.replace('*', '')) for p in pezzi(riga))

# Una parola fra asterischi (*Myono*) va nella sfumatura del marchio, dal magenta al viola al ciano come nel logo e nella
# copertina. Luca il 13/11 l'ha voluta prima su ogni «Myono», poi solo nell'attacco: «lascia solo la prima slide con Myono
# colorato, le altre lascialo bianco». Per questo la decide il testo, scritta per scritta, e non la parola.
MARCHIO = re.compile(r'(\*[^*\n]+\*)')
SFUMATURA = ((255, 0, 159), (156, 102, 207), (57, 205, 254))

def nel_marchio(tela, xy, parola, font):
    """Scrive la parola su `tela` nella sfumatura del marchio, da sinistra a destra lungo la parola: una maschera con
    le lettere, riempita dalla sfumatura. Va sullo stesso strato del bianco, cosi' prende le stesse ombre."""
    x, y = xy
    w = max(2, int(font.getlength(parola)) + 1)
    riga = Image.new('RGBA', (w, 1))
    for i in range(w):
        q = i / (w - 1)
        a, b, t = (SFUMATURA[0], SFUMATURA[1], q * 2) if q < 0.5 else (SFUMATURA[1], SFUMATURA[2], (q - 0.5) * 2)
        riga.putpixel((i, 0), tuple(round(a[k] + (b[k] - a[k]) * t) for k in range(3)) + (255,))
    pieno = Image.new('RGBA', tela.size, (0, 0, 0, 0))
    pieno.paste(riga.resize((w, tela.height)), (round(x), 0))
    maschera = Image.new('L', tela.size, 0)
    ImageDraw.Draw(maschera).text((x, y), parola, font=font, fill=255)
    tela.paste(pieno, (0, 0), maschera)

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
        # Un «\n» nel testo va a capo li' (Luca, 12/11: «POV:» da solo sulla prima riga); il resto a capo bilanciato.
        for riga in [r for parte in frase.split('\n') for r in a_capo(parte, font, LARGO)]:
            x = (1080 - misura(riga, font, corpo)) / 2
            for p in pezzi(riga):
                if UNA_EMOJI.fullmatch(p):
                    img = emoji(p, corpo)
                    testo.alpha_composite(img, (round(x + corpo * 0.05), round(y + corpo * 0.12)))
                    x += round(corpo * 1.15)
                else:
                    for parte in (t for t in MARCHIO.split(p) if t):
                        if MARCHIO.fullmatch(parte):
                            parte = parte[1:-1]
                            nel_marchio(testo, (x, y), parte, font)
                        else:
                            d.text((x, y), parte, font=font, fill=(255, 255, 255, 255))
                        x += font.getlength(parte)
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
    # Sotto a tutto, una sfumatura scura che sale nei 160 px sopra la prima riga e scende nei 160 sotto l'ultima: sulle
    # bottiglie bianche e sulle banane l'ombra delle lettere da sola non bastava. Fino al 10/11 partiva dal bordo, e con
    # le scritte a 290 px avrebbe scurito mezzo schermo.
    fondo = Image.new('RGBA', tela.size, (0, 0, 0, 0))
    inizio, fine = ALTO - 160, y + 160
    for yy in range(max(0, inizio), fine):
        a = 0.42 * (yy - inizio) / (ALTO - inizio) if yy < ALTO else 0.42 * max(0.0, 1 - (yy - ALTO) / (fine - ALTO))
        ImageDraw.Draw(fondo).line([(0, yy), (1080, yy)], fill=(0, 0, 0, int(255 * a)))
    fondo.alpha_composite(tela)
    fondo.save(dove)

def rendi(base, righe, uscita, finale, inizi=None):
    """L'anteprima (720x1280, con il numero della clip, leggera) o il blocco finito (1080x1920, senza numero, in
    qualita' piena, da incollare agli altri). L'audio delle clip non entra mai; il blocco 1 ha la sveglia, la canzone
    va nel montaggio finale."""
    testi = json.loads((base / 'testi.json').read_text()) if (base / 'testi.json').exists() else {}
    # Le opzioni del blocco: {"nero_all_inizio": s} apre dal nero (il blocco 1), {"nero_alla_fine": s} chiude nel
    # nero (il 5). La dissolvenza tocca solo l'immagine della prima o dell'ultima clip: la scritta va sopra dopo,
    # e resta nitida (Luca, 10/11: «Alla prossima lascialo sopra la dissolvenza»).
    opzioni = json.loads((base / 'opzioni.json').read_text()) if (base / 'opzioni.json').exists() else {}
    ingressi = [x for f, *_ in righe for x in ('-i', str(f))]
    filtri = []
    fine_cum, somma = [], 0.0
    for *_, g in righe:
        somma += g
        fine_cum.append(somma)
    for i, (f, d, n, g) in enumerate(righe):
        lento = max(1.0, g / d)
        da = inizi[i] if inizi else 0.0
        # Gli effetti di una clip (opzioni.json, «effetti»): «zoom» [cx, cy, volte] ingrandisce attorno a un punto
        # (il telefono che mostra i macro, Luca 10/11), «nitido» ne alza la definizione, «ferma» tiene l'ultimo
        # fotogramma per quei secondi, «lento» la rallenta (0,8 = all'80%).
        eff = opzioni.get('effetti', {}).get(f.stem, {})
        ferma = eff.get('ferma', 0)
        lento_eff = eff.get('lento', 1)
        sorgente = (d - ferma) * lento_eff          # quanti secondi della clip si prendono
        extra = ''
        if lento_eff != 1:
            # Il rallentatore (Luca, 10/11: la palestra «troppo veloce e nevrotica»): le ripetizioni all'80%.
            extra += f'setpts=PTS/{lento_eff},'
        if eff.get('zoom'):
            cx, cy, z = eff['zoom']
            w, h = 1080 / z, 1920 / z
            extra += f'crop={w:.0f}:{h:.0f}:{cx - w / 2:.0f}:{cy - h / 2:.0f},scale=1080:1920:flags=lanczos,'
        if eff.get('nitido'):
            # Piu' definizione solo su questa clip («aumenta la definizione solo per quell'istante», Luca 10/11).
            extra += f'unsharp=7:7:{eff["nitido"]}:7:7:0.0,'
        if ferma:
            extra += f'tpad=stop_mode=clone:stop_duration={ferma:.5f},'
        # Fotogrammi esatti, arrotondati sul tempo cumulativo: un mezzo battito sono 10,7 fotogrammi, e arrotondando
        # clip per clip lo scarto si sommava (0,17 s al blocco 5, un terzo di battito fuori tempo sulla musica).
        nf = round(fine_cum[i] * 50) - round((fine_cum[i - 1] if i else 0) * 50)
        catena = (f'[{i}:v]trim=start={da:.5f}:duration={sorgente:.5f},setpts=PTS-STARTPTS,{extra}'
                  f'setpts={lento:.5f}*PTS,trim=duration={g + 0.1:.5f},setpts=PTS-STARTPTS,fps=50,'
                  f'tpad=stop_mode=clone:stop_duration=0.1,trim=end_frame={nf},setpts=PTS-STARTPTS,'
                  f'scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920,setsar=1')
        if i == 0 and opzioni.get('nero_all_inizio'):
            catena += f',fade=t=in:st=0:d={min(opzioni["nero_all_inizio"], g):.5f}'
        if i == len(righe) - 1 and opzioni.get('nero_alla_fine'):
            fine = min(opzioni['nero_alla_fine'], g)
            catena += f',fade=t=out:st={g - fine:.5f}:d={fine:.5f}'
            if opzioni.get('nero_pieno'):
                catena += f',tpad=stop_mode=add:stop_duration={opzioni["nero_pieno"]:.5f}:color=black'
        if f.stem in testi:
            png = base / f'.scritta-{f.stem}.png'
            scritta(testi[f.stem], png)
            k = len(ingressi) // 2
            ingressi += ['-i', str(png)]
            filtri.append(catena + f'[c{i}]')
            filtri.append(f'[c{i}][{k}:v]overlay=0:0')
        else:
            filtri.append(catena)
        if i == len(righe) - 1 and opzioni.get('cartello'):
            # Il cartello entra da destra mentre l'immagine va nel nero, e si ferma al centro: in primo piano,
            # sopra a tutto. Rallenta arrivando (una cubica), in tre mezzi battiti.
            png = base / '.cartello.png'
            cartello(opzioni['cartello'], png)
            k = len(ingressi) // 2
            ingressi += ['-i', str(png)]
            parte = g - min(opzioni.get('nero_alla_fine', 0), g)
            dura = opzioni.get('entrata', 0.6429)
            filtri[-1] += f'[t{i}]'
            filtri.append(f"[t{i}][{k}:v]overlay=x='1080*pow(1-clip((t-{parte:.5f})/{dura:.5f}\\,0\\,1)\\,3)':y=0:eval=frame")
        if finale:
            filtri[-1] += f'[v{i}]'
        else:
            filtri[-1] += (f',scale=720:1280,drawtext=fontfile={FONT}:text=\'{f.stem}\':x=24:y=24:fontsize=40:'
                           f'fontcolor=white:box=1:boxcolor=black@0.55:boxborderw=10[v{i}]')
    filtri.append(''.join(f'[v{i}]' for i in range(len(righe))) + f'concat=n={len(righe)}:v=1:a=0[out]')
    # Il blocco finito resta sotto i 30 MB, il limite dei file nell'app: se la macchina si cancella, Luca lo rimanda.
    # Si parte da CRF 20 e si scende di un gradino finche' il file sta sotto i 28 MB (il blocco 4 era 30,4 MB).
    audio = ['-an']
    if opzioni.get('sveglia'):
        totale = sum(g for *_, g in righe) + (opzioni.get('nero_pieno') or 0)
        wav = base / '.sveglia.wav'
        sveglia(wav, totale, opzioni['sveglia'].get('gruppi', 4))
        ingressi += ['-i', str(wav)]
        audio = ['-map', f'{len(ingressi) // 2 - 1}:a', '-c:a', 'aac', '-b:a', '192k', '-shortest']
    for crf in ((20, 22, 24, 26) if finale else (23,)):
        qualita = ['-crf', str(crf), '-preset', 'slow' if finale else 'medium']
        subprocess.run(['ffmpeg', '-v', 'error', '-y', *ingressi, '-filter_complex', ';'.join(filtri), '-map', '[out]',
                        *audio, '-c:v', 'libx264', *qualita, '-pix_fmt', 'yuv420p', '-r', '50',
                        '-movflags', '+faststart', str(uscita)], check=True)
        if not finale or uscita.stat().st_size < 28_000_000:
            break

JOST = os.environ.get('JOST_DIR', '/tmp/claude-0/-home-user-Koraei/aa0a1536-8e79-5a8a-9dea-04316a758af6/scratchpad/video/font/jost/package/files') + '/jost-latin-{}-normal.woff2'
LOGO = os.environ.get('LOGO', '/tmp/claude-0/-home-user-Koraei/aa0a1536-8e79-5a8a-9dea-04316a758af6/scratchpad/video/font/myono-rosa-4000.png')
MAGENTA, CIANO = (255, 0, 159, 255), (57, 205, 254, 255)

def spaziata(d, xy, testo, font, colore, passo):
    """Una riga con le lettere distanziate (l'occhiello del carosello, maiuscolo e spaziato)."""
    x, y = xy
    for c in testo:
        d.text((x, y), c, font=font, fill=colore)
        x += font.getlength(c) + passo
    return x - passo

def cartello(c, dove):
    """Il finale di marketing (Luca, 10/11: «dobbiamo fare marketing non content puro»): il logo magenta-ciano e,
    sotto, le righe come l'ultima slide del carosello - l'occhiello magenta fra due trattini, il titolo bianco,
    la riga ciano. Tutto in un PNG trasparente a 1080x1920, che poi entra da destra."""
    tela = Image.new('RGBA', (1080, 1920), (0, 0, 0, 0))
    d = ImageDraw.Draw(tela)
    logo = Image.open(LOGO).convert('RGBA')
    w = 620
    logo = logo.resize((w, round(w * logo.height / logo.width)), Image.LANCZOS)
    # Da 550 il cartello finisce a 1227 px, sopra la fascia bassa che Instagram copre con nome, didascalia e audio
    # (gli ultimi 672 px, il 35%): da 700 «Accesso in DM.» e il sito ci finivano dentro.
    y = 550
    tela.alpha_composite(logo, ((1080 - w) // 2, y))
    y += logo.height + 110
    # L'occhiello: maiuscolo, spaziato, magenta, con un trattino magenta per lato e un filo di bagliore.
    f = ImageFont.truetype(JOST.format(600), 42)
    passo = 42 * 0.32
    largo = sum(f.getlength(ch) + passo for ch in c['occhiello']) - passo
    x0 = (1080 - largo) / 2
    bagliore = Image.new('RGBA', tela.size, (0, 0, 0, 0))
    db = ImageDraw.Draw(bagliore)
    for dd in (d, db):
        spaziata(dd, (x0, y), c['occhiello'], f, MAGENTA, passo)
        dd.line([(x0 - 34 - 64, y + 27), (x0 - 34, y + 27)], fill=MAGENTA, width=5)
        dd.line([(x0 + largo + 34, y + 27), (x0 + largo + 34 + 64, y + 27)], fill=MAGENTA, width=5)
    tela.alpha_composite(bagliore.filter(ImageFilter.GaussianBlur(9)))
    tela.alpha_composite(bagliore)
    y += 42 + 46
    # Il titolo, bianco, Jost 500; e sotto la riga ciano.
    # In fondo, se c'e', il sito: piccolo e grigio come la riga grigia del carosello (Luca, 10/11: «www.myono.it»).
    righe_cartello = [(c['titolo'], 500, 76, (255, 255, 255, 255), 30), (c['sotto'], 400, 54, CIANO, 26)]
    if c.get('sito'):
        righe_cartello.append((c['sito'], 400, 40, (169, 173, 187, 255), 0))
    for testo, peso, corpo, colore, dopo in righe_cartello:
        f = ImageFont.truetype(JOST.format(peso), corpo)
        for riga in a_capo(testo, f, 920):
            d.text(((1080 - f.getlength(riga)) / 2, y), riga, font=f, fill=colore)
            y += round(corpo * 1.18)
        y += dopo
    tela.save(dove)

def sveglia(dove, totale, gruppi=4):
    """La sveglia digitale (Luca, 10/11: «suono della sveglia nella 1-01, contestuale alla dissolvenza»): quattro bip in
    un battito, poi un battito di pausa, a 140 battiti come la canzone; per `gruppi` volte dal primo fotogramma, poi
    silenzio fino alla fine del blocco. Un'onda quasi quadra a 2 kHz, come le sveglie da comodino."""
    import numpy as np, wave
    sr = 48000
    battito = 60 / 140
    t = np.arange(int(sr * 0.075)) / sr
    bip = np.sin(2 * np.pi * 2048 * t) + 0.3 * np.sin(2 * np.pi * 3 * 2048 * t) + 0.15 * np.sin(2 * np.pi * 5 * 2048 * t)
    rampa = np.minimum(1, np.minimum(t, t[::-1]) / 0.005)
    bip = bip * rampa / 1.45 * 10 ** (-12 / 20)       # picco intorno a -11 dBFS (Luca: «abbassala un po'»); il resto con la canzone
    audio = np.zeros(int(sr * totale) + 1)
    for g in range(gruppi):
        for k in range(4):
            a = int(sr * (g * 2 * battito + k * battito / 4))
            audio[a:a + len(bip)] += bip
    with wave.open(str(dove), 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr)
        w.writeframes((np.clip(audio, -1, 1) * 32767).astype('<i2').tobytes())

EFFETTI = {}

def nome(base):
    """«Blocco 1 - colazione e programma»: il nome dei file che Luca riceve, che sul telefono arrivano tutti insieme."""
    f = base / 'nome.txt'
    return f.read_text().strip() if f.exists() else base.name

def main(cartella):
    base = Path(cartella)
    # L'ordine del montaggio: ordine.txt se c'e' (i numeri delle clip restano quelli dell'arrivo), se no per nome.
    ordine = base / 'ordine.txt'
    # Una voce puo' dire anche il tratto della clip, in secondi: «1-01@0-2.571» ne tiene i primi 2,571. La stessa
    # clip puo' comparire due volte con due tratti (il risveglio senza il buio in mezzo); il numero resta il suo.
    if ordine.exists():
        voci = [n.strip() for n in ordine.read_text().split() if n.strip()]
    else:
        voci = [f.stem for f in sorted((base / 'clip').glob('*.mov'))]
    global EFFETTI
    EFFETTI = (json.loads((base / 'opzioni.json').read_text()).get('effetti', {})
               if (base / 'opzioni.json').exists() else {})
    righe, inizi = [], []
    for v in voci:
        nome_clip, _, tratto = v.partition('@')
        f = base / 'clip' / f'{nome_clip}.mov'
        tutta = durata(f)
        da, a = (float(x) for x in tratto.split('-')) if tratto else (0.0, tutta)
        d = min(a, tutta) - da
        d /= EFFETTI.get(nome_clip, {}).get('lento', 1)      # il rallentatore allunga la clip
        d += EFFETTI.get(nome_clip, {}).get('ferma', 0)      # e cosi' il fermo immagine
        n, g = griglia(d)
        righe.append((f, d, n, g))
        inizi.append(da)

    # Il foglio: un fotogramma a meta' di ogni clip, quattro per riga, con il numero e la durata.
    w, h = 270, 480
    cols = 4
    rows = (len(righe) + cols - 1) // cols
    foglio = Image.new('RGB', (cols * w + (cols + 1) * 12, rows * (h + 44) + (rows + 1) * 12), (14, 14, 18))
    font = ImageFont.truetype(FONT, 26)
    for i, (f, d, n, g) in enumerate(righe):
        png = base / f'.{f.stem}.png'
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-ss', f'{inizi[i] + d / 2:.3f}', '-i', str(f), '-frames:v', '1',
                        '-vf', f'scale={w}:{h}', str(png)], check=True)
        x = 12 + (i % cols) * (w + 12)
        y = 12 + (i // cols) * (h + 44 + 12)
        foglio.paste(Image.open(png), (x, y))
        ImageDraw.Draw(foglio).text((x, y + h + 8), f'{f.stem}  ·  {d:.1f} s', font=font, fill=(240, 240, 245))
        png.unlink()
    foglio.save(base / f'{nome(base)} - copertine.jpg', quality=90)

    rendi(base, righe, base / f'{nome(base)} - anteprima.mp4', finale=False, inizi=inizi)
    if '--finale' in sys.argv:
        rendi(base, righe, Path(sys.argv[sys.argv.index('--finale') + 1]), finale=True, inizi=inizi)

    tot = sum(g for *_, g in righe)
    for f, d, n, g in righe:
        print(f'{f.stem}  {d:5.2f} s -> {g:5.3f} s ({n} mezzi battiti, {g - d:+.3f})')
    print(f'totale {tot:.3f} s = {sum(n for *_, n, _ in righe)} mezzi battiti')

if __name__ == '__main__':
    main(sys.argv[1])
