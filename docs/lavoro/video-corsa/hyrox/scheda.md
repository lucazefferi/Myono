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
Davide genera slitta, wall ball e affondi con Gemini, su sfondo verde, partendo dalle sue tavole di pose. La tavola qui sopra (sei scene di sola corsa) è superata: della corsa resta un pezzetto.
- `gemini-wall-ball.mp4`: il wall ball di Gemini. La palla arrivava all'altezza della testa. `wall.py` toglie il verde, stacca la palla mentre vola e la fa salire al bersaglio in alto; il volo dura 0,98 secondi. Dopo 8,6 secondi l'uomo cammina: quel pezzo non si usa.
- Prima di `wall.py` si estraggono i fotogrammi: `ffmpeg -i gemini-wall-ball.mp4 hyrox/w/%03d.png`.
