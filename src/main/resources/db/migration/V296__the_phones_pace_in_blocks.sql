-- activities.series_phone_blocks (V296, 17/12): the phone's series of this workout was read with the rule of the blocks -
-- speed, cadence and power that come in chunks of minutes are one point per chunk, the block's own value, and no longer
-- dropped (DECISIONI 2026-12-17 (3); Luca: «Niente screen li importava automaticamente fino a ieri l'altro»).
--
-- Every row starts false: a phone's series read before today asks to be read again once, when the phone next reads that
-- workout (TelemetryQueryRepository.wantingSeries), and only then becomes true. A constant default: no table rewrite.
SET LOCAL lock_timeout = '5s';

ALTER TABLE activities ADD COLUMN series_phone_blocks BOOLEAN NOT NULL DEFAULT FALSE;
