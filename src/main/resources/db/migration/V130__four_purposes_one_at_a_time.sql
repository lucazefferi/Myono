SET LOCAL lock_timeout = '5s';

-- QUATTRO SCOPI, UNO PER VOLTA (Luca, 03/10, il giorno stesso di V128).
--
-- «Per cosa è, anche più di uno, deve aprire un menu a tendina dove poter selezionare una sola opzione
-- [...] migliorare in una disciplina e migliorare in uno sport sono la stessa cosa, lasciare solo
-- migliorare in uno sport. Dopodiché deve rimanere gara, rientro da un infortunio, rientro a
-- un'attività e basta.»
--
-- Restano RACE, INJURY_RETURN, ACTIVITY_RETURN e IMPROVE_SPORT. Le righe scritte nelle ore fra V128 e
-- questa migrazione si riscrivono:
--
--   * IMPROVE_DISCIPLINE diventa IMPROVE_SPORT: e' la stessa cosa, e la disciplina resta nella sua
--     colonna (discipline), che adesso vale per «Migliorare in uno sport».
--   * GENERAL si toglie. Un piano che aveva solo quello diventa ACTIVITY_RETURN, il piu' vicino dei
--     quattro: allenarsi con continuita', senza una gara e senza un infortunio.
--
-- La colonna resta un elenco: il modulo ne manda uno, ma «collegali» fra due piani li unisce, e un
-- piano fuso porta gli scopi di tutti e due. L'ordine e' quello dell'enum (PlanPurpose).

UPDATE macro_cycles
   SET purposes = COALESCE(NULLIF(array_to_string(ARRAY(
           SELECT kept.name
             FROM unnest(ARRAY['RACE', 'INJURY_RETURN', 'ACTIVITY_RETURN', 'IMPROVE_SPORT'])
                  WITH ORDINALITY AS kept(name, place)
            WHERE kept.name = ANY (string_to_array(replace(purposes, 'IMPROVE_DISCIPLINE', 'IMPROVE_SPORT'), ','))
            ORDER BY kept.place), ','), ''), 'ACTIVITY_RETURN')
 WHERE purposes ~ '(GENERAL|IMPROVE_DISCIPLINE)';

ALTER TABLE macro_cycles DROP CONSTRAINT chk_macro_cycles_purposes;
ALTER TABLE macro_cycles ADD CONSTRAINT chk_macro_cycles_purposes CHECK (purposes ~
    '^(RACE|INJURY_RETURN|ACTIVITY_RETURN|IMPROVE_SPORT)(,(RACE|INJURY_RETURN|ACTIVITY_RETURN|IMPROVE_SPORT))*$');
