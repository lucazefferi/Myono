-- Il percorso caldo del ledger AI: un indice per il conteggio globale, e la strada per la retention.
--
-- Ogni funzione AI a pagamento, prima di partire, chiede al ledger quante chiamate ha gia' fatto
-- l'intera piattaforma nelle ultime 24 ore (AiCallRepository.countCappedAcrossAllUsers). Quella
-- query filtra su created_at e NON su user_id:
--
--     WHERE created_at > :since AND feature NOT LIKE 'embed:%'
--
-- L'unico indice esistente era idx_ai_calls_user (user_id, created_at): ottimo per i conteggi del
-- singolo atleta, inutile per questo, perche' la sua prima colonna non compare nel filtro. Postgres
-- doveva quindi scorrere l'intera tabella a ogni chiamata AI - un costo che cresce con lo storico e
-- proprio mentre cresce la base utenti.
--
-- (created_at, feature) e non il solo created_at: cosi' anche la colonna filtrata sta nell'indice e
-- il conteggio puo' essere servito senza toccare la tabella. La finestra e' di 24 ore, quindi
-- l'intervallo letto resta piccolo qualunque sia la dimensione dello storico.
CREATE INDEX IF NOT EXISTS idx_ai_calls_created_feature
    ON ai_calls (created_at, feature);

-- La retention vera e' un job applicativo (NightlyJobs.purgeOldAiCalls): sta li' e non in una
-- policy del database perche' la finestra e' una decisione di prodotto - quanto storico serve per
-- rispondere "quante chiamate ho fatto" - e perche' un DELETE applicativo e' visibile nei log e
-- nelle metriche come tutto il resto. Questa migrazione gli prepara il terreno cancellando subito
-- quello che sarebbe comunque fuori finestra: su un database gia' in esercizio la prima esecuzione
-- del job troverebbe altrimenti mesi di righe da rimuovere in una sola transazione.
--
-- 90 giorni: i cap sono giornalieri e la finestra piu' lunga che qualcosa consulti e' di 24 ore, per
-- cui tre mesi sono gia' molto piu' di quanto serva a rispondere a una contestazione.
DELETE FROM ai_calls WHERE created_at < now() - INTERVAL '90 days';
