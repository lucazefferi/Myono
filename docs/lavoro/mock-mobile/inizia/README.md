# «Scegli la scheda»: iniziare un allenamento da telefono (mock del 23/10)

**La A è nel codice dal 23/10** (*«…devono sparire, in home deve rimanere il bottone che apriva questa pagina ma ora deve
portare al flusso nuovo definito nella soluzione A»*): `/allenamento`, `training/start.html`, con gli scostamenti detti in
`docs/DECISIONI.md` 2026-10-23 (12). La B (il carosello) resta qui come proposta. Chiesta così: *«Attualmente il flusso di creazione allenamenti è molto
confusionario, voglio che inizia un allenamento ti porti direttamente su [le tue schede], che però deve essere rinominato,
magari rivedendo un po' la GUI e mantenendo il promemoria in alto»*. Il primo giro (la libreria delle schede con il
promemoria sopra) è stato bocciato: *«il dominio comunque deve essere il concetto di scheda, puoi fare di meglio e deve
essere mobile friendly»*. Questo è il secondo.

**Oggi** «Inizia un allenamento» passa da due pagine: «Che allenamento fai?» (`/allenamento`, la modalità e INIZIA) e poi le
schede di quello sport (`/plans?sport=`, «Le tue schede»), con un «Esegui» per riga. Due titoli, due tocchi, e la scelta della
modalità ripete quello che le schede dicono già.

**Nel mock** è una pagina sola, a schermo intero, che si chiama **«Scegli la scheda»**:

1. **In programma oggi**, in cima, con la foto della disciplina come le carte della home.
2. **Le discipline in pastiglie che si sfogliano di lato** (Palestra 5, Corsa 2, Hyrox 1…): si apre su quella di oggi.
3. **Le schede di quella disciplina**, da scegliere con un tocco. Già scelta quella che **tocca a lei**: la fatta meno di
   recente. Su ogni carta: esercizi, serie, durata stimata e **quando l'hai fatta l'ultima volta**.
4. **Un comando solo, fermo sotto al pollice**: INIZIA · nome della scheda. Al posto dei cinque «Esegui» verdi.

Due forme della stessa idea:

- **A, elenco** (`schermo-a1-elenco`): le schede una sotto l'altra, con il cerchio di scelta. Su «Corsa» la prima carta è
  la **corsa libera col GPS**, cioè senza scheda (`schermo-a2-elenco-corsa`).
- **B, carosello** (`schermo-b-carosello`): una scheda grande alla volta, con la foto e i primi esercizi, e le altre di lato.

Ci sono dati che oggi la pagina non ha: l'ultima volta che una scheda è stata fatta (che decide anche «tocca a lei»), la
durata stimata e, per B, i primi esercizi. Si leggono con una query sola per pagina, non una per scheda.

Le immagini (360 per 760 punti, tavolozza neon) si rifanno con `node docs/lavoro/mock-mobile/inizia/rendi.mjs`, che usa
il foglio di stile vero e le icone di `fragments/icons.html`; `mock.css` ha solo la disposizione. `confronto.jpg` le
mette affiancate.
