# Le maschere della cartolina, senza foto

Queste tre immagini sono la **maschera vergine**: tutto quello che la cartolina disegna sopra alla
fotografia dell'atleta — gli aloni d'angolo, i veli, il marchio, il claim, la riga dei numeri, la
pastiglia del record, il piede — e niente altro. Servono per guardare il disegno da solo, per
passarlo a qualcuno, o per confrontare una modifica con com'era prima.

| File | Quando esce |
|---|---|
| `maschera-palestra.png` | una seduta tracciata qui: **TEMPO · SERIE · TONNELLAGGIO** |
| `maschera-corsa.png` | una corsa: **DISTANZA · TEMPO · PASSO MEDIO**, più la riga piccola della FC media |
| `maschera-corsa-record.png` | la stessa, quando quella corsa è il primato dell'atleta su una distanza classica |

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
cp docs/maschere/banco.html src/main/resources/static/banco.html
# 3. rendi (Playwright e Chromium sono installati nell'ambiente di sviluppo)
cd docs/maschere && node rendi.mjs
# 4. e togli il banco dalle risorse
rm src/main/resources/static/banco.html
```

`banco.html` riproduce il markup del foglio (`fragments/story.html`) con i dati scritti a mano, e
`rendi.mjs` fa partire il disegno con lo stesso evento con cui HTMX consegna il foglio, poi esporta
la tela. I numeri dentro alle immagini sono di esempio.
