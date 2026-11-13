SET LOCAL lock_timeout = '5s';

-- V227__a_day_is_yes_or_no.sql
--
-- Le ore se ne vanno (Luca, 13/11: «Togliamo la gestione degli orari [...] le regole sui giorni in cui non mettere allenamenti
-- li prende dalla fase di creazione allenamenti. Stile di vita e orari è una copia di riorganizza settimana: non ha più senso
-- di esistere»). Un giorno di una settimana è sì o no: lo dicono i giorni «no» dei piani (macro_cycles.unavailable_days), e un
-- tocco in «Riorganizza la settimana» lo cambia per quella settimana sola. docs/DECISIONI.md 2026-11-13 (25), OPERAZIONI.md.
--
-- athlete_week_days.trains: il giorno toccato in «Riorganizza», vero si allena, falso riposa. Una riga c'è solo per un giorno
-- toccato; un giorno senza riga lo decidono i piani. NULLO su una riga scritta dal codice di prima (le ore di «Stile di vita e
-- orari»), che il codice nuovo non conta: la settimana tipo copiata in avanti non c'è più.
--
-- DALLE SETTIMANE DI PRIMA passano solo i riposi, ognuno nella sua settimana: un giorno che l'atleta aveva tolto resta tolto in
-- quella settimana. I giorni con le ore no: dire «mi alleno» lo facevano gli orari anche sopra un giorno «no» del piano, e con
-- loro tornerebbe la domenica che Luca aveva escluso (DECISIONI 2026-10-31, «Ho detto no sabato e domenica e mette le
-- domeniche!»). Una riga scritta dal codice di prima nel minuto del rilascio non passa, come in V182.
--
-- NIENTE CHECK DA ALLENTARE: una riga nuova scrive solo trains, con minutes nullo, moments 0 e sport nullo, cioè il ramo del
-- riposo di ck_athlete_week_days_rest (V180), qualunque sia trains; kept_minutes resta nullo (V201).
--
-- LE COLONNE DELLE ORE RESTANO, E NON SI LEGGONO PIU': minutes, moments, sport e kept_minutes, con users.never_train_days (V182).
-- Il codice di prima le legge ancora per il minuto del rilascio; si tolgono con una migrazione nel rilascio dopo
-- (src/main/resources/db/CLAUDE.md, OPERAZIONI.md, docs/lavoro/DA-FARE.md §71).
--
-- QUANTO PESA: una colonna nullabile senza default non riscrive la tabella; l'UPDATE tocca i soli riposi, al più otto
-- settimane per atleta con sette giorni l'una.
--
-- CHI CANCELLA, E QUANDO: come V180. È dell'atleta, resta finché resta l'account (ON DELETE CASCADE), e «ricomincia da capo» la
-- tiene. NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: i riposi di ognuno tradotti da SQL.

ALTER TABLE athlete_week_days ADD COLUMN trains boolean;

UPDATE athlete_week_days SET trains = false WHERE minutes IS NULL;

COMMENT ON COLUMN athlete_week_days.trains IS
    'A day touched in Rearrange the week, for that week only: true trains, false rests. NULL on rows written before V227.';
