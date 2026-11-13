package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I giorni di un piano: al centro della settimana, con un giorno di riposo fra due sedute dove ci sta, e mai in un giorno
 * che l'atleta ha detto di no (Luca, 31/10, con tre palestre a venerdì, sabato e domenica dopo «no sabato e domenica»:
 * *«Ho detto no sabato e domenica e mette le domeniche! Inoltre deve ogni volta per quanto possibile smistare i giorni nel
 * centro della settimana con un giorno di riposo tra loro»*).
 */
class TheDaysSitMidweekTest {

    private static final DayOfWeek MON = DayOfWeek.MONDAY;
    private static final DayOfWeek TUE = DayOfWeek.TUESDAY;
    private static final DayOfWeek WED = DayOfWeek.WEDNESDAY;
    private static final DayOfWeek THU = DayOfWeek.THURSDAY;
    private static final DayOfWeek FRI = DayOfWeek.FRIDAY;
    private static final DayOfWeek SAT = DayOfWeek.SATURDAY;
    private static final DayOfWeek SUN = DayOfWeek.SUNDAY;

    @Test
    @DisplayName("tutti i giorni liberi: al centro, con un giorno di riposo fra due sedute")
    void midweekWithARestBetween() {
        assertThat(ProgrammeWriter.chooseDays(2, Set.of())).containsExactly(WED, FRI);
        assertThat(ProgrammeWriter.chooseDays(3, Set.of())).containsExactly(TUE, THU, SAT);
        assertThat(ProgrammeWriter.chooseDays(4, Set.of())).containsExactly(MON, WED, FRI, SUN);
    }

    @Test
    @DisplayName("no sabato e domenica: tre sedute lunedì, mercoledì e venerdì, mai nel fine settimana")
    void theNoDaysAreNeverUsed() {
        assertThat(ProgrammeWriter.chooseDays(3, EnumSet.of(SAT, SUN))).containsExactly(MON, WED, FRI);
        for (int sessions = 2; sessions <= 5; sessions++) {
            assertThat(ProgrammeWriter.chooseDays(sessions, EnumSet.of(SAT, SUN))).as(sessions + " sedute")
                    .hasSize(sessions).doesNotContain(SAT, SUN);
        }
    }

    @Test
    @DisplayName("quando i giorni attaccati sono inevitabili, mai tre di fila se si può evitare")
    void neverThreeInARowWhenItCanBeHelped() {
        List<DayOfWeek> five = ProgrammeWriter.chooseDays(5, Set.of());
        assertThat(five).hasSize(5);
        for (int i = 2; i < five.size(); i++) {
            assertThat(five.get(i).getValue() - five.get(i - 2).getValue()).as(five.toString()).isGreaterThan(2);
        }
    }
}
