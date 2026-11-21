SET LOCAL lock_timeout = '5s';

-- Il segno «già nella giornata del telefono» (V243) se ne va il giorno dopo (Davide, 21/11, «Calorie attive sballate»: con la
-- somma di giornata e allenamenti Myono diceva 1381 attive e Garmin 808). Le attive di oggi tornano la più alta fra la giornata
-- del telefono e gli allenamenti arrivati da lui, e il segno non serve a niente: nessuna build lo mandava ancora, la colonna è
-- vuota. Nessun dato personale.
ALTER TABLE activity_sources DROP COLUMN IF EXISTS in_phone_day;
