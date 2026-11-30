SET LOCAL lock_timeout = '5s';

-- Una seduta scritta da un piano sa se è dura (30/11, Luca: «il sì vale per sempre, ma si dice»). La pagina del piano dice i
-- giorni con una dura del piano accanto a una dura d'altri anche dopo una riscrittura, e li legge dalle righe; dalla riga sola
-- non si capiva: una palestra senza scheda del generatore ha session_kind STRENGTH, pesante o leggera, e si leggeva sempre
-- pesante. hard: vero o falso come l'ha deciso chi l'ha scritta (PlanCalendar: MixedWeeks.hard per i piani,
-- ProgrammeWriter.hard o il test per un blocco verso una gara); nullo per le sedute scritte a mano e per quelle scritte prima
-- di questa migrazione, che si leggono dal tipo come fino a qui. Nessun dato personale.
--
-- Chi cancella: è una colonna di planned_sessions, e va via con la seduta, con il piano o con l'account.
ALTER TABLE planned_sessions ADD COLUMN hard BOOLEAN;
