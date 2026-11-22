SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '10min';

-- L'ultimo accesso riempito da V247 per gli account di prima contava anche le chiamate al modello che l'app fa da sola, senza
-- che l'atleta ci sia: la chiusura della giornata alle 20:00 (DayBookends, corsia «service:»), le letture della notte, gli
-- embedding e i secondi controlli. Luca, 22/11, sulla pagina «Utenti»: «Due persone entrambe alle 20:03? Verifica sia
-- corretto o un errore» - era un errore, l'ora era quella del messaggio della sera.
-- Si ricalcola, solo per le righe scritte da V247 (prima della sua installazione: quelle scritte dopo sono accessi veri), da
-- quello che l'atleta ha fatto stando nell'app: le aperture, il rientro con «ricordami», e le chiamate che non sono
-- «service:», «embed:», «check:» o «notes:». Senza nessuna di queste resta vuota: «Nessun accesso registrato». Nessun dato
-- personale.

UPDATE users u
   SET last_seen_at = (
       SELECT GREATEST(
                  (SELECT max(GREATEST(o.created_at, o.updated_at)) FROM app_opens o WHERE o.user_id = u.id),
                  (SELECT max(p.last_used) AT TIME ZONE 'UTC' FROM persistent_logins p
                    WHERE lower(p.username) = lower(u.email)),
                  (SELECT max(c.created_at) FROM ai_calls c
                    WHERE c.user_id = u.id
                      AND c.feature NOT LIKE 'service:%' AND c.feature NOT LIKE 'embed:%'
                      AND c.feature NOT LIKE 'check:%' AND c.feature NOT LIKE 'notes:%')))
 WHERE u.last_seen_at IS NOT NULL
   AND u.last_seen_at < (SELECT max(h.installed_on) FROM flyway_schema_history h WHERE h.version = '247');
