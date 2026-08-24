-- L'idratazione esce dal monitor nutrizionale, e con lei le sue due colonne.
--
-- "Rimuovi idratazione da monitor nutrizionale", e poi, chiedendo la pulizia: "elimina tabelle non
-- necessarie, colonne non necessarie". La barra era l'unica delle quattro che misurava una cosa che
-- l'applicazione non puo' vedere - chilocalorie, carboidrati, proteine e grassi arrivano da una
-- fotografia o da quello che l'atleta scrive, i millilitri d'acqua da nessuno dei due, perche'
-- nessuno fotografa un bicchiere d'acqua. Restava a zero quasi sempre e faceva sembrare rotte anche
-- le altre tre.
--
-- Tolta la barra, sono cadute in fila la casella per impostarne il bersaglio (un bersaglio che non
-- compare da nessuna parte e' peggio di nessun bersaglio), il calcolo derivato dal peso, la riga
-- nello storico e il campo che la stima chiedeva al modello. Queste due colonne erano l'ultima cosa
-- rimasta, scritta da nessuno e letta da nessuno.
--
-- E' una migrazione DISTRUTTIVA e va detto: i millilitri gia' registrati non sono recuperabili. Sono
-- stati tenuti apposta finche' l'istruzione riguardava solo la schermata; adesso la pulizia e' stata
-- chiesta, e una colonna che nessun codice nomina piu' e' un campo che il prossimo schema deve
-- spiegare a chi lo legge.

ALTER TABLE nutrition_entries DROP COLUMN IF EXISTS water_ml;
ALTER TABLE users DROP COLUMN IF EXISTS target_water_ml;
