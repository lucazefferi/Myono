"""Lo spot «atleta ibrido» rifatto nel marchio di Myono (Luca, 10/11).

Uso: python3 -I spot.py <sorgente.mov> <uscita.mp4> [--scritte]

Il girato (576x1024) si porta a 1080x1920, con un filo di definizione e i colori ripresi; il cartello vecchio («Hybrx»,
dalla dissolvenza a 13,2 s in poi) si taglia. In fondo: dissolvenza al nero e il cartello di Myono con le parole del
carosello, che entra da destra. Con --scritte, sopra al girato tornano le tre frasi dello spot, rifatte a 1080 in Jost:
bianche, con le parole chiave nella sfumatura magenta-viola-ciano del marchio.
"""
import subprocess, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont

QUI = Path(__file__).resolve().parent
JOST = str(QUI.parent / 'font/jost/package/files') + '/jost-latin-{}-normal.woff2'
LOGO = str(QUI.parent / 'font/myono-rosa-4000.png')
MAGENTA, VIOLA, CIANO = (255, 0, 159), (156, 102, 207), (57, 205, 254)

FINE_GIRATO = 13.2      # da qui in poi lo spot vecchio va verso il cartello «Hybrx»
DISSOLVENZA = 0.8
NERO = 3.6              # il cartello resta sul nero pieno
TOTALE = FINE_GIRATO + NERO

# Le tre frasi: [testo, inizio, fine, dove]. *parola* va nella sfumatura del marchio.
FRASI = [
    (['Sei un *atleta ibrido.*'], 0.4, 5.0, 'basso'),
    (['^ALLENAMENTO · ALIMENTAZIONE · RECUPERO', '*Myono* è il tuo coach con AI integrata.'], 5.6, 10.9, 'alto'),
    (['Il piano costruito *per te.*'], 11.4, 12.75, 'alto'),
]


def sfumatura(w, h):
    """Magenta, viola, ciano da sinistra a destra: la riga di fondo del carosello."""
    img = Image.new('RGB', (max(w, 2), max(h, 1)))
    px = img.load()
    for x in range(img.width):
        p = x / (img.width - 1)
        a, b, q = (MAGENTA, VIOLA, p * 2) if p < 0.5 else (VIOLA, CIANO, (p - 0.5) * 2)
        c = tuple(round(a[i] + (b[i] - a[i]) * q) for i in range(3))
        for y in range(img.height):
            px[x, y] = c
    return img


def parole(testo):
    """«Sei un *atleta ibrido.*» -> [('Sei', False), ('un', False), ('atleta', True), ('ibrido.', True)]."""
    out, dentro = [], False
    for p in testo.split():
        inizia, finisce = p.startswith('*'), p.endswith('*')
        dentro = dentro or inizia
        out.append((p.strip('*'), dentro))
        if finisce:
            dentro = False
    return out


def a_capo(ps, font, largo):
    spazio = font.getlength(' ')
    def avido(limite):
        righe, riga, w = [], [], 0
        for p in ps:
            lp = font.getlength(p[0])
            if riga and w + spazio + lp > limite:
                righe.append(riga); riga, w = [], 0
            w = w + (spazio if riga else 0) + lp
            riga.append(p)
        return righe + [riga]
    n = len(avido(largo))
    basso, alto = 1, largo
    while basso < alto:
        m = (basso + alto) // 2
        if len(avido(m)) <= n:
            alto = m
        else:
            basso = m + 1
    return avido(basso)


def occhiello(tela, y, testo, corpo, largo_max, colore=None, trattini=False):
    """Maiuscolo spaziato, come gli occhielli del carosello: nella sfumatura del marchio, o in un colore pieno."""
    while True:
        f = ImageFont.truetype(JOST.format(600), corpo)
        passo = corpo * 0.3
        largo = sum(f.getlength(c) + passo for c in testo) - passo
        if largo <= largo_max or corpo <= 28:
            break
        corpo -= 1
    x0 = (1080 - largo) / 2
    maschera = Image.new('L', tela.size, 0)
    d = ImageDraw.Draw(maschera)
    x = x0
    for c in testo:
        d.text((x, y), c, font=f, fill=255)
        x += f.getlength(c) + passo
    if trattini:
        d.line([(x0 - 30 - 56, y + corpo * 0.62), (x0 - 30, y + corpo * 0.62)], fill=255, width=4)
        d.line([(x0 + largo + 30, y + corpo * 0.62), (x0 + largo + 30 + 56, y + corpo * 0.62)], fill=255, width=4)
    if colore:
        pieno = Image.new('RGBA', tela.size, colore + (255,))
    else:
        pieno = Image.new('RGBA', tela.size, (0, 0, 0, 0))
        pieno.paste(sfumatura(round(largo), tela.height).convert('RGBA'), (round(x0), 0))
    strato = Image.new('RGBA', tela.size, (0, 0, 0, 0))
    strato.paste(pieno, (0, 0), maschera)
    if trattini:
        tela.alpha_composite(strato.filter(ImageFilter.GaussianBlur(9)))
    tela.alpha_composite(strato)
    return y + round(corpo * 1.5)


def titolo(tela, y, testo, corpo, peso=500, largo=900):
    """Una frase bianca in Jost; le parole fra asterischi nella sfumatura, che corre su tutte le parole evidenziate."""
    f = ImageFont.truetype(JOST.format(peso), corpo)
    spazio = f.getlength(' ')
    bianco = ImageDraw.Draw(tela)
    for riga in a_capo(parole(testo), f, largo):
        w = sum(f.getlength(p) for p, _ in riga) + spazio * (len(riga) - 1)
        x = (1080 - w) / 2
        maschera = Image.new('L', tela.size, 0)
        dm = ImageDraw.Draw(maschera)
        xs = []
        for p, evid in riga:
            if evid:
                dm.text((x, y), p, font=f, fill=255)
                xs.append((x, x + f.getlength(p)))
            else:
                bianco.text((x, y), p, font=f, fill=(255, 255, 255, 255))
            x += f.getlength(p) + spazio
        if xs:
            a, b = xs[0][0], xs[-1][1]
            pieno = Image.new('RGBA', tela.size, (0, 0, 0, 0))
            pieno.paste(sfumatura(round(b - a), tela.height).convert('RGBA'), (round(a), 0))
            tela.paste(pieno, (0, 0), maschera)
        y += round(corpo * 1.2)
    return y


def con_ombra(tela):
    """Un'ombra morbida sotto le lettere: sull'asfalto chiaro il bianco da solo non basta."""
    alfa = tela.getchannel('A')
    fondo = Image.new('RGBA', tela.size, (0, 0, 0, 0))
    for raggio, forza in ((14, 0.6), (3, 0.55)):
        o = alfa.filter(ImageFilter.GaussianBlur(raggio)).point(lambda a, k=forza: min(255, int(a * k)))
        nero = Image.new('RGBA', tela.size, (0, 0, 0, 255)); nero.putalpha(o)
        fondo.alpha_composite(nero, (0, 2))
    fondo.alpha_composite(tela)
    return fondo


def frase(righe, dove, uscita):
    tela = Image.new('RGBA', (1080, 1920), (0, 0, 0, 0))
    y0 = 1180 if dove == 'basso' else 250
    y = y0
    for r in righe:
        y = occhiello(tela, y, r[1:], 34, 900) + 4 if r.startswith('^') else titolo(tela, y, r, 80, peso=600)
    testo = con_ombra(tela)
    # Dietro, una sfumatura scura verso il bordo vicino, come nel POV: sul cielo chiaro la sfumatura delle parole
    # («per te.») e l'occhiello sparivano.
    fondo = Image.new('RGBA', tela.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(fondo)
    if dove == 'basso':
        da, a = y0 - 220, 1920
        for yy in range(da, a):
            k = min(1.0, (yy - da) / 260)
            d.line([(0, yy), (1080, yy)], fill=(0, 0, 0, int(255 * 0.45 * k)))
    else:
        for yy in range(0, y + 200):
            k = 1.0 if yy < y0 else max(0.0, 1 - (yy - y0) / (y + 200 - y0))
            d.line([(0, yy), (1080, yy)], fill=(0, 0, 0, int(255 * 0.45 * k)))
    fondo.alpha_composite(testo)
    fondo.save(uscita)


def cartello(uscita):
    """L'ultima slide del carosello in un fotogramma: il logo e le sue tre righe, sul nero."""
    tela = Image.new('RGBA', (1080, 1920), (0, 0, 0, 0))
    logo = Image.open(LOGO).convert('RGBA')
    w = 620
    logo = logo.resize((w, round(w * logo.height / logo.width)), Image.LANCZOS)
    y = 640
    tela.alpha_composite(logo, ((1080 - w) // 2, y))
    y += logo.height + 110
    y = occhiello(tela, y, 'BETA PRIVATA LIMITATA (50 POSTI)', 36, 860, colore=MAGENTA, trattini=True) + 18
    y = titolo(tela, y, 'Scrivi “BETA” nei commenti.', 80, largo=800) + 24
    f = ImageFont.truetype(JOST.format(400), 52)
    riga = 'Ti invieremo il link di accesso in DM.'
    ImageDraw.Draw(tela).text(((1080 - f.getlength(riga)) / 2, y), riga, font=f, fill=CIANO + (255,))
    tela.save(uscita)


def main(sorgente, uscita, scritte):
    lavoro = Path(uscita).parent / '.spot'
    lavoro.mkdir(exist_ok=True)
    cartello(lavoro / 'cartello.png')
    ingressi = ['-i', sorgente]
    quanti = 1                 # gli ingressi di ffmpeg: un'immagine fissa ha sei parole, non due
    filtri = [f'[0:v]trim=0:{FINE_GIRATO},setpts=PTS-STARTPTS,scale=1080:1920:flags=lanczos,'
              f'unsharp=5:5:0.7:5:5:0.0,eq=contrast=1.04:saturation=1.12,fps=30,'
              f'fade=t=out:st={FINE_GIRATO - DISSOLVENZA}:d={DISSOLVENZA},'
              f'tpad=stop_mode=add:stop_duration={NERO}:color=black[v0]']
    ultimo = 'v0'
    if scritte:
        for k, (righe, da, a, dove) in enumerate(FRASI):
            png = lavoro / f'frase{k}.png'
            frase(righe, dove, png)
            i = quanti
            ingressi += ['-loop', '1', '-t', f'{a - da:.3f}', '-i', str(png)]
            quanti += 1
            filtri.append(f'[{i}:v]format=rgba,fade=t=in:st=0:d=0.35:alpha=1,'
                          f'fade=t=out:st={a - da - 0.35:.3f}:d=0.35:alpha=1,setpts=PTS-STARTPTS+{da}/TB[s{k}]')
            filtri.append(f'[{ultimo}][s{k}]overlay=0:0:eof_action=pass[w{k}]')
            ultimo = f'w{k}'
    # Il cartello entra da destra mentre il girato va nel nero, e rallenta arrivando.
    i = quanti
    ingressi += ['-loop', '1', '-t', f'{TOTALE:.3f}', '-i', str(lavoro / 'cartello.png')]
    parte, dura = FINE_GIRATO - DISSOLVENZA + 0.2, 0.65
    filtri.append(f"[{ultimo}][{i}:v]overlay=x='1080*pow(1-clip((t-{parte})/{dura}\\,0\\,1)\\,3)':y=0:eval=frame,"
                  f"trim=0:{TOTALE}[out]")
    filtri.append(f'[0:a]atrim=0:{TOTALE},asetpts=PTS-STARTPTS,afade=t=out:st={TOTALE - 1.5}:d=1.5[aout]')
    subprocess.run(['ffmpeg', '-v', 'error', '-y', *ingressi, '-filter_complex', ';'.join(filtri),
                    '-map', '[out]', '-map', '[aout]', '-c:v', 'libx264', '-crf', '18', '-preset', 'slow',
                    '-pix_fmt', 'yuv420p', '-r', '30', '-c:a', 'aac', '-b:a', '192k', '-movflags', '+faststart',
                    uscita], check=True)


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2], '--scritte' in sys.argv)
