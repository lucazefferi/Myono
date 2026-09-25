---
name: scan-voce
description: Una voce di docs/lavoro/SCAN-PRODUZIONE.md che cambia stato (corretta, non corretta per decisione, in sospeso) e il memo in docs/lavoro/DA-FARE.md §16 rigenerato nello stesso commit. Da usare ogni volta che si tocca lo stato di una voce dello scan.
---

# Una voce dello scan cambia stato

1. **Lo stato giusto.** `CORRETTO (nota)` quando la correzione è nel commit, con la prova vista
   fallire; `NON CORREGGO (perché)` quando Luca ha deciso di non farla - anche questa è chiusa;
   `IN SOSPESO (per chi)` quando aspetta qualcuno, ed è aperta. Tutto il resto è aperto.
2. **Lo script**, dalla radice del repository:
   `python3 .claude/skills/scan-voce/segna.py S-009 "nota"` segna la voce `CORRETTO (nota)` tenendo
   gravità e verifica, e togliendo APERTO, IN SOSPESO e IN PARTE; una nota che comincia con `=` sostituisce la riga di stato intera, e si scrive senza gli asterischi del grassetto (li mette lo script). Senza
   argomenti rigenera solo il memo. Rigenera sempre le due righe fra i marcatori `scan-memo` in
   `docs/lavoro/DA-FARE.md`.
3. **Nello stesso commit**: la riga della voce in `OPERAZIONI.md` §6.3bis se è nella tabella prima
   del lancio, e una sezione in `docs/DECISIONI.md` se c'è stata una decisione.
4. **`TheScanMemoIsCurrentTest` verde**: se il memo non conta come il registro, stampa le due righe
   giuste.
