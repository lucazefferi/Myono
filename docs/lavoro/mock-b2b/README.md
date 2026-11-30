# I mock di Myono per i personal trainer (B2B)

Una **proposta**, disegnata il 30/11/2026 e **non implementata**: niente qui è codice dell'applicazione. Chiesta così: *«Fammi dei
mockup lato cliente e lato coach desktop»*, sulla bozza [`BOZZA-BUILD-B2B.md`](../BOZZA-BUILD-B2B.md), di cui segue le sedici
regole decise da Luca.

Le immagini sono in [`img/`](img/), in Bento e in Galassia (regola 14): il telefono a 390 punti, il computer a 1440, densità 2.
Si rigenerano con `node docs/lavoro/mock-b2b/rendi.mjs`. Il disegno è un kit suo (`kit.css`) con i gettoni di `app.css`.

## Lato atleta, sul telefono

| Schermata | Cosa mostra | Regole |
|---|---|---|
| `c1-invito` | L'invito di un trainer: chi è, e le otto categorie **tutte chiuse**; «le chat con Myono e i referti non li vede mai» | 1, 4, 5, 6 |
| `c2-cosa-vede` | «Cosa vede Marco»: le categorie aperte, le osservazioni scelte una per una, «Guarda come ti vede», «Chiudi il collegamento» | 1, 3, §2 |
| `c3-chat` | La chat in due sezioni dall'alto, Myono e il trainer; solo testo («una foto mandala su WhatsApp»); l'avviso di una seduta cambiata | 7, 9 |
| `c4-dolore` | Un dolore su una seduta del trainer, con i dolori non condivisi: «Lo dico a Marco?»; Myono dice le cose generiche e non tocca la seduta | 2, 8, 16 |

## Lato trainer, sul computer

| Schermata | Cosa mostra | Regole |
|---|---|---|
| `d1-atleti` | La dashboard: i numeri della settimana, una riga per atleta (condizione, sedute fatte, ultimo allenamento, avvisi calcolati da Java), la verifica di un dolore con «Cambia la seduta» e «Visto», le bozze pronte | 2, 16, §3 |
| `d2-atleta` | La pagina di un atleta: solo le schede delle categorie aperte (niente «non condiviso»), il riassunto della settimana scritto dal modello, i km, la settimana, condizione, check-up, dolori, osservazioni aperte | 2, 3, §3 |
| `d3-bozza` | La bozza di una scheda: le indicazioni del trainer, gli esercizi con i carichi da cambiare, il perché di Myono, «Rifalla con Myono» e «Approva e manda», a chi mandarla, le versioni | 8, §4 |

## Da decidere guardandoli

- **Le categorie dell'invito**: otto righe, o meno (per esempio «Allenamenti» e «Check-up» insieme)?
- **La dashboard dice «Da guardare»** con un numero: anche fuori dall'app (una mail, una notifica), e con quali parole (§4: la
  notifica non dice il dolore)?
- **Il riassunto della settimana** del trainer (`d2`) costa una chiamata ad atleta a settimana: sempre, o su richiesta?
- **«Manda anche a»** (`d3`): una scheda a più atleti in un colpo, ognuno con i suoi carichi.
- **Sara, 17 anni**, in `d1`: nessun segno sul minore nella riga; al trainer serve saperlo (la regola 12, niente obiettivi di peso)?
