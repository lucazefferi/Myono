SET LOCAL lock_timeout = '5s';

-- Un piano di più discipline (31/10, Luca: «Deve essere possibile creare piani multidisciplinari [...] il piano deve
-- incastrare tutti con logica»). Nessun dato personale.
--
-- Le discipline del piano con quante volte a settimana ciascuna, come testo: «RUNNING:2,STRENGTH:2,SWIMMING:1». Lo scrive
-- solo questa applicazione (MacroCycle.disciplineMix), come unavailable_days; una riga illeggibile si legge vuota, e il
-- piano torna a una disciplina. Null per ogni piano di una disciplina sola, cioè tutti quelli di prima.
--
-- Chi cancella: è una riga di macro_cycles, e va via con il piano o con l'account.
ALTER TABLE macro_cycles ADD COLUMN discipline_mix VARCHAR(160);
