SET LOCAL lock_timeout = '5s';

-- I lap dicono da quale fonte sono arrivati: FIT_UPLOAD, STRAVA, HEALTH_CONNECT o HEALTHKIT.
--
-- Da oggi arrivano anche dal telefono (Luca, 25/09: «I lap servono assolutamente anche con healthkit
-- e connect»), e «cancella i dati del telefono» deve toglierli anche da un allenamento che resta,
-- perché Strava l'aveva visto: senza la fonte non si sa quali lap sono del telefono. Vince sempre la
-- prima fonte arrivata (ActivityLapRepository.writeIfNone), quindi un allenamento ha i lap di una fonte
-- sola, e toglierli lascia il posto a quelli di un'altra.
--
-- Nullable, senza default e senza riscrivere la tabella: le righe scritte fra V120 e questa (poche ore,
-- solo da .FIT e Strava) restano senza fonte, e nessuna cancellazione per fonte le tocca. Quelle del
-- telefono arrivano tutte dopo.
--
-- CHI CANCELLA, E QUANDO: come in V120, vanno via con l'attività; e in più con la fonte che le ha
-- portate (ActivityService.deleteAllFromSource, deleteFromSource).
ALTER TABLE activity_laps ADD COLUMN source VARCHAR(24);
