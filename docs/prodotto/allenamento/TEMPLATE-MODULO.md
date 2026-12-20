# MYONO — TEMPLATE PER UN NUOVO MODULO DI DISCIPLINA
*Documento per il team, non va nel prompt.* Usalo per ciclismo, nuoto, triathlon, forza, ecc.

## Regole di scrittura
- **Lunghezza:** massimo ~4.000 token per modulo; il Core è condiviso e non va ripetuto.
- **Solo ciò che cambia rispetto al Core:** zone, sedute, limiti numerici, preset.
- **Forma:** tabelle e regole imperative, con numeri e intervalli espliciti. Niente storia, citazioni o spiegazioni lunghe: quelle vanno nella guida di riferimento completa (una per disciplina, usata dal team e consultabile a richiesta).
- **Stessa struttura e stessi nomi di sezione** in ogni modulo, così il modello li legge allo stesso modo.

## Sezioni obbligatorie
1. **Zone:** ancora della disciplina (es. corsa vS/VDOT; ciclismo FTP/CP; nuoto CSS) e tabella Z1-Z7 con % dell'ancora, % FC, RPE, uso.
2. **Livelli L0-L5 nella disciplina:** volume, frequenza, prestazione di riferimento.
3. **Limiti specifici:** durata massima delle sedute, limiti di qualità per seduta, tempi di recupero.
4. **Catalogo delle sedute:** seduta, zona, struttura per livello, recuperi, livello minimo.
5. **Progressioni:** ordine di progressione e scale di progressione per tipo di seduta; percorso da L0.
6. **Piano per obiettivo:** durata, prerequisiti, volumi di picco, fasi, distribuzione dell'intensità, curve del volume, taper, settimane tipo, gare.
7. **Preset di metodo:** regole sintetiche e scelta di default.
8. **Correzioni ambientali:** quelle che riguardano la disciplina.
9. **Complementari e test.**

## Che cosa deve calcolare il codice dell'app (non il modello)
- **Indice di prestazione e zone** (passo, potenza, FC) a partire da test, gare o dispositivi.
- **Metriche di carico:** volume medio delle ultime 4 settimane, seduta più lunga degli ultimi 30 giorni, costanza, CTL/ATL/TSB, ACWR, monotonia.
- **Classificazione dei livelli** per dimensione e profilo di rischio.
- **Scheletro del piano:** fasi e volumi settimanali secondo le curve del modulo.
- **Correzioni ambientali** applicate ai ritmi.
- **Validatore dei vincoli** (Core §6 + modulo §2-3). Se il piano generato viola una regola, si rimanda al modello con l'elenco preciso delle violazioni.

## Più discipline insieme (es. triathlon)
- **Prompt:** Core + i moduli delle discipline coinvolte + un breve modulo "multisport" con le regole di combinazione: quante sedute per disciplina, sedute combinate bici-corsa, ordine delle sedute dure.
- **Carico:** si somma con sRPE × minuti (oppure TSS) su tutte le discipline. I tetti di impatto (es. il lungo di corsa) restano per disciplina.
