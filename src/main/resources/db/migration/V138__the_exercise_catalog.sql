SET LOCAL lock_timeout = '5s';

-- Il catalogo degli esercizi (04/10, docs/lavoro/CATALOGO-ESERCIZI.md §4): gli esercizi importati una volta da
-- free-exercise-db, piu' i nostri, con il nome in italiano e in inglese. Luca: «caricare in memoria db gli
-- esercizi», «si deve solo importare, poi non interrogare piu'».
--
-- LA SORGENTE E' UN FILE, NON QUESTA MIGRAZIONE: src/main/resources/catalogo/esercizi.json. Qui solo la tabella,
-- vuota. La riempie ExerciseCatalogLoader all'avvio, dopo Flyway e prima del traffico, con una scrittura che non
-- scrive niente quando niente e' cambiato. Cosi' un nome corretto non diventa una migrazione immutabile, e il
-- database tiene quello che serve alle chiavi esterne delle schede: l'id e i due nomi.
--
-- NESSUNA RIGA SI CANCELLA MAI: un esercizio tolto si segna retired nel file. Un id pubblicato puo' essere citato
-- da una scheda, e un rollback a un'immagine vecchia non deve ritirare gli id nuovi (per questo il caricamento non
-- ritira mai un id perche' manca dal file).
--
-- CHI CANCELLA, E QUANDO: nessuno. Il catalogo non cresce con gli atleti ma con le versioni del file, poche
-- centinaia di righe in tutto. Niente dati personali: e' lo stesso per tutti.
--
-- updated_at dice quando un nome e' stato corretto o un esercizio ritirato: il caricamento non riscrive una riga
-- uguale, quindi il trigger scatta solo per un cambiamento vero.
CREATE TABLE exercise_catalog (
    id         VARCHAR(80)  PRIMARY KEY,
    name_it    VARCHAR(120) NOT NULL,
    name_en    VARCHAR(120) NOT NULL,
    retired    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TRIGGER trg_exercise_catalog_updated_at BEFORE UPDATE ON exercise_catalog
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
