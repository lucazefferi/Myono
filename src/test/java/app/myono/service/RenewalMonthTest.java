package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlanInForce;

/**
 * Il mese di un piano sui bordi (DECISIONI 2026-11-22 (10), punto 1): il giorno che il mese non ha, il bisestile, la quarta
 * settimana lunga, la prova, il fuso di Roma. Date fisse, nessun orologio.
 */
class RenewalMonthTest {

    private static LocalDate day(int year, int month, int dayOfMonth) {
        return LocalDate.of(year, month, dayOfMonth);
    }

    @Test
    @DisplayName("chi parte il 31 gennaio rinnova il 28 febbraio e torna al 31 a marzo, sempre dal giorno d'origine")
    void theMissingDayIsTheLastOfTheMonthLikeStripe() {
        LocalDate origin = day(2026, 1, 31);
        assertThat(RenewalMonth.containing(origin, day(2026, 2, 15)))
                .isEqualTo(new RenewalMonth(day(2026, 1, 31), day(2026, 2, 28)));
        assertThat(RenewalMonth.containing(origin, day(2026, 2, 28)))
                .as("il 28 febbraio è già il rinnovo").isEqualTo(new RenewalMonth(day(2026, 2, 28), day(2026, 3, 31)));
        assertThat(RenewalMonth.containing(origin, day(2026, 3, 30)))
                .isEqualTo(new RenewalMonth(day(2026, 2, 28), day(2026, 3, 31)));
        assertThat(RenewalMonth.containing(origin, day(2026, 3, 31)))
                .as("torna al 31, non resta al 28").isEqualTo(new RenewalMonth(day(2026, 3, 31), day(2026, 4, 30)));
        assertThat(RenewalMonth.containing(origin, day(2026, 5, 31)))
                .isEqualTo(new RenewalMonth(day(2026, 5, 31), day(2026, 6, 30)));
        assertThat(RenewalMonth.containing(origin, day(2027, 1, 31)))
                .as("un anno dopo").isEqualTo(new RenewalMonth(day(2027, 1, 31), day(2027, 2, 28)));
    }

    @Test
    @DisplayName("nel bisestile il rinnovo di febbraio è il 29")
    void theLeapYearRenewsOnThe29th() {
        LocalDate origin = day(2028, 1, 31);
        assertThat(RenewalMonth.containing(origin, day(2028, 2, 28)))
                .isEqualTo(new RenewalMonth(day(2028, 1, 31), day(2028, 2, 29)));
        assertThat(RenewalMonth.containing(origin, day(2028, 2, 29)))
                .isEqualTo(new RenewalMonth(day(2028, 2, 29), day(2028, 3, 31)));
        assertThat(RenewalMonth.containing(day(2028, 2, 29), day(2029, 3, 1)))
                .as("partito il 29 febbraio: l'anno dopo rinnova il 28")
                .isEqualTo(new RenewalMonth(day(2029, 2, 28), day(2029, 3, 29)));
    }

    @Test
    @DisplayName("un mese dal 10 al 9: dal giorno di partenza allo stesso giorno del mese dopo")
    void aMonthFromTheTenth() {
        assertThat(RenewalMonth.containing(day(2026, 9, 10), day(2026, 11, 22)))
                .isEqualTo(new RenewalMonth(day(2026, 11, 10), day(2026, 12, 10)));
        assertThat(RenewalMonth.containing(day(2026, 9, 10), day(2026, 12, 9)))
                .isEqualTo(new RenewalMonth(day(2026, 11, 10), day(2026, 12, 10)));
        assertThat(RenewalMonth.containing(day(2026, 9, 10), day(2026, 9, 1)))
                .as("un giorno prima della partenza ha il primo mese")
                .isEqualTo(new RenewalMonth(day(2026, 9, 10), day(2026, 10, 10)));
    }

    @Test
    @DisplayName("quattro settimane: le prime tre di sette giorni, la quarta fino al rinnovo, da 7 a 10")
    void theFourthWeekRunsToTheRenewal() {
        assertThat(lengths(new RenewalMonth(day(2026, 2, 1), day(2026, 3, 1)))).containsExactly(7, 7, 7, 7);
        assertThat(lengths(new RenewalMonth(day(2028, 2, 1), day(2028, 3, 1)))).containsExactly(7, 7, 7, 8);
        assertThat(lengths(new RenewalMonth(day(2026, 11, 10), day(2026, 12, 10)))).containsExactly(7, 7, 7, 9);
        RenewalMonth march = new RenewalMonth(day(2026, 3, 10), day(2026, 4, 10));
        assertThat(lengths(march)).containsExactly(7, 7, 7, 10);

        RenewalMonth.Week fourth = march.weekOf(day(2026, 4, 9));
        assertThat(fourth).isEqualTo(new RenewalMonth.Week(4, day(2026, 3, 31), day(2026, 4, 10)));
        assertThat(fourth.dayNumber(day(2026, 4, 9))).as("l'ultimo giorno è il decimo").isEqualTo(10);
        assertThat(march.weekOf(day(2026, 3, 16)).number()).as("il settimo giorno è ancora della prima").isEqualTo(1);
        assertThat(march.weekOf(day(2026, 3, 17)).number()).isEqualTo(2);
        assertThat(march.weekOf(day(2026, 3, 17)).dayNumber(day(2026, 3, 17))).isEqualTo(1);
    }

    /**
     * La prova è un mese di due settimane: parte e finisce alla stessa ora, quindi tocca quindici date, e la seconda
     * settimana ne ha otto. Il fuso è quello di Roma: alle 23:30 di UTC del 21 novembre a Roma è già il 22.
     */
    @Test
    @DisplayName("la prova è un mese di due settimane, nelle date di Roma")
    void theTrialIsAMonthOfTwoWeeks() {
        Instant started = Instant.parse("2026-11-21T23:30:00Z");
        Instant ends = Instant.parse("2026-12-05T23:30:00Z");
        RenewalMonth trial = RenewalMonth.of(new AthletePlans.InForce(PlanInForce.TRIAL, ends, started),
                day(2026, 11, 30));

        assertThat(trial).isEqualTo(new RenewalMonth(day(2026, 11, 22), day(2026, 12, 7)));
        assertThat(lengths(trial)).containsExactly(7, 8);
    }

    @Test
    @DisplayName("il mese di un piano parte dal giorno del piano, nel fuso di Roma; senza un giorno, da oggi")
    void aPlanMonthStartsOnItsDayInRome() {
        AthletePlans.InForce pro = new AthletePlans.InForce(PlanInForce.PRO, null,
                Instant.parse("2026-10-31T23:15:00Z"));
        assertThat(RenewalMonth.of(pro, day(2026, 11, 22)))
                .as("le 00:15 del primo novembre a Roma").isEqualTo(new RenewalMonth(day(2026, 11, 1), day(2026, 12, 1)));

        AthletePlans.InForce unknown = new AthletePlans.InForce(PlanInForce.FREE, null, null);
        assertThat(RenewalMonth.of(unknown, day(2026, 11, 22)))
                .isEqualTo(new RenewalMonth(day(2026, 11, 22), day(2026, 12, 22)));
    }

    private static List<Integer> lengths(RenewalMonth month) {
        return month.weeks().stream().map(RenewalMonth.Week::days).toList();
    }
}
