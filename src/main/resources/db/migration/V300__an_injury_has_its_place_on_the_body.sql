SET LOCAL lock_timeout = '5s';

-- Dove sta un infortunio sul corpo, per la sagoma della Home (23/12; docs/DECISIONI.md 2026-12-23 (10)). Luca, con «Frattura tre
-- costole dx» che la sagoma non mostrava: «Dolori e infortuni vanno sempre letti dal modello e posizionati nella parte corretta
-- della silouette». Il posto di un infortunio scritto a parole lo trovava un elenco chiuso di parole, e «costole» non c'era.
--
-- read_place, read_side: letti dal coach dal nome e dalla nota insieme alla cadenza e alla natura (InjuryCadenceReader), con la
--   stessa impronta (check_read_of); null finché non sono letti, e allora la sagoma usa le parole di prima. I valori sono quelli
--   di BodyPlace e di BodyArea.Side. Non sono body_area e body_side (V145), che dicono «nato da un dolore» e decidono le sedute.
-- Istantanea: due colonne nullabili, senza default. Gli infortuni aperti già letti si rileggono una volta, in sottofondo.
-- Chi cancella da qui: niente di nuovo. Stanno sulla riga dell'infortunio e se ne vanno con lei e con l'account; sono
-- nell'esportazione dei dati dell'atleta (to_jsonb della riga). Nessun dato personale.
ALTER TABLE athlete_injuries
    ADD COLUMN read_place varchar(16) CONSTRAINT ck_athlete_injuries_read_place CHECK (read_place IN ('HEAD', 'FACE', 'NECK',
        'SHOULDER', 'COLLARBONE', 'SHOULDER_BLADE', 'CHEST', 'STERNUM', 'RIBS', 'UPPER_BACK', 'LOWER_BACK', 'TAILBONE', 'CORE',
        'UPPER_ARM', 'BICEPS', 'TRICEPS', 'ELBOW', 'FOREARM', 'WRIST', 'HAND', 'HIP', 'GROIN', 'GLUTES', 'THIGH', 'QUADS',
        'HAMSTRINGS', 'KNEE', 'SHIN', 'CALF', 'ACHILLES', 'ANKLE_FOOT', 'FOOT', 'NOWHERE')),
    ADD COLUMN read_side varchar(5) CONSTRAINT ck_athlete_injuries_read_side CHECK (read_side IN ('LEFT', 'RIGHT', 'BOTH', 'NONE')),
    ADD CONSTRAINT ck_athlete_injuries_read_where CHECK ((read_place IS NULL) = (read_side IS NULL));
