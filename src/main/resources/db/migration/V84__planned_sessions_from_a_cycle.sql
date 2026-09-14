-- V84__planned_sessions_from_a_cycle.sql
--
-- Da quale blocco di preparazione viene una seduta pianificata, quando viene da uno.
--
-- CHIESTO COSI': "manca un comando per salvare e caricare il piano di allenamento".
--
-- QUESTA COLONNA ESISTE PER POTER PREMERE DUE VOLTE. Senza, salvare il programma una seconda volta -
-- dopo aver premuto "troppo", o dopo aver spostato la gara - aggiungerebbe sessanta sedute accanto
-- alle sessanta di prima, e l'atleta si troverebbe l'agenda doppia senza un modo di capire quali
-- righe fossero quelle vecchie. Con l'origine scritta sulla riga, salvare di nuovo vuol dire
-- sostituire: si tolgono quelle di questo blocco che non sono ancora passate, e si riscrivono.
--
-- NULLA PER TUTTE LE ALTRE, che sono la maggioranza: una seduta scritta a mano o accettata dalla
-- proposta del coach non viene da nessun blocco, e non deve sparire quando un blocco si riscrive.
-- E' la ragione per cui questa e' una colonna e non un flag: "viene da un programma" non basta,
-- serve sapere da QUALE.
--
-- ON DELETE SET NULL e non CASCADE: chiudere un blocco di preparazione non puo' cancellare
-- dall'agenda le sedute che l'atleta ha gia' davanti. Restano, e smettono solo di essere
-- riconducibili al blocco - che e' esattamente cio' che vuol dire "il programma e' finito".
--
-- ADDITIVA. Una colonna nullable: ogni riga esistente resta valida e si comporta come prima.
--
-- NIENTE DATI PERSONALI QUI DENTRO.

ALTER TABLE planned_sessions
    ADD COLUMN macro_cycle_id UUID REFERENCES macro_cycles(id) ON DELETE SET NULL;

-- Letto in un modo solo: "le sedute di questo blocco da oggi in avanti", quando si risalva.
CREATE INDEX idx_planned_sessions_cycle ON planned_sessions (macro_cycle_id, planned_on)
    WHERE macro_cycle_id IS NOT NULL;

COMMENT ON COLUMN planned_sessions.macro_cycle_id IS
    'Il blocco di preparazione da cui questa seduta e'' stata scritta, se viene da uno. Esiste per '
    'poter risalvare un programma senza raddoppiare l''agenda.';
