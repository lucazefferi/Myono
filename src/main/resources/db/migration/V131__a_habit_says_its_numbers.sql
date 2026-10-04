SET LOCAL lock_timeout = '5s';

-- Un'abitudine porta i numeri che la reggono (Luca, 03/10: «così il modello e l'atleta vedono quanto è forte e
-- quanto è fresco»): «7 sedute di forza saltate su 12 in agenda, ultime 4 settimane» accanto a «tende a saltare
-- circa una seduta di forza su tre».
--
-- Una colonna sua, e non la frase, perché i numeri cambiano quasi ogni notte e la frase no: la frase è il fatto,
-- a fasce («circa una su tre»), e l'impronta della cache delle carte della home guarda quella. Il dettaglio lo
-- scrive la notte insieme alla frase, nella lingua dell'atleta, da un catalogo (habit.detail.* nei bundle); si
-- legge nel prompt, fra parentesi dopo la frase, e nella pagina «Osservazioni AI» sotto la riga. Vuota per le
-- note dell'atleta e per i riassunti, che non sono conti.

ALTER TABLE ai_memory ADD COLUMN habit_detail varchar(160);
