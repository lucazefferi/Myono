SET LOCAL lock_timeout = '5s';

-- Un piano ricorda come sono state chieste le sue schede di palestra (01/01, docs/DECISIONI.md, «Ogni 12 settimane schede nuove»):
-- a cosa serve la palestra, quanto dura una seduta, la divisione, il posto e i gruppi muscolari. Finite le settimane, il piano
-- nuovo riparte da qui senza rifare le domande. La forma la scrive e la legge GymBrief; niente parole dell'atleta.
--
-- Vuota per i piani di prima: lì sceglie Myono. Va via con il piano e con l'account. Una colonna vuota non riscrive la tabella.

ALTER TABLE macro_cycles ADD COLUMN gym_asked VARCHAR(400);
