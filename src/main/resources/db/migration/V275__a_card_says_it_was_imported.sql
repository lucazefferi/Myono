SET LOCAL lock_timeout = '5s';

-- Una scheda dice se è stata importata (06/12, Luca: «Le schede create devo mantenere oltre a suddivisione "creata da te"
-- "creata da myono" "importata" anche data e ora di creazione»; docs/DECISIONI.md 2026-12-06 (4)). training_plans.imported:
-- vera per una scheda nata da una foto letta (la palestra e i blocchi), falsa per quelle scritte a mano, copiate, salvate da
-- una seduta o scritte da Myono (che ha già la sua, myono_wrote). La data e l'ora di creazione ci sono già: created_at.
--
-- Le righe di prima nascono false: quale scheda veniva da una foto non lo teneva nessuno, quindi restano fra le schede
-- dell'atleta. Niente di personale qui.
--
-- Chi cancella da qui: nessuno a parte. È una colonna della scheda: se ne va con la scheda e con l'account. Nessun indice:
-- si legge con la libreria dell'atleta, per user_id.
ALTER TABLE training_plans
    ADD COLUMN imported BOOLEAN NOT NULL DEFAULT FALSE;
