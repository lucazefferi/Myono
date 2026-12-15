SET LOCAL lock_timeout = '5s';

-- Le note danno del tu (docs/DECISIONI.md 2026-12-15 (11) e (12)). Dal 15/12 il modello le scrive al tu; quelle gia' scritte
-- in terza persona si riscrivono una volta, una chiamata per atleta (NotesSpeakToYou): questo segno dice chi e' gia' fatto.
-- Vuoto per tutti, quindi la prima volta il lavoro passa da ogni atleta con almeno una nota aperta.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: aggiunge una colonna vuota.

ALTER TABLE users ADD COLUMN notes_to_you_at TIMESTAMPTZ;
