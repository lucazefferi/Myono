package app.myono.service;

import java.util.ArrayList;
import java.util.List;

import app.myono.dto.SleepAverage;
import app.myono.repository.HealthStepsRepository.StepsAverage;

/**
 * Quello che il sonno e i passi letti dal telefono reggono di dire, prima che diventi una frase.
 *
 * <p>Luca, 22/10: le osservazioni <i>«devono includere considerazioni sullo stile di vita generali da allocare poi ai
 * consigli e modifiche degli allenamenti, tipo media del sonno, media passi»</i>. Il telefono li legge da settimane, e
 * la notte non li guardava: il coach sapeva l'ultima notte (il blocco di Salute) ma non che l'atleta dorme poco da un
 * mese. La stessa forma delle altre metà ({@link WeightEvidence}, {@link CheckInEvidence}): Java conta, la frase è a
 * fasce e senza numeri, i numeri vanno nel dettaglio e si ricontano ogni notte.
 *
 * <p><b>Le soglie le ha proposte Claude, e sono da correggere</b> (Davide decide le regole di allenamento; DECISIONI
 * 2026-10-22 (2)): sotto le sette ore, la soglia minima che le linee guida danno per un adulto; sotto i cinquemila passi
 * e sopra i diecimila, le due fasce che si usano per dire «sedentario» e «attivo». Almeno una settimana di letture nelle
 * quattro: meno, ed è una settimana storta. Una notte o un giorno senza lettura non entra nella media, non vale zero.
 */
final class PhoneEvidence {

    /** Quanti giorni guarda, finendo ieri: le stesse quattro settimane delle altre metà. */
    static final int WINDOW_DAYS = HabitEvidence.WEEKS * 7;

    /** Le notti o i giorni letti che servono prima che una media sia una media. */
    static final int MIN_READINGS = 7;

    /** Sotto, «dorme poco»: sette ore. */
    static final int SHORT_SLEEP_MINUTES = 7 * 60;

    /** Sotto, «si muove poco nella giornata». */
    static final int FEW_STEPS = 5_000;

    /** Da qui in su, «si muove molto nella giornata». */
    static final int MANY_STEPS = 10_000;

    private PhoneEvidence() {
    }

    /**
     * I fatti che le medie reggono, o niente.
     *
     * @param sleep la notte media nella finestra, o null senza letture (o senza consenso)
     * @param steps i passi medi nella finestra, o null senza letture (o senza consenso)
     */
    static List<HabitFact> of(SleepAverage sleep, StepsAverage steps) {
        List<HabitFact> facts = new ArrayList<>();
        if (sleep != null && sleep.nights() >= MIN_READINGS && sleep.minutes() < SHORT_SLEEP_MINUTES) {
            facts.add(HabitFact.of("sleep.short", "habit.sleep.short")
                    .withDetail("habit.detail.sleep", sleep.hours(), sleep.minutesPastTheHour(), sleep.nights(),
                            HabitEvidence.WEEKS));
        }
        if (steps != null && steps.days() >= MIN_READINGS) {
            if (steps.steps() < FEW_STEPS) {
                facts.add(HabitFact.of("steps.few", "habit.steps.few")
                        .withDetail("habit.detail.steps", steps.steps(), steps.days(), HabitEvidence.WEEKS));
            } else if (steps.steps() >= MANY_STEPS) {
                facts.add(HabitFact.of("steps.many", "habit.steps.many")
                        .withDetail("habit.detail.steps", steps.steps(), steps.days(), HabitEvidence.WEEKS));
            }
        }
        return List.copyOf(facts);
    }
}
