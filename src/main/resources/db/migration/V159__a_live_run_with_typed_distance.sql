SET LOCAL lock_timeout = '5s';

-- V159__a_live_run_with_typed_distance.sql
--
-- I km del tapis roulant scritti a mano (lotto 1b dei moduli in esecuzione, Luca 10/10): una corsa dal vivo senza GPS - un
-- tapis roulant, i rulli, la cyclette, al chiuso - misura solo il tempo, e nel riepilogo l'atleta puo' scrivere i km che
-- legge sulla macchina. docs/prodotto/ALLENAMENTI-IN-ESECUZIONE.md, docs/DECISIONI.md 2026-10-10 (13).
--
-- workout_sessions.distance_typed: vero quando distance_m l'ha scritta l'atleta e non l'ha misurata il GPS. V158 aveva
-- tolto la colonna del modo di misurare (tracked) perche' coincideva con distance_m IS NOT NULL; con i km a mano non
-- coincide piu'. Serve alla seduta salvata, che dice come e' stata misurata («Km scritti a mano»), e ai record, dove i km
-- scritti a mano sono «scritto a mano» e non «rilevato» finche' un orologio non porta i suoi (Luca: «Sì, come scritto a
-- mano»; ActivityQueryRepository.records lo legge dalla seduta dietro all'allenamento, cosi' non c'e' una copia da tenere
-- allineata quando l'orologio si unisce).
--
-- Un booleano con il suo default: su PostgreSQL l'aggiunta tocca solo il catalogo, la tabella non si riscrive. Le righe
-- di prima sono tutte false, ed e' vero: prima i km a mano non c'erano.
--
-- CHI CANCELLA, E QUANDO: come la seduta, con l'account, il reset (ON DELETE CASCADE, V12) o la sua X.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna vuota e un vincolo.

ALTER TABLE workout_sessions ADD COLUMN distance_typed BOOLEAN NOT NULL DEFAULT false;

-- Km scritti a mano vuol dire che ci sono dei km, e solo su una corsa dal vivo.
ALTER TABLE workout_sessions ADD CONSTRAINT chk_workout_sessions_typed
    CHECK (NOT distance_typed OR (distance_m IS NOT NULL AND moving_s IS NOT NULL));

-- I record chiedono, per ogni corsa con una distanza, se dietro c'e' una seduta con i km a mano (ActivityQueryRepository
-- .records): senza un indice era una lettura di tutte le sedute dell'atleta per ogni corsa. Solo le righe vere, che sono
-- poche, e la domanda diventa una lettura dell'indice (scan del lotto 1b, architetto). Sulla tabella di oggi, vuoto.
CREATE INDEX idx_workout_sessions_typed ON workout_sessions (user_id, distance_m) WHERE distance_typed;
