# «Inizia un allenamento» in una pagina sola (mock del 23/10)

Una **proposta, non ancora implementata**. Chiesta così: *«Attualmente il flusso di creazione allenamenti è molto
confusionario, voglio che inizia un allenamento ti porti direttamente su [le tue schede], che però deve essere rinominato,
magari rivedendo un po' la GUI e mantenendo il promemoria in alto»*.

**Oggi** «Inizia un allenamento» passa da due pagine: «Che allenamento fai?» (`/allenamento`, si sceglie la modalità e si
preme INIZIA) e poi le schede di quello sport (`/plans?sport=`, «Le tue schede»), dove si preme «Esegui». Due titoli diversi,
due tocchi prima di arrivare alla scheda, e la scelta della modalità ripete quello che le discipline dicono già.

**Nel mock** è una pagina sola, «Inizia un allenamento»:

1. **In programma oggi** in cima, la carta di «Che allenamento fai?». Se la seduta di oggi non ha una scheda dice di
   sceglierla sotto (A); se ce l'ha, porta un ESEGUI grande, verde come la partenza della corsa (B): un tocco solo.
2. **Senza scheda, col GPS**: la corsa, la bici, la camminata libere, la prima riga di «Che allenamento fai?».
3. **Le tue schede**, una carta per disciplina come la libreria (`/plans`): quella di oggi per prima, aperta e segnata
   «OGGI», le altre chiuse con la V; in ogni riga il nome, i conti e «Esegui», e in fondo «+ Aggiungi …».

Dentro a una disciplina la riga non ripete lo sport («PALESTRA ·») né la sua sagoma: lo dice la testata della carta.

Le immagini (`schermo-*.jpg`, 360 punti, tavolozza neon) si rifanno con `node docs/lavoro/mock-mobile/inizia/rendi.mjs`,
che usa il foglio di stile vero e le icone di `fragments/icons.html`; `mock.css` ha solo quello che il foglio non ha.
