SET LOCAL lock_timeout = '5s';

-- Gli appunti dell'atleta su una voce delle analisi (26/10, Luca, nel foglio «Modifica la voce»: «Aggiungi box testuale
-- qua per inserire considerazioni e appunti»). Testo dell'atleta, come le note di un allenamento: si scrive e si cancella
-- da «Modifica», se ne va con la voce, con il ritiro del consenso alle analisi e con l'account (la riga di lab_reports,
-- per cascata). Non va al coach. Nullo, nessun appunto.
ALTER TABLE lab_reports ADD COLUMN notes VARCHAR(2000);
