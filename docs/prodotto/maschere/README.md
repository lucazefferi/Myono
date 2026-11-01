# Le maschere della cartolina, senza foto

> **[01/11]** La maschera con gli aloni è nascosta, per tutti (Luca: «Per ora nascondi la maschera con gli aloni colorati,
> rendila inaccessibile a tutti ma non eliminarla dal codice»): la cartolina ha solo quella senza veli. Il disegno degli
> aloni resta in `story.js` e torna rimettendo «aloni» in `MASCHERE`. `docs/DECISIONI.md`, 2026-11-01 (4).

> **[01/10]** Le immagini qui sotto sono di prima del 01/10: mostrano la frequenza media e la
> pastiglia del record, che la cartolina non disegna più. Ora ci sono il nome dell'allenamento e la
> coppa, un quarto colore (Vomer Green) e una seconda maschera senza veli; il banco
> (`banco.html`) va aggiornato prima di rigenerarle. `docs/DECISIONI.md`, 2026-10-01.

Queste immagini sono la **maschera vergine**: tutto quello che la cartolina disegna sopra alla
fotografia dell'atleta — gli aloni d'angolo, i veli, il marchio, il claim, la riga dei numeri, il
nome dell'allenamento con la coppa del record, il piede — e niente altro. Servono per guardare il disegno da solo, per
passarlo a qualcuno, o per confrontare una modifica con com'era prima.

Quattro scelte, più la maschera (con gli aloni o senza veli, toccando un fianco della cartolina), e nessuna cambia **cosa** c'è scritto — le cifre le decide il server — ma solo come
si dipinge:

- **dove sta il marchio**: sinistra, centro, destra;
- **il carattere**: *pulito* (Poppins, il marchio approvato) o *pennello* (Knewave per le cifre,
  Kanit corsivo per le etichette, e il marchio a pennello);
- **il colore delle scritte**: Chiaro, Scuro, Retro80, Vomer Green (bianco, nero, gradiente magenta-ciano, gradiente verde-blu) —
  il gradiente è quello del marchio del carattere scelto, misurato sul PNG. Con lo scuro i veli
  diventano chiari, o sarebbe nero su nero;
- **il colore del marchio**: gli stessi quattro, nello stesso ordine, per tutti e due i marchi; parte
  da Retro80. Il claim sotto al marchio lo segue, e l'alone dietro al blocco è chiaro sotto un
  marchio nero.

| File | Cosa mostra |
|---|---|
| `maschera-palestra-pulito-bianco.png` | Poppins, scritte bianche, marchio approvato sfumato col suo claim |
| `maschera-palestra-pennello-gradiente.png` | il riferimento: cifre a pennello sfumate, col loro bagliore |
| `maschera-palestra-pennello-bianco-logo-bianco.png` | pennello, scritte e marchio bianchi |
| `maschera-palestra-pennello-nero-logo-nero.png` | pennello in nero, veli chiari, marchio nero senza alone |
| `maschera-palestra-pulito-bianco-logo-nero.png` | i due colori separati: scritte bianche, marchio e claim neri su un alone chiaro |
| `maschera-corsa-pennello-gradiente.png` | una corsa: distanza, tempo, passo, la FC piccola e il primato |

**L'unità è più piccola delle cifre, e le colonne hanno un filetto fra loro** (25/09, dal
riferimento): «7.082 kg», «42,2 km», «6:28/km» si dipingono in due pezzi sulla stessa riga di base, e
l'unità prende il colore con cui finiscono le cifre. Un valore senza unità - un tempo, un numero di
serie - resta intero. La riga più larga, la maratona lenta, sta fra 99 e 979 px, dentro i margini.

**Le colonne le sceglie il server, non il disegno.** `StoryCardService` decide quali figure ha
quell'allenamento e le manda già formattate; la tela dipinge quello che riceve e non calcola niente
(è la stessa regola per cui il passo è quello misurato e non la distanza diviso il tempo). Quindi
una disciplina nuova non è una maschera nuova: è una riga in più là dentro. Una seduta di palestra
non mostra mai la frequenza cardiaca anche quando la riga compagna ne porta una — un battito
accanto a un conteggio di serie non dice niente.

**Nessuna di queste immagini è una risorsa dell'applicazione.** A runtime la cartolina si disegna su
una tela nel browser, perché la foto dell'atleta non deve arrivare al server: le fotografie qui
dentro si leggono e si buttano. Queste sono la stessa tela renderizzata **senza foto** — cioè
esattamente quello che si vede prima di sceglierne una.

## Rifarle

Sono generate dal codice vero (`/js/story.js`), non ridisegnate a mano: se il disegno cambia, si
rigenerano e la differenza si vede.

```sh
# 1. servi le risorse statiche dell'applicazione
(cd src/main/resources/static && python3 -m http.server 8791 &)
# 2. il banco ha bisogno di stare nella stessa origine, per i caratteri e il marchio
cp docs/prodotto/maschere/banco.html src/main/resources/static/banco.html
# 3. rendi (Playwright e Chromium sono installati nell'ambiente di sviluppo); COMBO sceglie le
#    combinazioni "disciplina,carattere,inchiostro[,inchiostro del marchio]" separate da ';' -
#    senza il quarto il marchio e' sfumato, e senza COMBO le rende tutte
cd docs/prodotto/maschere && COMBO='palestra,pennello,gradiente;palestra,pulito,bianco,nero' node rendi.mjs
# 4. e togli il banco dalle risorse
rm src/main/resources/static/banco.html
```

`banco.html` riproduce il markup del foglio (`fragments/story.html`) con i dati scritti a mano, e
`rendi.mjs` fa partire il disegno con lo stesso evento con cui HTMX consegna il foglio, poi esporta
la tela. I numeri dentro alle immagini sono di esempio. Per ogni resa stampa anche dove comincia e
dove finisce la riga dei numeri: è la misura che ha trovato la maratona a 37 px dal bordo.

**Nessuna foto va in questa cartella.** Le immagini si rendono senza foto apposta: le fotografie
degli atleti qui dentro si leggono e si buttano, e la storia di un repository è per sempre.
