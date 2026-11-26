---
name: strategia-marketing
description: La revisione del materiale social di Myono fatta da un esperto di marketing social e digitale - un agente con il suo prompt, che guarda post, reel, caption, insight e profilo, controlla sul codice che le promesse siano vere, e dà consigli ordinati per impatto con un piano delle settimane dopo - e i consigli già dati. Da usare quando Davide o Luca chiedono la «strategia marketing», una revisione dei contenuti social o un parere da esperto su un post, un reel, una caption, la bio o il piano editoriale.
---

# Strategia marketing

Chiesto da Davide il 26/11: *«Attiva un agente esperto di marketing social e digitale e fagli revisionare tutto dando
consigli»*, e poi *«salva i consigli e il prompt dell'agente da poter richiamare a piacimento, chiamalo "strategia
marketing"»*.

Qui accanto:
- `prompt.md`: il prompt dell'agente. Cosa fa il prodotto, le regole sulle promesse e la forma del rapporto. La sezione
  «Il materiale» si riempie ogni volta.
- `consigli-2026-11-26.md`: la prima revisione, cioè POV motocross con gli insight, post-frase, «66 giorni», GTA 6,
  bozze, POV corsa e Stamina.
- **Una revisione nuova** si salva in un file `consigli-` con la sua data, come quello del 26/11, ma solo se chi l'ha chiesta vuole tenerla.

## Come si lancia

1. **Il materiale, in file che l'agente possa guardare.**
   - Immagini e screenshot: i loro percorsi.
   - Un video: un foglio di fotogrammi, perché l'agente non vede i video. Per esempio i primi secondi:
     `ffmpeg -i video.mp4 -vf "select='eq(n\,0)+eq(n\,15)+eq(n\,30)+eq(n\,60)+eq(n\,90)',scale=270:-2,tile=5x1" -frames:v 1 -vsync vfr foglio.jpg`
   - Gli insight di Instagram: le cifre scritte nel prompt, non solo lo screenshot.
   - Le caption pubblicate: il testo esatto.
2. **L'agente**: `general-purpose`, in background, con il testo di `prompt.md`. Si riempie la sezione del materiale e si
   aggiunge, se c'è, l'ultimo `consigli-*.md`, così l'agente dice cosa è cambiato da allora invece di ripetersi.
3. **Prima di riferire, si verifica.** L'agente legge il codice, ma una sua affermazione sul prodotto si controlla di
   persona prima di farla propria. Il 26/11 era giusta: lo scontrino non è un caso previsto da `MealEstimateService`,
   che legge il piatto e l'etichetta.
4. **Si riferisce in italiano, in breve**: le cose che spostano di più, poi pezzo per pezzo. Dove non si è d'accordo
   con l'agente lo si dice, perché il rapporto è un parere e non una decisione.

## Le regole che il rapporto non scavalca

- **Le regole di `docs/lavoro/COMUNICAZIONE.md`** valgono per ogni contenuto: immagini vere, nessuna promessa di salute
  (mai «previene gli infortuni»), i dati di un tester solo con il suo consenso scritto, la musica con i diritti.
- **Una promessa che l'app non mantiene non si pubblica.** Si controlla su `docs/prodotto/SPECIFICA.md`,
  `docs/prodotto/MODELLO.md` e sul codice. Pagamenti e abbonamenti sono segnaposto e non si presentano come funzionanti.
- **Chi decide.** Budget, link tracciati, licenze e tutto ciò che tocca l'app li decide Luca. I contenuti e la
  pubblicazione li decide Davide. I consigli restano proposte finché uno dei due non dice di sì.
