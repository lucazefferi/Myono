-- V78__athlete_event_sport.sql
--
-- Di quale disciplina e' la data segnata.
--
-- CHIESTO COSI': "aggiungi un menu solo per gara test e rientro per selezionare la disciplina cosi'
-- che appaia l'icona (stesso colore della stella) nella settimana rapida".
--
-- Serve a una cosa sola e la fa bene: guardando la striscia si vede che domenica c'e' una gara DI
-- CORSA, non solo che c'e' una gara. Il titolo lo direbbe - "10k Manesseno" - ma il titolo non sta
-- in una colonna da cinquanta pixel, e una sagoma si'.
--
-- NULLABILE, e non e' pigrizia. Tre tipi su cinque hanno una disciplina - una gara, un test, un
-- rientro sono sempre di qualcosa - e due no: un intervento chirurgico non e' di una disciplina, e
-- "altro" per definizione non si sa. Un valore obbligatorio costringerebbe a inventare una
-- disciplina per un'operazione al menisco, e quella finirebbe disegnata nella striscia.
--
-- Le righe che ci sono gia' restano a NULL: erano state scritte quando la colonna non esisteva, e
-- nessuno puo' indovinare per loro. Si correggono dal modulo, che e' esattamente la cosa che e'
-- stata aggiunta poco fa.

ALTER TABLE athlete_events ADD COLUMN sport VARCHAR(20);

COMMENT ON COLUMN athlete_events.sport IS
    'La disciplina della data segnata, dove ne ha una. Nulla per un intervento o per "altro": '
    'obbligarla vorrebbe dire inventarne una, e quella finirebbe disegnata nella striscia.';
