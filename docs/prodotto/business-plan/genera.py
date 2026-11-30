"""Scrive i due documenti del business plan da modello.json: il telefono (telefono.html) e le slide 16:9 (slide.html).
Lo stesso contenuto, due impaginazioni: un numero cambiato nel modello cambia in tutti e due."""
import base64, json, pathlib

HERE = pathlib.Path(__file__).parent
FONTS = HERE / "../../../src/main/resources/static/fonts"
m = json.loads((HERE / "modello.json").read_text())
h, R = m["ipotesi"], m["righe"]

def eur(x):
    s = f"{abs(x):,.0f}".replace(",", ".")
    return ("−" if x < 0 else "") + s + " €"

def font(name, weight):
    data = base64.b64encode((FONTS / name).read_bytes()).decode()
    return f"@font-face{{font-family:Jost;src:url(data:font/woff2;base64,{data}) format('woff2');font-weight:{weight}}}"

CSS_BASE = font("jost-latin-400-normal.woff2", 400) + font("jost-latin-500-normal.woff2", "500 700") + """
:root{--bg:#0b0a14;--panel:#17162a;--ink:#f4f4fa;--mut:#a8acba;--line:rgba(255,255,255,.09);--acc:#ff0aa0;
--acc-soft:rgba(255,10,160,.14);--ok:#3ddc97;--bad:#ff5a6a;--warn:#ffb020}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:400 15px/1.5 Jost,system-ui,sans-serif}
h1,h2,h3,p{margin:0}.eyebrow{font-size:11.5px;letter-spacing:.14em;text-transform:uppercase;color:var(--mut)}
.acc{color:var(--acc)}.mut{color:var(--mut)}.ok{color:var(--ok)}.bad{color:var(--bad)}
.card{background:linear-gradient(160deg,rgba(60,40,110,.35),rgba(23,22,42,.95) 45%);border:1px solid var(--line);border-radius:14px;padding:16px}
table{width:100%;border-collapse:collapse;font-size:13.5px}th{text-align:right;font-weight:500;color:var(--mut);padding:6px 8px;border-bottom:1px solid var(--line)}
th:first-child,td:first-child{text-align:left}td{text-align:right;padding:6px 8px;border-bottom:1px solid var(--line);white-space:nowrap}
tr.tot td{font-weight:500;border-top:1px solid rgba(255,255,255,.3)}
.box{border:1px dashed var(--warn);color:var(--warn);border-radius:10px;padding:8px 12px;font-size:13px}
.chip{display:inline-block;padding:2px 10px;border-radius:99px;border:1px solid rgba(255,10,160,.5);color:var(--acc);background:var(--acc-soft);font-size:12.5px}
ul{margin:8px 0 0;padding-left:18px}li{margin:4px 0}
"""

def img(name):
    return "data:image/jpeg;base64," + base64.b64encode((HERE / "img" / f"{name}.jpg").read_bytes()).decode()

PHONES = [("app-home", "La Home", "il check-up del mattino e il dolore misurato con un tocco"),
          ("app-riorganizza", "L'adattività", "«venerdì non posso»: la settimana si riorganizza, e si vede prima"),
          ("app-chat", "La chat", "il coach ricorda i dolori e dice su quali dati ha risposto"),
          ("app-oggi", "Cosa fare oggi", "la seduta di oggi spiegata, con il passo ricavato dai test")]
DESK = [("pt-atleti", "Tutti gli atleti", "condizione, settimana e avvisi in una riga"),
        ("pt-atleta", "Un atleta", "lo storico, i dolori e il piano del trainer"),
        ("pt-bozza", "La bozza", "Myono scrive la scheda, il trainer la corregge e la approva")]

def gallery(items, cls):
    return f'<div class="{cls}">' + "".join(
        f'<figure><img src="{img(n)}" alt="{t}"><figcaption><b>{t}</b> · {c}</figcaption></figure>' for n, t, c in items) + "</div>"

def chart(width=560, height=220):
    vals = [(r["anno"], r["ricavi"], r["costi"]) for r in R]
    top = max(max(v[1], v[2]) for v in vals) * 1.1
    bw, gap = (width - 40) / len(vals), 6
    out = [f'<svg viewBox="0 0 {width} {height}" width="100%" role="img" aria-label="Ricavi e costi per anno">']
    for i, (anno, ric, cos) in enumerate(vals):
        x = 30 + i * bw
        for j, (v, col) in enumerate(((ric, "#ff0aa0"), (cos, "#5b6180"))):
            hh = (height - 40) * v / top
            out.append(f'<rect x="{x + j * (bw / 2 - gap / 2) + gap:.1f}" y="{height - 24 - hh:.1f}" width="{bw / 2 - gap * 1.5:.1f}" height="{hh:.1f}" rx="3" fill="{col}"/>')
        out.append(f'<text x="{x + bw / 2:.1f}" y="{height - 6}" fill="#a8acba" font-size="12" text-anchor="middle" font-family="Jost">{anno}</text>')
    out.append('<rect x="30" y="4" width="10" height="10" fill="#ff0aa0"/><text x="46" y="13" fill="#a8acba" font-size="12" font-family="Jost">Ricavi</text>'
               '<rect x="110" y="4" width="10" height="10" fill="#5b6180"/><text x="126" y="13" fill="#a8acba" font-size="12" font-family="Jost">Costi</text></svg>')
    return "".join(out)

def table_pl():
    rows = [("Utenti attivi (fine anno)", "mau", False), ("Paganti Pro (fine anno)", "paganti", False),
            ("Personal trainer paganti", "pt", False), ("Atleti seguiti dai trainer", "atleti_pt", False),
            ("Ricavi B2C (netti di IVA e Stripe)", "ricavi_b2c", True), ("Ricavi B2B", "ricavi_b2b", True),
            ("Ricavi totali", "ricavi", True), ("Costo del modello AI", None, True), ("Acquisizione utenti e trainer", "acquisizione", True),
            ("Server e servizi", "infra", True), ("Marketing", "marketing", True), ("Persone", "persone", True),
            ("Commercialista, legale, assicurazione, strumenti", "altri_fissi", True), ("Costi totali", "costi", True),
            ("Risultato operativo", "risultato", True), ("Cumulato", "cumulato", True)]
    head = "<tr><th></th>" + "".join(f"<th>{r['anno']}</th>" for r in R) + "</tr>"
    body = []
    for label, key, money in rows:
        cls = ' class="tot"' if key in ("ricavi", "costi", "risultato") else ""
        cells = []
        for r in R:
            v = r["ai_b2c"] + r["ai_b2b"] if key is None else r[key]
            txt = eur(v) if money else f"{v:,}".replace(",", ".")
            c = ' class="bad"' if money and v < 0 else (' class="ok"' if key in ("risultato", "cumulato") and v > 0 else "")
            cells.append(f"<td{c}>{txt}</td>")
        body.append(f"<tr{cls}><td>{label}</td>{''.join(cells)}</tr>")
    return f"<table>{head}{''.join(body)}</table>"

pp, pt = m["per_pagante"], m["per_pt"]
picco = min(r["cumulato"] for r in R)
pareggio = next((r["anno"] for r in R if r["risultato"] > 0), None)

SEZIONI = [
 ("Business plan", "Myono", f"""<p class="mut">Il coach di allenamento con l'intelligenza artificiale per chi corre, va in palestra e prepara una gara, e da adesso per i personal trainer che lo usano con i loro atleti.</p>
 <p class="mut" style="margin-top:12px">30 novembre 2026 · previsioni 2027-2031 · versione 1</p>"""),
 ("Dove siamo oggi", "L'app c'è, e la usano persone vere", f"""<ul>
 <li><b>{h['oggi_tester_b2c']} atleti</b> la provano ogni giorno (B2C), sul web, su iPhone e su Android.</li>
 <li><b>{h['oggi_pt']} personal trainer</b> la provano con i loro atleti: uno ne segue 10, l'altro 5 (<b>{h['oggi_atleti_pt']} atleti</b> in tutto).</li>
 <li>In produzione su Railway, con i pagamenti ancora spenti: si accendono con il lancio.</li>
 <li>Costruita da due fondatori: Luca (prodotto) e Davide (le regole di allenamento e di nutrizione).</li></ul>"""),
 ("Il problema", "Un piano di allenamento è fermo; la vita no", """<ul>
 <li>Le app di allenamento danno un programma e poi lo lasciano solo: un giorno saltato, un dolore, una cena, una donazione di sangue, e il piano non si adatta.</li>
 <li>Un personal trainer vero costa 50-80 € al mese e segue pochi atleti: tra una seduta e l'altra non c'è.</li>
 <li>Le chat generiche con l'AI rispondono bene ma non sanno niente del tuo storico, e su salute e dolore possono dire cose pericolose.</li></ul>"""),
 ("Value proposition", "Un coach che conosce tutto di te, e riorganizza la tua settimana", """<ul>
 <li><b>Per l'atleta</b>: piani per maratona, mezza, Hyrox, CrossFit e palestra; la settimana si riorganizza da sola quando cambia qualcosa, e il coach spiega perché.</li>
 <li><b>Tutti i dati in un posto</b>: orologio (Garmin, Apple Salute, .FIT), pasti, peso, check-up del mattino, dolori, analisi del sangue.</li>
 <li><b>Per il personal trainer</b>: una dashboard con tutti i suoi atleti, gli avvisi che contano (un dolore, una settimana saltata), e schede scritte con Myono che lui modifica e approva. Vince sempre il piano del trainer.</li></ul>"""),
 ("L'app per l'atleta", "Home, adattività, chat e la giornata", "@@PHONES@@"
  + '<p class="mut" style="margin-top:8px">Schermate dell\'app di oggi, dal carosello del lancio (09/11).</p>'),
 ("La dashboard del trainer", "Il desktop del personal trainer", "@@DESK@@"
  + '<div class="box" style="margin-top:10px">Mock: la dashboard è progettata, non ancora costruita. I due trainer in prova oggi usano l\'app dell\'atleta.</div>'),
 ("Unique selling proposition", "L'AI propone, le regole decidono", """<p>Myono non è una chat con un modello: <b>il calendario, i carichi, i dolori e i tetti li calcola il codice</b>, con regole scritte da un preparatore e provate con i tester; il modello legge le parole libere e spiega. Per questo è prevedibile, sicuro sulla salute e costa poco per utente.</p>
 <ul><li>Nessuna dieta, nessun farmaco, nessuna diagnosi: un controllo del server su ogni risposta, su ogni superficie.</li>
 <li>Un dolore si misura con i bottoni, non si indovina; le sedute le cambia il codice.</li>
 <li>Il costo del modello ha un tetto per piano, per giorno e per l'applicazione intera.</li></ul>"""),
 ("Il fossato (moat)", "Gli algoritmi, e lo storico che li ha fatti", f"""<ul>
 <li><b>Il riorganizzatore della settimana</b>: sposta, accorcia e toglie le sedute rispettando gare, test, giorni di riposo, gambe stanche e preferenze dell'atleta.</li>
 <li><b>Dolori, infortuni e DOMS</b>: fasce dal modello di monitoraggio del dolore (0-2, 3-5, 6-10), dodici nature di infortunio con i loro giorni (da 7 a 90), i DOMS che scendono di un punto al giorno.</li>
 <li><b>Piani gara e schede</b>: maratona, mezza, Hyrox e CrossFit con periodizzazione, scarico e test; le schede di palestra progettate dal modello con le regole di Davide come contesto e i fatti controllati dal codice.</li>
 <li><b>Un catalogo</b> di 282 esercizi e 43 allenamenti di Hyrox, CrossFit e OCR, ognuno con tre livelli.</li>
 <li><b>Lo storico</b>: <b>1.134 decisioni datate</b> da agosto 2026, con le parole dei tester che le hanno chieste; <b>274 voci</b> dello scan di sicurezza e produzione; <b>6.778 prove automatiche</b> e 534 d'integrazione; 265 migrazioni del database. È il registro di ogni errore trovato con persone vere, e non si copia.</li></ul>"""),
 ("Piani e limiti di oggi", "Gratuito, Pro, e tre piani per i trainer", f"""<table><tr><th>Piano</th><th>Prezzo</th><th>Limite del modello</th></tr>
 <tr><td>Gratuito</td><td>0 €</td><td>{h['ai_free_mese']:.2f} € di spesa stimata al mese; tetto 0,34 $ al mese</td></tr>
 <tr><td>Pro</td><td>99 € l'anno (8,25 € al mese) o 12,99 € al mese</td><td>tetto 2,81 $ al mese, con il giorno e la settimana</td></tr>
 <tr><td>Prova del Pro</td><td>14 giorni</td><td>1,31 $ per la prova</td></tr>
 <tr><td>Trainer Starter</td><td>29 € al mese + IVA</td><td>fino a 5 atleti</td></tr>
 <tr><td>Trainer Pro</td><td>59 € al mese + IVA</td><td>fino a 15 atleti</td></tr>
 <tr><td>Trainer Studio</td><td>129 € al mese + IVA</td><td>fino a 40 atleti</td></tr></table>
 <p class="mut" style="margin-top:8px">Dal 28/11 il limite di un atleta è solo la spesa del modello in dollari, come la fattura. I prezzi del Pro sono IVA inclusa. Si paga sul web (Stripe): niente commissione degli store.</p>"""),
 ("Quanto costa un utente", "Misurato in produzione, non stimato", f"""<ul>
 <li>Il 21/11 la spesa del modello di 7 utenti attivi in 30 giorni: <b>0,49 € al mese di media</b>, mediana 0,11 €, il più attivo 2,58 €. Due terzi sono i commenti automatici della Home.</li>
 <li>Nel modello: <b>{pp['ai_mese']:.2f} € al mese per un Pro</b> (0,50 misurato più il 20%), {h['ai_free_mese']:.2f} € per un Gratuito attivo.</li>
 <li>Un Pro rende <b>{pp['ricavo_mese']:.2f} € al mese</b> netti di IVA e Stripe: restano <b>{pp['margine_mese']:.2f} €</b> dopo il modello.</li>
 <li>Un trainer rende in media <b>{pt['ricavo_mese']:.2f} € al mese</b> e costa {pt['ai_mese']:.2f} € di modello per i suoi {m['atleti_medi_pt']} atleti.</li></ul>
 <div class="box" style="margin-top:10px">Il campione è di 7 persone: con gli abbonamenti veri si rilegge.</div>"""),
 ("Le ipotesi", "Prudenti, e tutte scritte", f"""<ul>
 <li><b>Mercato iniziale</b>: Italia, poi l'Europa dal 2029. Nessuna campagna pubblicitaria grande.</li>
 <li><b>Utenti attivi a fine anno</b>: {', '.join(f"{v:,}".replace(',', '.') for v in h['mau_fine_anno'])}; paganti il {int(h['conversione_pagante'][0]*100)}-{int(h['conversione_pagante'][-1]*100)}% degli attivi (la media delle app di fitness è 2-6%).</li>
 <li><b>Il Pro</b>: il {int(h['quota_annuale']*100)}% sceglie l'annuale; un mensile paga in media {h['mesi_pagati_mensile']} mesi; un quarto dei paganti di inizio anno se ne va nell'anno.</li>
 <li><b>I trainer paganti a fine anno</b>: {', '.join(str(v) for v in h['pt_paganti_fine_anno'])}; mix 55% Starter, 38% Pro, 7% Studio; il 30% lascia ogni anno; i primi tre mesi di prova gratuiti.</li>
 <li><b>Acquisizione</b>: {h['cac_pagante'][0]}-{h['cac_pagante'][-1]} € per un pagante nuovo, {h['cac_pt'][0]}-{h['cac_pt'][-1]} € per un trainer nuovo (demo, contatti diretti, prova).</li>
 <li><b>Persone</b>: i due fondatori non si pagano nei primi due anni; un collaboratore a metà tempo dal 2029, a tempo pieno dal 2030, due dal 2031.</li></ul>"""),
 ("Previsione a 5 anni", "Il conto economico", table_pl() + f'<p class="mut" style="margin-top:8px">Ricavi netti di IVA e commissioni di Stripe. Il B2B è fatturato IVA esclusa. Le cifre sono arrotondate all\'euro.</p>'),
 ("Ricavi e costi", f"Il pareggio nel {pareggio}" if pareggio else "Il pareggio non arriva in 5 anni", chart() + f"""<ul>
 <li>Il B2B porta più della metà dei ricavi fino al 2031: un trainer paga quanto sette atleti Pro.</li>
 <li>Il margine lordo (ricavi meno il costo del modello) resta intorno al {R[-1]['margine_lordo']}%.</li>
 <li><b>Il fabbisogno</b>: le perdite cumulate toccano <b>{eur(-picco)}</b> nel {next(r['anno'] for r in R if r['cumulato'] == picco)}; con un margine di sicurezza servono circa <b>40.000 €</b> fino al pareggio.</li></ul>"""),
 ("Cosa non c'è nei numeri", "Detto, per non sorprendere nessuno", """<ul>
 <li>Il compenso dei fondatori nei primi due anni (zero nel modello).</li>
 <li>La fattura esatta di Railway, del commercialista e dell'avvocato: stime, da sostituire con i preventivi.</li>
 <li>Le tasse sull'utile e l'IVA dei paesi esteri (OSS) quando si apre all'Europa.</li>
 <li>Un cambio di prezzo del fornitore del modello: nel piano il modello costa circa un quarto dei ricavi; se raddoppiasse, il margine lordo scenderebbe intorno al 50%, e i tetti per piano andrebbero rivisti.</li>
 <li>Le regole degli store sui pagamenti esterni e il lavoro legale per gli atleti dai 16 anni: da verificare con un legale.</li></ul>
 <div class="box" style="margin-top:10px">Da riempire: i preventivi dei costi fissi, l'importo del round, le fonti dei numeri di mercato.</div>"""),
 ("I prossimi passi", "Dal test al lancio", """<ul>
 <li>Gennaio 2027: si accendono i pagamenti; i 15 tester e i 2 trainer diventano i primi casi.</li>
 <li>Primo trimestre: 10 trainer in prova di 3 mesi; la dashboard del trainer dalla bozza ai mock già pronti.</li>
 <li>Entro giugno 2027: 600 utenti attivi e 12 trainer paganti, il primo obiettivo del piano.</li>
 <li>Ogni trimestre: si rileggono il costo vero per utente e le conversioni, e si aggiorna questo documento.</li></ul>"""),
]

def phone():
    parts = [f'<section class="card" style="margin:16px 0"><p class="eyebrow">{i:02d} · {t}</p><h2 style="font-size:22px;font-weight:500;margin:6px 0 10px">{h2}</h2>{body}</section>'
             for i, (t, h2, body) in enumerate(SEZIONI, 1)]
    css = CSS_BASE + ".ph{display:grid;grid-template-columns:1fr 1fr;gap:10px}.dk{display:grid;gap:10px}figure{margin:0}figure img{width:100%;border-radius:10px;display:block}figcaption{font-size:12.5px;color:var(--mut);margin-top:4px}" + "main{max-width:640px;margin:0 auto;padding:16px}table{font-size:12px}td,th{padding:5px 4px}.scroll{overflow-x:auto}"
    parts = [p.replace("@@PHONES@@", gallery(PHONES, "ph")).replace("@@DESK@@", gallery(DESK, "dk")) for p in parts]
    body = "".join(p.replace("<table>", '<div class="scroll"><table>').replace("</table>", "</table></div>") for p in parts)
    return f'<!doctype html><html lang="it"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Myono · Business plan</title><style>{css}</style></head><body><main>{body}</main></body></html>'

def slides():
    css = CSS_BASE + """@page{size:1280px 720px;margin:0}body{background:#05040c}
.slide{width:1280px;height:720px;margin:0 auto 24px;padding:56px 72px;position:relative;overflow:hidden;
background:radial-gradient(900px 500px at 85% -10%,rgba(255,10,160,.18),transparent 60%),radial-gradient(700px 500px at -10% 110%,rgba(90,70,255,.16),transparent 60%),var(--bg);page-break-after:always}
.slide h2{font-size:40px;font-weight:500;margin:10px 0 24px;line-height:1.1}.slide ul{font-size:20px}.slide li{margin:10px 0}.slide p{font-size:20px}
.slide table{font-size:15px}.slide .num{position:absolute;right:48px;bottom:28px;color:var(--mut);font-size:14px}
.slide.cover h2{font-size:96px;margin-top:150px}.slide .box{font-size:16px}
@media print{.slide{margin:0}}
.slide .ph{display:flex;gap:22px;justify-content:center}.slide .ph figure{margin:0;width:196px}.slide .ph img{width:196px;border-radius:14px;display:block}
.slide .dk{display:grid;grid-template-columns:620px 310px;justify-content:center;gap:8px 24px;align-content:start}.slide .dk figure{margin:0}.slide .dk figure:first-child{grid-row:span 2}
.slide .dk img{width:100%;border-radius:10px;display:block}.slide figcaption{font-size:14px;color:var(--mut);margin-top:6px;line-height:1.3}
.slide.gal{padding-top:40px}.slide.gal h2{margin-bottom:14px}.slide .dk figcaption{margin:2px 0 4px}.slide svg{max-height:330px}.slide table td,.slide table th{padding:3px 8px}.slide table+p{font-size:14px}.slide.gal p.mut,.slide.gal .box{font-size:14px}"""
    out = []
    for i, (t, h2, body) in enumerate(SEZIONI, 1):
        cls = "slide cover" if i == 1 else ("slide gal" if "@@" in body else "slide")
        body = body.replace("@@PHONES@@", gallery(PHONES, "ph")).replace("@@DESK@@", gallery(DESK, "dk"))
        if "<table>" in body and t == "Previsione a 5 anni":
            body = body.replace("<table>", '<table style="font-size:13px">')
        out.append(f'<section class="{cls}"><p class="eyebrow">{t}</p><h2>{h2}</h2>{body}<span class="num">Myono · {i:02d}</span></section>')
    return f'<!doctype html><html lang="it"><head><meta charset="utf-8"><title>Myono · Business plan (slide)</title><style>{css}</style></head><body>{"".join(out)}</body></html>'

(HERE / "telefono.html").write_text(phone())
(HERE / "slide.html").write_text(slides())
print("ok", len(SEZIONI))
