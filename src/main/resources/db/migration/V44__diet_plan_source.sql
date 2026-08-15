-- V44__diet_plan_source.sql
-- Where the eating plan came from.
--
-- There are two ways one arrives now: Koræi writes it from the athlete's figures, or the athlete
-- photographs the sheet a nutritionist gave them and it is transcribed. The athlete has to be able
-- to tell those apart at a glance, and not as a nicety - the disclaimer under a plan this
-- application invented is not the disclaimer under a plan a professional wrote and we only typed up.
-- Without this column the page would have to guess, and it would guess wrong the first time somebody
-- scanned a sheet the same week the coach wrote one.
--
-- Every row that exists today was written by the coach, because the scan did not exist until now.
-- That is what the default is for, and it is dropped afterwards: from here on the source is stated
-- by whoever writes the row, never assumed.

ALTER TABLE diet_plans ADD COLUMN source VARCHAR(16) NOT NULL DEFAULT 'COACH';
ALTER TABLE diet_plans ALTER COLUMN source DROP DEFAULT;

ALTER TABLE diet_plans ADD CONSTRAINT chk_diet_source CHECK (source IN ('COACH', 'SCANNED'));
