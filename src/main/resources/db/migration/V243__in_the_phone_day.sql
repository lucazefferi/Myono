SET LOCAL lock_timeout = '5s';

-- Se il telefono conta già questo allenamento nelle attive del suo giorno (Davide, 20/11: «Alimentazione e home devono
-- mostrare il totale delle attive della giornata + allenamenti fatti»). Salute somma la giornata tenendo una fonte sola per
-- minuto: un allenamento registrato da Apple (l'Apple Watch, Fitness) è dentro, uno di un'altra app (Garmin Connect, Strava)
-- di solito no. Lo dice il telefono, con un sì o un no, e mai il nome dell'app (S-164: quale app usa l'atleta non si tiene).
-- NULL finché lo dice un'app di prima della build del 20/11: allora l'allenamento si somma (DailyEnergyService).
-- Una colonna senza default su una tabella piena: nessuna riscrittura. Nessun dato personale.
ALTER TABLE activity_sources ADD COLUMN in_phone_day BOOLEAN;
