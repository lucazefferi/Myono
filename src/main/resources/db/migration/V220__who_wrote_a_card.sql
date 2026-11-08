SET LOCAL lock_timeout = '5s';

-- Chi ha scritto una scheda (Luca, 08/11, su «Scegli la scheda»: «metti una separazione tra le schede create dall'utente e
-- le schede create da Hybrx»). docs/DECISIONI.md 2026-11-08 (6).
--
-- hybrx_wrote: vero per una scheda nata da una bozza di Hybrx (l'ingresso, un piano, il test di forza, la chat, la creazione
-- guidata «Me la scrive Hybrx»). Le schede di oggi si segnano da quello che dice gia' che le ha scritte Hybrx: il perche'
-- (summary, che solo Hybrx scrive, V85), la scheda del test di forza (V211), le schede che Hybrx ha scritto per un piano
-- (macro_cycle_cards.hybrx_wrote, V193). Una scheda di Hybrx scritta dalla chat senza il perche', prima di oggi, resta fra
-- quelle dell'atleta: non c'e' un segno da cui leggerla.
--
-- Istantanea: una colonna con un default costante non riscrive la tabella; l'UPDATE tocca le schede scritte da Hybrx, poche
-- per atleta. Chi cancella: una colonna di training_plans, va via con la scheda. Nessun dato personale.
ALTER TABLE training_plans ADD COLUMN hybrx_wrote BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE training_plans SET hybrx_wrote = TRUE
 WHERE summary IS NOT NULL
    OR strength_test
    OR id IN (SELECT plan_id FROM macro_cycle_cards WHERE hybrx_wrote);
