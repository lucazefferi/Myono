SET LOCAL lock_timeout = '5s';

-- V212__the_test_card_is_not_a_plan_card.sql
--
-- La scheda del test di forza non è una delle palestre di un piano (06/11, Davide: «le schede di test non devono essere
-- selezionabili nel piano di allenamento ma solo eseguibili con inizia allenamento e visionabili nelle schede [...] usate una
-- volta non ripetibili»). Per qualche ora dalla V211 il modulo «Nuovo piano» la mostrava fra le schede di «Uso le mie», e
-- spuntata il piano la metteva in calendario ogni settimana come una palestra qualunque. Il modulo non la mostra più, il server
-- la rifiuta e la scrittura delle settimane la ignora; qui se ne vanno i legami già scritti. Le sedute già in calendario
-- restano finché il piano non si riscrive.
--
-- CHI CANCELLA, E QUANDO: questa migrazione, una volta; poi nessuna riga del genere si scrive più.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: solo legami fra un piano e una scheda, scelti da una colonna.

DELETE FROM macro_cycle_cards
 WHERE plan_id IN (SELECT id FROM training_plans WHERE strength_test);
