-- V82__macro_cycles.sql
--
-- Il blocco di preparazione: una gara, una data, e le settimane che ci stanno in mezzo.
--
-- CHIESTO COSI': "Passare da un configuratore manuale a un generatore orientato all'obiettivo
-- trasforma Hybrx da un semplice diario a un vero e proprio motore di programmazione. Attualmente
-- l'interfaccia richiede all'utente di definire a priori chilometri, minuti e numero di sedute. Il
-- nuovo approccio inverte questo flusso: l'utente definisce la destinazione, Hybrx calcola il
-- percorso."
--
-- QUELLO CHE MANCAVA ERA PROPRIO QUESTA RIGA. L'applicazione sapeva gia' che c'e' una gara il 20
-- dicembre (athlete_events) e sapeva gia' cosa c'e' in calendario martedi' (planned_sessions), ma
-- niente teneva insieme le due cose. Senza una riga che dica "questo e' un blocco di dodici
-- settimane verso quella gara", ogni settimana e' un'isola: il coach non puo' sapere se e' presto o
-- tardi, la striscia in home non puo' dire "settimana 4 di 12", e una seduta saltata non ha un
-- contesto rispetto a cui essere rimodulata.
--
-- SOLO TRE GARE, e deliberatamente: "Maratona e Hyrox rappresentano il banco di prova perfetto per
-- l'algoritmo". La mezza sta con la maratona perche' e' la stessa aritmetica in scala ridotta.
--
-- ADDITIVA E BASTA. Nessuna colonna tolta, nessuna tabella toccata: planned_sessions,
-- plan_proposals e athlete_events continuano a funzionare esattamente come prima, e un atleta senza
-- una riga qui dentro vede l'applicazione che ha sempre visto. E' questa la condizione che rende
-- vero "sempre pronti a tornare alla versione base".
--
-- NIENTE DATI PERSONALI QUI DENTRO: e' una tabella vuota, e le righe le scrivono gli atleti.

CREATE TABLE macro_cycles (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,

    goal        VARCHAR(20) NOT NULL,

    -- La gara sul calendario, quando ce n'e' una. ON DELETE SET NULL e non CASCADE: cancellare
    -- l'evento dall'agenda non puo' portarsi via dodici settimane di preparazione senza dirlo.
    -- Resta race_on, che e' il dato da cui dipende tutto il resto.
    event_id    UUID REFERENCES athlete_events(id) ON DELETE SET NULL,

    -- Il giorno della gara e il giorno in cui il blocco e' cominciato. Le settimane del blocco si
    -- calcolano da questi due e da nient'altro: sono in Java (Periodisation), perche' una
    -- periodizzazione e' un conto e un conto deve dare lo stesso risultato due volte di fila.
    race_on     DATE NOT NULL,
    started_on  DATE NOT NULL,

    status      VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',

    -- Quanti giorni a settimana l'atleta ha davvero. "Richiesta dei giorni disponibili": e' il
    -- vincolo che decide se un piano e' scrivibile o solo desiderabile.
    days_per_week SMALLINT,

    -- Il tempo a cui si punta, in secondi. Nullable: si puo' preparare una gara per finirla.
    target_time_seconds INTEGER,

    -- "Dato cruciale, del chilometraggio massimo gestito nel mese precedente, per stabilire un punto
    -- di partenza sicuro senza impennate." E' il numero che impedisce al generatore di scrivere una
    -- prima settimana da sessanta chilometri a chi ne faceva venti.
    baseline_km_per_week NUMERIC(5,1),

    -- Il ritmo sul chilometro secco, in secondi. Per Hyrox e' il riferimento da cui si misura il
    -- decadimento dopo una stazione; per la maratona e' il punto di partenza del passo gara.
    baseline_pace_sec_per_km SMALLINT,

    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_macro_cycles_goal
        CHECK (goal IN ('MARATHON', 'HALF_MARATHON', 'HYROX')),
    CONSTRAINT chk_macro_cycles_status
        CHECK (status IN ('ACTIVE', 'FINISHED', 'ABANDONED')),
    -- La gara non puo' essere prima dell'inizio: e' l'unica combinazione che non vuol dire niente,
    -- ed e' la stessa che Periodisation rifiuta restituendo una lista vuota. Scritta anche qui
    -- perche' una regola che vive solo nel codice e' una regola che una riga scritta a mano aggira.
    CONSTRAINT chk_macro_cycles_dates CHECK (race_on >= started_on)
);

-- UN BLOCCO APERTO ALLA VOLTA, per atleta. Due preparazioni attive insieme non sono ambizione: sono
-- due risposte diverse alla domanda "cosa faccio martedi'", e l'applicazione non avrebbe modo di
-- sceglierne una. I blocchi chiusi restano quanti se ne vuole, che e' lo storico.
CREATE UNIQUE INDEX uq_macro_cycles_one_active
    ON macro_cycles (user_id) WHERE status = 'ACTIVE';

CREATE INDEX idx_macro_cycles_user_race ON macro_cycles (user_id, race_on);

COMMENT ON TABLE macro_cycles IS
    'Il blocco di preparazione verso una gara: che gara, quando, da quando. Esiste perche'' senza '
    'di lui ogni settimana e'' un''isola e nessuno puo'' dire se e'' presto o tardi.';

-- I massimali specifici di Hyrox (Squat, Sled Push, Wall Balls) NON sono qui, ed e' una scelta:
-- sono un elenco che cambia per gara e per stagione, e un elenco non si modella in colonne. Arrivano
-- con il costruttore a blocchi, che e' la struttura che sa gia' rappresentare "un movimento, un
-- carico, delle ripetizioni". Finche' non c'e', il generatore usa il passo e il chilometraggio, che
-- sono i due numeri che servono per cominciare.
