SET LOCAL lock_timeout = '5s';

-- V183__the_morning_check.sql
--
-- Il controllo del mattino della settimana adattiva (fase C, docs/lavoro/SETTIMANA-ADATTIVA.md §5; Luca, 29/10: «Fai B e C»).
-- Alla prima apertura della home del giorno Java guarda le sedute di oggi con le zone allenate ieri e l'altro ieri e la
-- condizione (WeekAdaptation), e se c'è qualcosa da cambiare la home mostra una carta con il perché e «Approva» o «Lascia
-- com'è». Una riga per atleta e giorno: cosa è stato proposto (l'impronta dei fatti e dei passi), il perché come l'ha scritto
-- il modello - una volta al giorno al più - o la frase fissa di Java, e com'è finita.
--
-- fingerprint: i passi proposti e i fatti che li hanno decisi, in breve. «Approva» applica solo se ricalcolando esce la
-- stessa: una giornata cambiata nel frattempo (un allenamento arrivato, un check-up) si rimostra com'è adesso.
-- why: il paragrafo del perché, già passato dai controlli di ogni risposta del modello e reso in HTML sicuro.
-- state: PROPOSED finché l'atleta non sceglie; APPROVED con «Approva», KEPT con «Lascia com'è».
--
-- CHI CANCELLA, E QUANDO: serve 30 giorni («la settimana scorsa ti avevo proposto…», §5.2), e dopo la cancella il lavoro
-- notturno (NightlyJobs.purgeOldMorningChecks, a fette). Se ne va con l'account (ON DELETE CASCADE) e con «ricomincia da
-- capo» (AccountResetRepository): è il racconto di giornate che con il reset non esistono più.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella nuova, vuota.

CREATE TABLE week_adaptations (
    user_id     uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    day         date NOT NULL,
    fingerprint varchar(16) NOT NULL,
    why         text NOT NULL,
    state       varchar(10) NOT NULL CHECK (state IN ('PROPOSED', 'APPROVED', 'KEPT')),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, day)
);

-- La pulizia notturna cerca per giorno, di tutti gli atleti.
CREATE INDEX idx_week_adaptations_day ON week_adaptations (day);

CREATE TRIGGER trg_week_adaptations_updated_at BEFORE UPDATE ON week_adaptations
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
