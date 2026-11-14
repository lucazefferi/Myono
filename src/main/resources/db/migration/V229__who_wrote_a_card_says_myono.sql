SET LOCAL lock_timeout = '5s';

-- V229__who_wrote_a_card_says_myono.sql
--
-- La colonna che dice «questa scheda l'ha scritta Myono» prende il nome dell'app (Luca, 14/11: «nemmeno nel database [...] né
-- colonne, né tabelle»). Era nata in V193 (macro_cycle_cards) e V220 (training_plans) con il nome che l'app aveva fino al
-- 09/11. docs/DECISIONI.md 2026-11-14 (2).
--
-- IN DUE RILASCI, NON IN UNO: Hibernate nomina la colonna in ogni lettura di una scheda, e un ALTER ... RENAME darebbe errore
-- all'istanza di prima per tutto il minuto del rilascio. Qui nasce myono_wrote, uguale a quella di prima, e un trigger le tiene
-- in pari tutte e due: l'istanza di prima scrive la vecchia, quella nuova scrive la nuova, e ognuna legge il vero. Il rilascio
-- dopo toglie il trigger e la colonna di prima (docs/lavoro/DA-FARE.md §94).
--
-- IL TRIGGER: su un INSERT vale vero se una delle due lo dice (chi non conosce una colonna la lascia al suo default, falso);
-- su un UPDATE vince la colonna che e' cambiata, e se non e' cambiata nessuna restano come sono. Poi la vecchia copia la nuova.
--
-- IL RIEMPIMENTO NON TOCCA updated_at: le due tabelle hanno il trigger di V104 e V193 che lo mette a now() a ogni UPDATE, e
-- l'elenco delle schede si ordina per updated_at a parità di posizione (e i nomi usati di recente pure). Senza spegnerlo,
-- ogni scheda scritta da Myono avrebbe avuto l'istante del rilascio, e sarebbe salita sopra le altre (revisione del 14/11).
-- Si spegne solo per le due UPDATE, nella stessa transazione.
--
-- QUANTO PESA: una colonna con un default costante non riscrive la tabella; l'UPDATE tocca solo le schede scritte da Myono,
-- poche per atleta. CHI CANCELLA: una colonna di training_plans e di macro_cycle_cards, va via con la scheda (ON DELETE
-- CASCADE). NESSUN DATO PERSONALE.
ALTER TABLE training_plans ADD COLUMN myono_wrote BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE macro_cycle_cards ADD COLUMN myono_wrote BOOLEAN NOT NULL DEFAULT FALSE;

-- riempimento: da qui
ALTER TABLE training_plans DISABLE TRIGGER trg_training_plans_updated_at;
ALTER TABLE macro_cycle_cards DISABLE TRIGGER trg_macro_cycle_cards_updated_at;
UPDATE training_plans SET myono_wrote = TRUE WHERE hybrx_wrote AND NOT myono_wrote;
UPDATE macro_cycle_cards SET myono_wrote = TRUE WHERE hybrx_wrote AND NOT myono_wrote;
ALTER TABLE training_plans ENABLE TRIGGER trg_training_plans_updated_at;
ALTER TABLE macro_cycle_cards ENABLE TRIGGER trg_macro_cycle_cards_updated_at;
-- riempimento: fino a qui

CREATE FUNCTION keep_who_wrote_in_step() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        NEW.myono_wrote := NEW.myono_wrote OR NEW.hybrx_wrote;
    ELSIF NEW.myono_wrote IS NOT DISTINCT FROM OLD.myono_wrote
          AND NEW.hybrx_wrote IS DISTINCT FROM OLD.hybrx_wrote THEN
        NEW.myono_wrote := NEW.hybrx_wrote;
    END IF;
    NEW.hybrx_wrote := NEW.myono_wrote;
    RETURN NEW;
END;
$$;

CREATE TRIGGER training_plans_who_wrote BEFORE INSERT OR UPDATE ON training_plans
    FOR EACH ROW EXECUTE FUNCTION keep_who_wrote_in_step();

CREATE TRIGGER macro_cycle_cards_who_wrote BEFORE INSERT OR UPDATE ON macro_cycle_cards
    FOR EACH ROW EXECUTE FUNCTION keep_who_wrote_in_step();
