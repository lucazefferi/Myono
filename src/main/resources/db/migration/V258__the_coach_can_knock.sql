SET LOCAL lock_timeout = '5s';

-- Le notifiche dei messaggi del coach sul telefono (docs/DECISIONI.md 2026-11-27 (9)). Davide e Luca, 27/11: le notifiche push
-- per i messaggi in chat del coach, in tempo reale, con il testo del messaggio e «Myono» come titolo. Il server le manda ad
-- Apple (APNs) per l'iPhone e a Google (Firebase Cloud Messaging) per Android, solo in uscita.
--
-- UNA RIGA PER TELEFONO: il codice che Apple o Google danno all'app (token), unico in tutta la tabella. Se sullo stesso
-- telefono entra un altro atleta, la riga passa a lui (PushDeviceRepository.register, ON CONFLICT): un atleta non riceve
-- mai i messaggi di un altro. Al piu' cinque telefoni per atleta.
--
-- CHI CANCELLA, E QUANDO: lo spegnimento dell'interruttore e il cambio della password (tutte le righe dell'atleta), l'uscita
-- (la riga di quel telefono),
-- una risposta di Apple o Google che dice il codice non piu' valido, il lavoro notturno dopo sessanta giorni senza
-- un'apertura dell'app (NightlyJobs, a fette), e l'account (CASCADE). «Ricomincia da capo» no: e' un collegamento del
-- telefono, non un dato dell'allenamento, come la sessione.
--
-- IL CODICE AL PIU' 1024 CARATTERI (PushPlatform.TOKEN_MOST): sotto ai circa 2700 byte di una voce dell'indice unico.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella vuota e una colonna uguale per tutti.

CREATE TABLE push_devices (
    id           UUID PRIMARY KEY,
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    platform     VARCHAR(8) NOT NULL,
    token        VARCHAR(1024) NOT NULL,
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT push_devices_token_unique UNIQUE (token),
    CONSTRAINT chk_push_devices_platform CHECK (platform IN ('APNS', 'FCM')),
    CONSTRAINT chk_push_devices_token CHECK (length(token) BETWEEN 32 AND 1024)
);

-- I telefoni di un atleta, a ogni messaggio del coach.
CREATE INDEX idx_push_devices_user ON push_devices (user_id);
-- La pulizia della notte cerca per data.
CREATE INDEX idx_push_devices_last_seen ON push_devices (last_seen_at);

-- Ogni riga dice quando e' cambiata, con il trigger di tutte (V104, EveryTableSaysWhenTest).
CREATE TRIGGER trg_push_devices_updated_at BEFORE UPDATE ON push_devices
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- L'interruttore «Notifiche di Myono» di «I tuoi consensi»: acceso per tutti (Davide, 27/11: «interruttore acceso di
-- default»). Le notifiche partono solo verso un telefono registrato, e il telefono si registra solo dopo il permesso di
-- iOS o di Android, chiesto all'atleta alla prima apertura dell'app: quel permesso e' il momento della scelta, e
-- l'interruttore la toglie.
-- Una colonna con un default costante su una tabella piena: nessuna riscrittura in PostgreSQL 11 e dopo.
ALTER TABLE users ADD COLUMN coach_push BOOLEAN NOT NULL DEFAULT TRUE;
