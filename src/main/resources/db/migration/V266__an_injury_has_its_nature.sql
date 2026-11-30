SET LOCAL lock_timeout = '5s';

-- Che cosa è un infortunio, per quanto limita gli allenamenti (30/11, DA-FARE §115 C; docs/DECISIONI.md 2026-11-30 (7)). Roberto,
-- trainer della prova: «se le dici ho questo o quello ti continua a dire stai attento qui, stai attento là». Un infortunio
-- limitava finché l'atleta non lo segnava guarito; ora per i giorni della sua natura (InjuryNature: da 7 per una contrattura a
-- 90 per un crociato operato o una questione neurologica), poi diventa «da allenare con attenzione».
--
-- nature: letta dal coach dal nome e dalla nota insieme alla cadenza (InjuryCadenceReader), con la stessa impronta
--   (check_read_of); null finché non è letta, e allora vale la più prudente. Istantanea: una colonna nullabile, senza default.
-- Chi cancella da qui: niente di nuovo. Sta sulla riga dell'infortunio e se ne va con lei e con l'account; è nell'esportazione
-- dei dati dell'atleta (to_jsonb della riga). Nessun dato personale.
ALTER TABLE athlete_injuries
    ADD COLUMN nature varchar(32) CONSTRAINT ck_athlete_injuries_nature CHECK (nature IN ('CONTRACTURE', 'MILD_SPRAIN',
        'MUSCLE_TEAR', 'TENDINOPATHY', 'SEVERE_SPRAIN', 'SIMPLE_FRACTURE', 'DISLOCATION', 'MENISCUS_SURGERY',
        'COMPLEX_FRACTURE', 'OTHER_SURGERY', 'ACL_SURGERY', 'NEUROLOGICAL_OR_OTHER'));
