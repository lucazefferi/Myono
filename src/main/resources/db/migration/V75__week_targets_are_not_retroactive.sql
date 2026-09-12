-- V75__week_targets_are_not_retroactive.sql
--
-- I bersagli settimanali con cui una settimana e' stata pianificata, tenuti da parte quando
-- cambiano.
--
-- IL DIFETTO. "Oggi ho cambiato i miei obiettivi durante la pianificazione della settimana prossima,
-- aumentando a 3 sedute di camminata, e lui lo ha applicato anche alla settimana passata seppure
-- quella era pianificata con due camminate. Le modifiche agli obiettivi non devono essere
-- retroattive."
--
-- user_disciplines tiene un solo valore per disciplina - quello di adesso - e la settimana in corso
-- ci veniva giudicata contro. Alzare la camminata da 2 a 3 faceva diventare "manca 1 camminata" un
-- "mancano 2 camminate" su una settimana gia' quasi finita, che l'atleta aveva pianificato con due.
--
-- PERCHE' UNA RIGA SOLO QUANDO CAMBIA, e non uno scatto di ogni settimana. Lo scatto si scrive nel
-- momento del cambio e contiene i valori di PRIMA: se per una settimana non c'e' nessuna riga, vuol
-- dire che in quella settimana nessuno ha toccato niente, e i valori in vigore sono quelli correnti.
-- Nessuna riga per chi non cambia mai i suoi obiettivi, che sono quasi tutti.
--
-- E solo la settimana in corso: il primo cambio della settimana scrive, i successivi trovano la riga
-- gia' li' e non la toccano. I bersagli in vigore per una settimana sono quelli del suo lunedi', non
-- quelli dell'ultima volta che si e' cambiato idea dentro di essa.
--
-- Le settimane passate non si giudicano contro un bersaglio da nessuna parte - il grafico del volume
-- mostra quantita' assolute - quindi qui ci finisce al massimo una riga per disciplina a settimana,
-- e solo nelle settimane in cui qualcosa e' cambiato.

CREATE TABLE week_targets (
    user_id         UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    week_monday     DATE        NOT NULL,
    discipline      VARCHAR(30) NOT NULL,

    -- Gli stessi due di user_disciplines, con gli stessi tipi: uno dei due, o tutti e due, o
    -- nessuno - "corro" senza un numero e' una cosa che si puo' dire.
    weekly_km       NUMERIC(6,2),
    weekly_sessions SMALLINT,

    PRIMARY KEY (user_id, week_monday, discipline)
);

COMMENT ON TABLE week_targets IS
    'I bersagli in vigore all''inizio di una settimana, scritti solo quando l''atleta li cambia '
    'mentre quella settimana e'' in corso. Nessuna riga = nessun cambio = valgono quelli correnti.';
