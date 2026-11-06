SET LOCAL lock_timeout = '5s';

-- V211__the_strength_test_has_its_card.sql
--
-- La scheda del test di forza (06/11, Davide: «Quando programma un test di forza deve anche creare la scheda eseguibile
-- corrispondente»): una per atleta, scritta da Hybrx alla prima seduta del test di un piano (StrengthTestCard) e riusata per i
-- test dopo. strength_test la riconosce senza leggerne il nome, che l'atleta può cambiare: la seduta del test la apre, la sua
-- serie da 5 riempie il risultato del test, e la proposta dei carichi nuovi dal test non la tocca (StrengthTestLoads).
--
-- L'indice unico parziale tiene una scheda sola per atleta anche con due piani creati insieme.
--
-- CHI CANCELLA, E QUANDO: è una colonna della scheda, e se ne va con lei (l'atleta la elimina come ogni scheda, l'account,
-- «ricomincia da capo»).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna nuova, falsa per tutte le schede.

ALTER TABLE training_plans ADD COLUMN strength_test boolean NOT NULL DEFAULT false;

CREATE UNIQUE INDEX uq_training_plans_one_strength_test ON training_plans (user_id) WHERE strength_test;
