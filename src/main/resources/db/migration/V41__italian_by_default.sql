-- Italian is the default language of the application, so it is the default of the column too.
--
-- The application never relies on this: JPA writes preferred_language on every insert, from
-- SupportedLanguage.DEFAULT, so a new account already arrives as 'it'. What this fixes is the other
-- writer - a row inserted by hand in psql, by a fixture or by a support script - which would otherwise
-- get 'en' from V2 and produce an account whose language disagrees with the one the interface offers.
--
-- Existing rows are left exactly as they are. Somebody who chose English chose it.
ALTER TABLE users
    ALTER COLUMN preferred_language SET DEFAULT 'it';
