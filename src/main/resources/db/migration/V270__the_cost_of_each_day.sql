SET LOCAL lock_timeout = '5s';

-- La spesa del modello di ogni giorno, accanto a quanti erano gli utenti Pro (01/12, Davide: «una pagina che vediamo solo noi
-- admin che mostra i costi registrati nei mesi passati [...] così vediamo come vanno le spese in relazione al numero di
-- utenti»; docs/DECISIONI.md 2026-12-01 (15)).
--
-- Perché una tabella: il registro delle chiamate (ai_calls) si tiene 90 giorni (NightlyJobs.purgeOldAiCalls), e quanti
-- erano i Pro in un giorno passato non lo dice nessuna tabella. Una riga per giorno di Roma, scritta di notte da
-- AiCostDays.snapshot prima della pulizia del registro: i dollari con i prezzi di AiSpendMeter, i token sommati, e i Pro di
-- quel momento. I giorni già nel registro quando la tabella è nata si riempiono senza i Pro (pro_users nullo: non si sa).
--
-- Nessun dato personale: niente id, niente email, solo somme di tutta l'app.
-- Chi cancella da qui: nessuno, di proposito. È la storia della spesa, una riga al giorno (365 l'anno), ed è quello che la
-- pagina «Costi» esiste per mostrare.
CREATE TABLE ai_cost_days (
    day           date PRIMARY KEY,
    dollars       numeric(14, 6) NOT NULL,
    calls         integer NOT NULL,
    input_tokens  bigint NOT NULL,
    cached_tokens bigint NOT NULL,
    output_tokens bigint NOT NULL,
    pro_users     integer,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER trg_ai_cost_days_updated_at BEFORE UPDATE ON ai_cost_days
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
