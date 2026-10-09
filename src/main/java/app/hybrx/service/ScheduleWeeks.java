package app.hybrx.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import app.hybrx.dto.TrainingPlanView;

/**
 * <b>Quali giorni prende un piano di schede</b> (DA-FARE §37 L2, decisioni 5, 7 e 9 dell'08/10): la settimana tipo
 * ripetuta dalla prima all'ultima settimana, con i giorni occupati saltati e contati, il giorno della gara vuoto, e il
 * tetto delle sedute aperte.
 *
 * <p>Una classe senza database e senza stato, come {@link LoadGrowth}: le prove la guardano tutta. Chi scrive le righe
 * e' {@link PlanCalendar}; qui si decide solo dove vanno.
 *
 * <p><b>Un giorno occupato si salta, non si sposta</b> (decisione 7): e' occupato se ha gia' una seduta da fare che non
 * e' di questo piano, scritta a mano compresa. Spostarla su un altro giorno toglierebbe all'atleta il giorno di riposo
 * che si era tenuto; la pagina del piano dice quale scheda e' rimasta fuori, e l'atleta decide.
 */
final class ScheduleWeeks {

    private ScheduleWeeks() {
    }

    /** Un posto della settimana tipo: il giorno, il primo o il secondo, la scheda con i suoi blocchi. */
    record Day(DayOfWeek day, int slot, TrainingPlanView schedule) {
    }

    /** Un posto gia' nel calendario, che riscrivendo non si rimette: il giorno per cui era scritto e la scheda. */
    record Kept(LocalDate planDay, UUID scheduleId) {
    }

    /**
     * Una seduta da scrivere.
     *
     * @param week    la settimana di carico del piano, da 1, senza quelle in pausa: la crescita (L3) la legge
     * @param raceDay che giorno e' rispetto alla gara
     */
    record Slot(LocalDate on, TrainingPlanView schedule, int week, LoadGrowth.RaceDay raceDay) {
    }

    /**
     * Le sedute, e quante sono rimaste fuori.
     *
     * @param busy   i posti saltati perche' il giorno era occupato
     * @param capped i posti rimasti fuori per il tetto delle sedute aperte
     */
    record Weeks(List<Slot> slots, int busy, int capped) {
    }

    /**
     * I posti da {@code from} a {@code to}, compresi.
     *
     * @param planStart il giorno da cui il piano conta le settimane
     * @param raceDay   la gara con cui il piano finisce, o null
     * @param busyDays  i giorni con una seduta da fare che non e' di questo piano
     * @param kept      i posti che hanno gia' la loro seduta
     * @param room      quante sedute aperte si possono ancora scrivere
     * @param pausedWeeks le settimane rimaste ferme in pausa: la settimana di carico e' quella del calendario meno
     *                    queste (decisione 8, «le settimane restano ferme»)
     */
    static Weeks of(List<Day> week, LocalDate planStart, LocalDate from, LocalDate to, LocalDate raceDay,
            Set<LocalDate> busyDays, Set<Kept> kept, int room, int pausedWeeks) {
        List<Slot> slots = new ArrayList<>();
        int busy = 0;
        int capped = 0;
        LocalDate firstMonday = planStart.with(DayOfWeek.MONDAY);
        for (LocalDate on = from; !on.isAfter(to); on = on.plusDays(1)) {
            LoadGrowth.RaceDay toRace = LoadGrowth.raceDay(on, raceDay);
            for (Day one : week) {
                if (one.day() != on.getDayOfWeek() || kept.contains(new Kept(on, one.schedule().id()))
                        || toRace == LoadGrowth.RaceDay.RACE) {
                    continue;
                }
                if (busyDays.contains(on)) {
                    busy++;
                } else if (slots.size() >= room) {
                    capped++;
                } else {
                    int number = Math.max(1, (int) ChronoUnit.WEEKS.between(firstMonday, on.with(DayOfWeek.MONDAY)) + 1
                            - pausedWeeks);
                    slots.add(new Slot(on, one.schedule(), number, toRace));
                }
            }
        }
        return new Weeks(slots, busy, capped);
    }
}
