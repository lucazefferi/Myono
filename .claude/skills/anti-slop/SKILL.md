---
name: anti-slop
description: Il controllo «anti AI-slop» di un mock o di un'interfaccia prima di mostrarla - i dieci segni dell'aspetto «fatto dall'IA» da cercare, le regole di chi rifinisce (un accento, numeri veri, foto vere, una cosa da fare per schermata) lette con le regole di Myono, i siti dove guardare prima di disegnare, e cosa della mappa non si usa qui. Da usare prima di ogni mock, redesign o pagina nuova (anche landing e pitch), insieme a controllo-ui.
---

# Niente «AI slop»: il controllo prima di mostrare un mock

Chiesto da Luca il 24/12, con la mappa «100 free skills - Anti AI-slop design map»: *«Registra queste indicazioni per il
futuro dopo averne verificato la compatibilità con nostre regole attuali»*. Nasce anche dai mock del 15/12, fatti con due
skill di design installate e tornati indietro con *«Bocciati»* e *«È orribile butta via tutto»*: sembravano fatti da una
macchina. Qui c'è quello che della mappa vale per Myono, già confrontato con le regole della casa; dove le due non
coincidono **vince la regola nostra**, ed è scritto accanto.

`controllo-ui` dice **come si guarda** una pagina; questa skill dice **cosa si cerca** prima di mandarla a Luca.

## Il giro, in quattro passi

1. **Leggere.** La richiesta, la pagina com'è oggi, e `src/main/resources/CLAUDE.md` con le due cartelle sotto: il nostro
   «file del design» è quello, non se ne apre un altro. In una frase: per chi è la schermata e cosa deve farci.
2. **Segnare i segni**, con la tabella qui sotto, sul mock o sulla cattura.
3. **Rifare in una direzione sola**, un pezzo alla volta: prima la parte alta della schermata, poi il resto. La prima
   stesura non si manda: la si guarda, si scrivono tre cose che non vanno, si corregge.
4. **Controllare**: sul telefono (360 e 430 punti, skill `controllo-ui`), il contrasto, i fatti.

## I dieci segni, e la regola nostra

| Il segno | Da noi |
|---|---|
| Sfumature viola-blu «di serie» | I colori sono quelli della tavolozza dell'atleta (`--accent`, `--accent-2`) sui materiali già definiti (fondo, vetro, foto sfumate). Nessuna sfumatura inventata per riempire |
| Un carattere qualunque per tutto (Inter) | Jost, 400 e 500 soltanto (`NothingIsBoldButTitlesTest`); lo stesso in un mock fuori dall'app |
| Emoji al posto delle icone | Mai. Le icone sono in `fragments/icons.html`; una nuova si traccia (`tools/trace_icon.py`) |
| La solita griglia di tre carte | Tre tessere uguali solo per tre dati dello stesso tipo (Passi, Sonno, Battito). Mai tre carte «icona, titolo, frase» per riempire |
| Bottoni che brillano | `NoGlowTest`. L'alone sta solo dove Luca l'ha messo (`src/main/resources/CLAUDE.md`, «alone») |
| Carte dentro carte | «Una tessera dentro a una carta non ha una faccia sua: ha un filo» |
| Testo grigio su un colore | 4,5 a 1 sulla pagina, almeno 3 su carte e caselle (`ContrastTest`); su un pieno il testo è il suo `--on-…` |
| Una tessera con l'icona per ogni titolo | Un titolo è testo. L'icona sta dove si preme, o dove distingue una disciplina |
| Testimonianze inventate | Mai: niente recensioni, numeri di iscritti o loghi che non esistono. Pagamenti e abbonamenti non si presentano come funzionanti |
| Testi che non dicono niente | Ogni frase dice cosa c'è o cosa fare. «Le spiegazioni solo dove davvero servono» (Davide, 10/12). Una frase a effetto che va spiegata si riscrive: il titolo «Il piano perfetto dura fino a mercoledì» è tornato indietro con *«Che cazzo vuol dire»* (Luca, 27/12) |

## Le regole di chi rifinisce, lette con le nostre

- **Un accento per schermata**: da noi l'accento della tavolozza e il suo colore di dettaglio, e basta. I colori che hanno
  un significato (condizione, grafici del telefono, tipi di blocco, dolore) stanno solo sul loro dato.
- **Uno o due caratteri**: uno.
- **Foto vere o niente**: skill `foto-carta`. Un'immagine generata per riempire uno schermo è già stata bocciata (15/12).
- **Solo numeri veri**: un mock si fa dall'app locale con l'atleta di prova; se è disegnato a mano, i numeri tornano fra
  loro (78 su 100 dice «BUONA», non «OTTIMA»).
- **Una cosa da fare per schermata**: una sola azione in evidenza. **Ma i numeri del giorno restano tutti in vista**:
  Luca, 15/12, *«non far fare troppe azioni all'utente per ottenere ciò che vuole sapere»*. Si alleggerisce con colori,
  effetti e misure, non nascondendo i dati dietro un tocco.
- **Uno stile è un materiale, non un progetto**: Bento e Vetro cambiano la materia delle stesse pagine. Un mock si mostra
  in tutti e due, e quello che c'è in uno solo si dice.
- **Critica prima di mostrare**: le deviazioni da un mock approvato si dicono prima delle catture, una riga ciascuna.

## Prima di mandarlo

- nessuna sfumatura fuori dalla tavolozza, nessuna emoji, nessun alone nuovo;
- ogni numero è vero, o torna con gli altri;
- si legge a 360 punti (la mappa dice 375: il nostro telefono più piccolo è 360);
- il testo passa il contrasto;
- un solo passo successivo chiaro, e i dati del giorno in vista;
- nei due stili.

## Dove guardare prima di disegnare

Cinque siti mandati il 26/12 (*«Installale e memorizzale»*, da un post «If you design with AI, this is all you need»). Sono
siti da guardare, non pacchetti: non si installa niente. **Dal 27/12 si aprono anche
dalla sessione nel cloud** (il browser di `controllo-ui`), tranne `land-book.com`: ferma i browser automatici con una pagina
contro i robot, che non si aggira, e lo guarda chi disegna da un browser suo. Si
guardano per l'idea, poi si rifà con le nostre regole: niente si copia, e quello che contraddice questa pagina non entra.

| Sito | Cos'è (dal post) | A cosa serve da noi |
|---|---|---|
| `land-book.com` | raccolta di landing page | la landing e le pagine pubbliche (`lp-*`) |
| `recent.design` | galleria di design web | la landing e le pagine pubbliche |
| `landdding.com` | raccolta di landing page, quattro gratis per categoria | la landing e le pagine pubbliche. Nel suo rapporto del 2026, per un prodotto con l'IA la prima schermata è una prova che si tocca, non una foto del prodotto |
| `60fps.design` | animazioni di interfacce per il telefono, tutte da guardare gratis. Le sue skill sono per SwiftUI e chiedono il suo server a pagamento: non si installano | un'animazione nuova dell'app: si prende il gesto, e si scrive con le tre durate e le due curve di `:root` (`src/main/resources/static/CLAUDE.md`) |
| `sceneai.art` | raccolta di prompt per immagini generate | **non per l'app**: le foto sono vere (skill `foto-carta`), e un'immagine generata per riempire uno schermo è già stata bocciata (15/12). Al più, un'idea di inquadratura da rifare con una foto vera |

## Cosa della mappa non si usa qui

- **Le skill e le raccolte di terzi** che la mappa elenca (unslop, Impeccable, Hallmark, awesome-design-md, UI UX Pro Max,
  frontend-design, diagram-design) **non si installano**: una skill di terzi porta nel repository istruzioni e codice di
  altri, e quelle provate il 15/12 sono state tolte lo stesso giorno. Se ne prova una solo quando Luca la nomina.
- **I blocchi pronti** (shadcn/ui, Tailwind, Magic UI, Motion for React, daisyUI, React Bits): chiedono React o un passo
  di compilazione, e qui non ci sono. Le raccolte di icone e Google Fonts nemmeno: le icone sono le nostre, e Jost lo
  serviamo noi.
- **Un «file del design» e un «file del prodotto» nuovi**: sarebbero una copia dei `CLAUDE.md` delle cartelle e del `README.md`.
- **Il voto numerico alla pagina**: da noi una pagina si guarda e i dubbi si dicono.
