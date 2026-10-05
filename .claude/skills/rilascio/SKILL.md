---
name: rilascio
description: Portare un cambiamento di Hybrx dal codice alla produzione - suite verde da pulito, documenti nello stesso commit, commit e push su main, CI verde su GitHub, deploy SUCCESS su Railway. Da usare per ogni commit che va pubblicato.
---

# Il rilascio

1. **La suite, da pulito**: `mvn -o -q clean test`. Verde, o non si committa. L'hook prima del commit
   lancia solo le prove veloci: la suite intera è questo passo.
2. **I documenti nello stesso commit**, con la tabella «dove va cosa» del `CLAUDE.md` in radice. Se
   una voce dello scan cambia stato, skill `scan-voce`.
3. **Il commit**: un lotto per commit. Messaggio in italiano: la prima riga dice cosa cambia, il resto
   il perché e come è stato provato. In fondo le righe di attribuzione che l'ambiente indica. Niente
   dati personali, segreti o nomi di modelli.
4. **Il push**: `git push -u origin main`. Se la rete cade, si riprova con attese crescenti (2, 4, 8,
   16 secondi).
5. **La CI**: il workflow `CI` di GitHub Actions sul commit, con le prove unitarie e quelle
   d'integrazione su PostgreSQL vero. Un push nuovo annulla la CI di quello prima (`concurrency`):
   conta l'ultimo commit. Rossa vuol dire correggere subito: un `main` rosso non aspetta.
6. **Il deploy**: Railway **non aspetta la CI** - «Wait for CI» è spento, e Luca il 05/10 ha deciso di tenerlo
   così (`OPERAZIONI.md`, S-002) - quindi un deploy `SUCCESS` non dice niente della CI: si guardano tutte e due. Il
   05/10 un commit è andato in produzione con la CI rossa (una prova d'integrazione, non il codice), e la risposta
   aveva detto «deploy riuscito, quindi CI verde». Railway costruisce il `Dockerfile`, avvia, aspetta che `/healthz` risponda (fino a 300 secondi) e gli
   passa il traffico; il vecchio chiude le richieste in corso in 45 secondi. Si controlla, in sola
   lettura, che l'ultimo deploy del servizio `Hybrx` sia `SUCCESS`. Un commit di soli documenti fa
   partire lo stesso CI e deploy.
7. **Dirlo** nella risposta: cosa è in produzione da adesso, e cosa l'utente può provare.
