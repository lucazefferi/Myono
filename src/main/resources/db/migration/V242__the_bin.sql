SET LOCAL lock_timeout = '5s';

-- Il Cestino (Davide, 20/11: «per sbaglio ho cancellato una seduta e ho perso tonnellaggio e serie eseguite», poi «una voce a
-- parte nel menu laterale, chiamarla cestino, in cui si memorizza tutto ciò che è stato eliminato negli ultimi 30 giorni»).
-- Prima di eliminare un allenamento, un pasto, una scheda o il piano alimentare, Myono ne copia qui le righe com'erano, con le
-- righe figlie (le serie, gli esercizi, le osservazioni delle fonti), e poi lo elimina come prima: le query di storico,
-- settimana, record e calorie restano tutte come sono, e niente le deve filtrare.
--
-- CHI CANCELLA DA QUI, E QUANDO: la pulizia della notte, trenta giorni dopo l'eliminazione (TrashService.purgeAtNight, a
-- fette con SlicedPurge); l'atleta prima, con «Svuota il cestino»; il ripristino, che toglie la riga; il consenso del
-- telefono ritirato, che toglie le copie con righe del telefono; e l'account cancellato, con il CASCADE. Non ci passano i
-- dati cancellati ritirando un consenso, né l'account: vanno via subito.
-- Nessun dato personale in questa migrazione.
CREATE TABLE trash_items (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind        VARCHAR(16) NOT NULL,
    -- Il nome e la riga piccola com'erano all'eliminazione: la pagina non apre la copia per scriverli.
    title       VARCHAR(120) NOT NULL,
    summary     VARCHAR(160),
    -- Quando era la cosa (l'inizio dell'allenamento, l'ora del pasto), per la riga; null per una scheda o un piano.
    happened_at TIMESTAMPTZ,
    deleted_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Le righe com'erano, tabella per tabella, e i collegamenti da rimettere (TrashService).
    payload     JSONB NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_trash_items_kind CHECK (kind IN ('WORKOUT', 'MEAL', 'CARD', 'DIET_PLAN'))
);

CREATE INDEX idx_trash_items_user_deleted ON trash_items (user_id, deleted_at DESC);
CREATE INDEX idx_trash_items_deleted ON trash_items (deleted_at);

CREATE TRIGGER trg_trash_items_updated_at BEFORE UPDATE ON trash_items
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
