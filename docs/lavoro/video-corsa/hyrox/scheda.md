# Reel Hyrox «Parti troppo forte»: pronto da generare

Proposta del 01/01/2027, per chi gareggia già. Si parte dall'anteprima leggera con la voce provvisoria, solo quando Davide dà il via.
Le sei scene sono in `tavola-1.jpg` (disegnate da `tavola.py` con il runner anime e lo sfondo del reel sulla cadenza).

| N | Voce | Schermo | Movimento |
|---|---|---|---|
| 1 | Nell'Hyrox parti troppo forte. | PARTI TROPPO FORTE, 3:43 al chilometro | corsa già lanciata, numero che pulsa sul passo |
| 2 | Perfino i Pro fanno il primo chilometro quasi in soglia, e all'ottavo perdono quarantadue secondi. | da 3:43 a 4:25, CORSA 8, +42 SECONDI | il contatore sale, le scie rallentano |
| 3 | I migliori di oggi sono più veloci, e hanno un ritmo più costante. | RITMO CHE CROLLA / RITMO COSTANTE | lo schermo si divide, le due linee si disegnano insieme |
| 4 | Confronta la tua prima corsa con l'ultima: lì vedi quanto cedi. | CORSA 1 / CORSA 8, QUANTO PERDI? | i due runner restano, cambiano le scritte |
| 5 | Parti più controllato, e allena il chilometro dopo la stazione. | PRIMO KM PIÙ CONTROLLATO, STAZIONE, 1 KM | il ciano riempie lo schermo, le pastiglie si accendono una alla volta |
| 6 | Mandalo al tuo compagno di Hyrox. Miòno è in beta gratuita, link in bio. | COSTANTE, BETA GRATUITA, LINK IN BIO | come la chiusura del reel sulla cadenza |

Un runner solo che non smette mai di correre, nessuno stacco. Voce Giulio, diretta e decisa, doppiata solo su ordine di Davide.
Le due linee della scena 3 sono illustrative: nessun numero accanto.
Niente logo Hyrox, né il nome in grande accanto al nostro: sembrerebbe una collaborazione.

## Da controllare sugli originali prima di pubblicare (finora letti solo riassunti)
- Gutiérrez-Hellín 2026, 24 uomini Pro, Hyrox Madrid 2025: 16,13 e 13,58 km/h alla prima e all'ottava corsa, cioè 3:43 e 4:25 al km. https://pubmed.ncbi.nlm.nih.gov/42697540/
- «Quasi in soglia» (circa 98%) viene da un articolo divulgativo, non dal riassunto dello studio.
- 50 migliori Pro, 2018-2024: tempi migliori insieme a un ritmo più costante, senza dire che la causa sia il ritmo. https://www.mdpi.com/2076-3417/16/13/6674
- «Allena il chilometro dopo la stazione» è un consiglio nostro, non il risultato di uno studio.

## Le animazioni nuove (Davide, 01/01/2027): meno corsa, più esercizi
Davide genera slitta, wall ball e affondi con Gemini, su sfondo verde, partendo dalle sue tavole di pose. La tavola qui sopra (sei scene di sola corsa) è superata: l'anteprima usa solo wall ball e affondi (Davide: con la slitta «veniva lungo»).
- `gemini-wall-ball.mp4` e `wall.py`: la palla di Gemini arrivava all'altezza della testa. La prima correzione aveva una piega al distacco (Davide: «si vede il cambio di traiettoria insensata»). Ora la palla si stacca mentre le mani la spingono ancora verso l'alto, e fino alla presa vola con una gravità sola. Dopo gli 8,6 secondi l'uomo cammina: quel pezzo non si usa.
- `gemini-affondi.mp4` e `passi_sul_posto.py`: un giro di due affondi, da 5 a 8,4 secondi, che si ripete; il pavimento scorre quanto il piede appoggiato.
- La slitta di Gemini è scartata: l'uomo la spinge stando dritto, mentre nella spinta vera il busto è molto basso.
- `runner.py` e `orli.json`: il runner delle clip di corsa vestito come l'uomo degli esercizi (canotta, pantaloncini, niente cappello, occhiali, maniche e calze). Calze e maniche diventano pelle; l'orlo dei pantaloncini è segnato a mano nei 26 disegni del passo; la testa viene dal wall ball.
- `reel.py`, `voce.py` (voce provvisoria), `suono.py`, `monta.sh`: l'anteprima. Corsa quando si parla di corsa, esercizio quando arriva la stazione (Davide): corsa 1 a 3:43, affondi, corsa 8 a 4:25, wall ball, corsa. L'ordine è quello della gara: gli affondi sono la settima stazione e i wall ball l'ottava, quindi non si dice «prima stazione» mostrando gli affondi.
- Voce: «Stai rovinando il tuo Hyrox e ti spiego perché (apertura sul wall ball, Davide). Parti troppo forte. I Pro corrono il primo chilometro a 3:43. Poi le stazioni, e il fiato se ne va. Ripartono più lenti: l'ottavo è a 4:25. E mancano ancora i wall ball. Parti più controllato, e allena la corsa dopo la stazione. Mandalo al tuo compagno di Hyrox. Myono è in beta gratuita, link in bio.»
- Prima degli script si estraggono i fotogrammi: il wall ball in `hyrox/w/%03d.png` (poi `misura.py`), gli affondi in `hyrox/v2/%03d.png`.
- «Quasi in soglia» e la frase sui migliori 50 sono uscite dal testo. 3:43 e 4:25 vengono dal riassunto dello studio (Gutiérrez-Hellín 2026): da ricontrollare sull'originale prima di pubblicare.

## Testo nuovo: minuti, non secondi (Davide, 01/01/2027)
Il testo sui Pro che partono a 3:43 è scartato: «se tu dici stai rovinando il tuo Hyrox e poi gli dici quello che fanno i pro, no», e il consiglio era troppo banale per chi gareggia.

- Dato, letto sul testo completo: Sports 2026, 14, 552. 67.370 gare Pro maschili dal 2018 al 2026: 1.639 chiuse in 60 minuti o meno (media 57,94), le altre in 85,07 di media. Distacchi medi: SkiErg 28 secondi, vogatore 38 secondi, sled push 1:29, burpee 1:56, affondi 2:16, sled pull 2:57, wall ball 3:24, corsa 10:12.
- Limite: il confronto è con una media di 85 minuti. Vicino all'ora il vogatore conta (nello stesso studio ha il rapporto più alto per minuto perso): va detto nella caption.
- Voce: «Stai rovinando il tuo Hyrox e ti spiego perché. Lavori sul vogatore, ma lì tra chi chiude sotto l'ora e gli altri ballano 38 secondi. Sui wall ball, più di tre minuti. Sugli affondi, più di due. E sulla corsa, dieci. Guarda i tuoi parziali: allena dove perdi minuti, non secondi. Mandalo al tuo compagno di Hyrox. Myono è in beta gratuita, link in bio.»
- Prima immagine: la slitta (Davide: «apri con la slitta che è più dinamica»). Le barre dei distacchi hanno la stessa scala e si aggiungono una alla volta.
- `muse-vogatore.mp4` (Muse), `rema.py` e `vogata.py`: via il grigio, specchiato; si ripete la prima vogata perché la seconda ha fotogrammi impastati.
- `testa.py`: la testa col codino del vogatore su wall ball, affondi e runner, e le scarpe ciano ovunque (Davide).
- `muse-slitta.mp4` (Muse) e `spinge.py`: la spinta con il busto basso. La slitta è ferma nella clip e si ritaglia con una maschera fissa; il pavimento scorre quanto arretra il piede. È la sled push: il suo distacco è 1:29, non i quasi 3 minuti dello sled pull. Sta solo in apertura, senza dato.
- La prima testa aveva un bordo grigio attorno alla coda (Davide: «fatta male»): ora viene dal fotogramma 81, e `bordo()` toglie il colore dello sfondo dall'orlo.

## Vogatore e affondi fluidi, e il palazzetto (Davide, 01/01/2027)
- `muse-vogatore-2.mp4` e `muse-affondi.mp4` (Muse, 60 fotogrammi al secondo) sostituiscono le clip di prima: `vogata.py`, `rema_t.npy` e `passi_sul_posto.py` non servono più al reel e restano solo per rifare le versioni vecchie.
- `muse2.py m2` e `muse2.py a2` ritagliano le due clip, dopo averle estratte in `hyrox/m2/%03d.png` e `hyrox/a2/%03d.png`. Gli affondi erano 24 disegni al secondo mischiati in 60 fotogrammi: lo script torna ai disegni veri, senza doppie immagini, e il reel ne usa uno per fotogramma. Così il movimento va a 1,25 volte la clip e non scatta. Il pavimento arretra di 7,33 punti a disegno, quanto il piede appoggiato.
- La testa col codino è anche sugli affondi nuovi, e le scarpe sono ciano.
- `arena.py` è lo sfondo: via case e palazzi, dentro due file di pubblico che tifa e le transenne a grata, che scorrono quando l'atleta avanza. Davide lo voleva nero, «ma nero su nero non si vede un cazzo»: nero ai bordi e un faro grigio dietro l'atleta. Nessun marchio Hyrox nel disegno.
- `foglio.py` stampa i ritagli in fila, per cercare scarpe bucate e macchie prima di montare.
- Nelle pose 45, 49 e 51 degli affondi la scarpa bianca si confondeva col grigio della clip: il contorno è ripassato a mano in `muse2.py`.

## Testo controverso: dove ti ammazzi e dove guadagni (Davide, 02/01/2027)
Davide voleva «qualcosa di controverso», con tutti gli esercizi: quelli su cui perdono tempo tutti, e quelli leggeri come controparte «su cui davvero si guadagna». Sostituisce il testo «minuti, non secondi».

- Voce: «Stai rovinando il tuo Hyrox e ti spiego perché. Ti ammazzi sulla slitta come tutti, ma la spinta vale un minuto e mezzo. Ti ammazzi sul vogatore, ma tra chi chiude sotto l'ora e gli altri ballano trentotto secondi. I minuti veri stanno dove il peso sembra leggero. Wall ball: più di tre. Gli affondi: più di due. E la corsa, a peso zero: dieci. È lì che si guadagna davvero. Mandalo al tuo compagno di Hyrox. Myono è in beta gratuita, link in bio.»
- Barre: slitta e vogatore in ciano, wall ball, affondi e corsa in magenta.
- Limiti, da dire nella caption: la tirata della slitta vale 2:57, più degli affondi, quindi si dice sempre «la spinta»; anche lo SkiErg, leggero, conta poco (28 secondi). Lo studio misura distacchi medi, non dice che allenare la corsa li recuperi. «Sembra leggero» e non «è leggero»: negli affondi il sacco pesa.
- «Come tutti» è una provocazione, non un dato.
- `giro_slitta.py`: la clip della slitta dura 5 secondi e la scena quasi 8, quindi si ripete fra due pose uguali.

## Testo corto, tabella vuota e giro (Davide, 02/01/2027)
Da un reel di @iamchrischung sui «5 modi per farsi guardare di più»: smentire subito una cosa che credono tutti, riagganciare a metà, riempire una tabella un pezzo alla volta, finire dove si comincia. «Vale» non si capiva (Davide): ora c'è uno davanti che «ti stacca». Questo testo sostituisce quello di sopra.

- Voce: «Stai rovinando il tuo Hyrox, e non è colpa della slitta. Chi chiude sotto l'ora, sulla spinta ti stacca di un minuto e mezzo. Sul vogatore, di trentotto secondi. Sugli affondi, più di due minuti. Sui wall ball, più di tre. Ma c'è un punto dove ti stacca più che in tutti questi messi insieme. La corsa: dieci minuti, a peso zero. Mandalo a chi si allena solo sulla slitta. Myono è in beta gratuita, link in bio.»
- «Più che in tutti questi messi insieme» è vero per le quattro stazioni mostrate: 1:29 + 0:38 + 2:16 + 3:24 = 7:47, la corsa 10:12. Non è vero per tutte e otto.
- La tabella c'è dall'inizio, vuota; l'ultima riga è «???» e diventa CORSA quando la voce lo dice. Fino a lì il runner è in controluce.
- Gli ultimi 0,34 secondi scorrono sulla prima immagine: il video riparte senza stacco.

## Nomi ufficiali, beta a metà, il «come» (Davide, 02/01/2027)
Sostituisce il testo di sopra.

- Voce: «Stai rovinando il tuo Hyrox, e non è colpa dello Sled Push. Chi chiude un Hyrox sotto l'ora, in media stacca gli altri di un minuto e mezzo sullo Sled Push. Trentotto secondi sul Rowing. Più di due minuti sui Sandbag Lunges. Più di tre sui Wall Balls. Myono è in beta gratuita, link in bio. Ma c'è un punto dove il distacco è più grande di tutti questi messi insieme. La corsa: dieci minuti. Ma correre di più non basta: devi saper correre con le gambe già cotte. Mandalo a chi si allena solo sullo Sled Push.»
- Le stazioni hanno il nome ufficiale. «Gli altri» e non «un amatore»: i dati sono della sola categoria Pro.
- La beta sta prima del rilancio, con la tabella ancora aperta e i «???» accesi.
- «Con le gambe già cotte» è un consiglio di allenamento, non un dato dello studio: le gambe si arroventano, la tabella e la fonte spariscono.
- Dalla beta alla fine è una corsa sola: l'inquadratura si stringe due volte, senza stacchi, e l'atleta cresce. Dopo l'ultima parola resta mezzo secondo.

## Di nuovo i nomi italiani (Davide, 02/01/2027)
Slitta, vogatore, affondi, wall ball, in voce, scritte e tabella. Il resto del testo di sopra non cambia. L'1:29 della slitta è la sola spinta (la tirata vale 2:57): lo dice la riga della fonte, e va detto nella caption.

## La lista finale e la testa pulita (Davide, 02/01/2027)
- Su «Mandalo a chi si allena solo sulla slitta» la scena si scurisce e compare la classifica di tutte le stazioni e della corsa, dalla Tabella 1 dello studio: corsa 10:12, wall ball 3:24, slitta tirata 2:57, affondi 2:16, burpee 1:56, slitta spinta 1:29, farmers carry 53 secondi (2,39 contro 1,51 minuti), vogatore 38, SkiErg 28. Resta ferma due secondi dopo la voce.
- Il titolo dice «sotto l'ora contro gli altri» e non «pro contro amatori»: sono tutte gare della categoria Pro.
- Limite: le otto stazioni insieme fanno circa 14 minuti, più della corsa. «Più grande di tutti questi messi insieme» vale per le quattro nominate prima.
- Testa: via il ciuffo basso sotto la coda e le ciocche sulla fronte (`testa.py` per corsa, wall ball e affondi; `ciuffo.py` per il vogatore, che segue l'orecchio). `runner.py` toglie le schegge grigie dai bordi di braccia e gambe; il ciano resta solo sulle scarpe.

## Il finale che si puo' applicare (Davide, 02/01/2027)
- «Ma c'è un punto dove il distacco è il più grande di tutti»: sostituisce «più grande di tutti questi messi insieme», che con la lista di tutte le stazioni non era più vero.
- «Ma correre di più non basta: allenati a correre subito dopo le stazioni, con le gambe già cotte»: dice cosa fare, non solo cosa manca.

## Massimo 25-30 secondi, apertura e chiusura uguali (Davide, 02/01/2027)
Sostituisce il testo di sopra. Dura 29,6 secondi con la voce provvisoria.

- Voce: «Stai rovinando il tuo Hyrox, e non è colpa della slitta. Chi chiude sotto l'ora, lì stacca gli altri di un minuto e mezzo. Vogatore: trentotto secondi. Affondi: più di due minuti. Wall ball: più di tre. Myono è in beta gratuita, link in bio. Ma il distacco più grande è la corsa: dieci minuti. Allenati a correre subito dopo le stazioni, con le gambe già cotte. Mandalo a chi fa solo slitta.»
- L'ultima scena è di nuovo la slitta, contata all'indietro dalla prima posa: gambe, pavimento e pubblico arrivano esattamente all'immagine di apertura.
- Titolo della lista: «Differenza media pro/amatore», voluto da Davide. I dati sono tutti della categoria Pro, quindi sotto la lista è scritto chi è chi: pro chi chiude entro l'ora, amatore tutti gli altri.
- Via la riga sul collo sotto il mento, che nella sagoma nera sembrava un baffo.

# Secondo reel: corsa e pesi in giorni separati (`rotto.py`, `voce_r.py`, `suono_r.py`, `monta_r.sh`)
Dal copione mandato da Davide il 02/01/2027. Stesse scene del primo reel, 28,3 secondi, stessa chiusura in ciclo.

- Voce: «Prepari un Hyrox con corsa e pesi in giorni separati? Fermati subito. Spingere la slitta da riposato è facile. Farlo dopo due chilometri di corsa è un altro sport. Spesso non ti manca la forza: non sai correre da stanco. Una volta a settimana: un chilometro a ritmo gara, cinquanta affondi o trenta wall ball, e un altro chilometro, senza recupero. Salvalo, e tagga il tuo compagno di gara.»
- Cambiato rispetto al copione: due chilometri e non tre, perché in gara la spinta della slitta arriva dopo il secondo; via «acido lattico», «smaltire il lattato» e «battiti a 180», spiegazioni superate o numeri senza fonte; «spesso» davanti a «non ti manca la forza».
- «L'errore n. 1» è un titolo, non un dato.

# Correzioni ai due reel (Davide, 02/01/2027)
Valgono al posto di quello che è scritto sopra.

- **Primo**, 29,9 secondi: «Chi chiude sotto l'ora, sulla slitta stacca gli altri di un minuto e mezzo», perché «lì stacca» si capiva male. La lista finale tiene le prime cinque voci (corsa, wall ball, slitta tirata, affondi, burpee), più grandi: nove in tre secondi non si leggevano. La classifica completa va nella descrizione.
- **Secondo**, 27,2 secondi: si apre con gli affondi e non con la slitta, per non somigliare al primo, e dice subito «Corsa e pesi in giorni separati? Fermati subito.» Via «L'errore n. 1». Si chiude con gli affondi nella stessa posa: i disegni 31 e 134 sono quasi uguali, e da uno all'altro il passo si richiude.
- **Regola di Davide (02/01/2027): si apre sempre con una domanda o una frase che blocca.** Nel secondo reel non si capiva che si parlasse di Hyrox: ora apre con «Vuoi rovinare il tuo Hyrox? Allena corsa e pesi in giorni separati.» e chiude con «tagga il tuo compagno di Hyrox». Dura 28,1 secondi.
- **Nel secondo, 30 burpee al posto dei 30 wall ball**: chi va solo a correre non ha una palestra attrezzata, affondi e burpee si fanno ovunque.
- Sotto «50 affondi o 30 burpee» è scritto «a corpo libero»: l'atleta disegnato ha il sacco sulle spalle, ma non serve.

# Terzo giro di correzioni (Davide, 02/01/2027)
Valgono al posto di quello che è scritto sopra.

- **Primo reel: tutto crescente.** Voce e tabella vanno da vogatore (0:38) a slitta (1:29), affondi (2:16), wall ball (3:24) e corsa (10:12); anche la lista finale cresce e finisce sulla corsa. La voce dice «Ecco quanto stacca gli altri chi chiude sotto l'ora. Vogatore: trentotto secondi. Slitta: un minuto e mezzo», e così via.
- **Tabella rifatta perché si leggeva male**: fondo scuro, nomi più grandi, numeri in colonna, le barre fuori. L'atleta è un po' più piccolo negli affondi e nella corsa, per non finirci sopra.
- **Secondo reel**: apre con «Stai rovinando il tuo Hyrox, se alleni forza e corsa in giorni separati», poi la spiegazione. La slitta è «dopo un chilometro di corsa». Si scrive «burpees».
