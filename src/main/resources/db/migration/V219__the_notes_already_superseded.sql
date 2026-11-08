SET LOCAL lock_timeout = '5s';

-- Le note già superate da altre, riunite una volta sola, di notte (Luca, 07/11: «tiene a memoria delle note vecchissime
-- e superate da altre note», e «le note chiuderle di notte»). docs/DECISIONI.md 2026-11-08 (1).
--
-- notes_tidied_at: quando le note dell'atleta sono state riordinate (NotesSaidTwice, alle 03:40); null, sono ancora da
-- riordinare. Gli account di oggi partono da null: il riordino li guarda una volta. Quelli nuovi nascono con now(), il
-- default messo dopo l'aggiunta: le loro note si riuniscono già quando le scrivono, e non c'è niente di vecchio da
-- riordinare. Il 22/10 lo stesso segno stava in una tabella sua (V170, tolta in V173): una colonna non chiede niente al
-- reset, all'export e alla cancellazione dell'account.
--
-- Istantanea: una colonna nullabile senza default non riscrive la tabella, e il default messo dopo vale solo per le righe
-- nuove. Chi cancella: una colonna di users, va via con l'account; il reset dei dati la lascia, e le note che il reset
-- cancella non tornano a farsi riordinare. Nessun dato personale.
ALTER TABLE users ADD COLUMN notes_tidied_at TIMESTAMPTZ;
ALTER TABLE users ALTER COLUMN notes_tidied_at SET DEFAULT now();
