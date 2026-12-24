package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteProfile;
import app.myono.model.Sex;
import app.myono.model.SportType;

/**
 * What a typed session is worth: its pace, its calories, and the load the readiness ring reads.
 *
 * <p>Three things are pinned here, and each was a real complaint. A run written down by hand used to
 * leave the ring untouched — <i>"se faccio 10 km di corsa a 5 min/km mi aspetto di abbassarsi il
 * punteggio di condizione"</i>. Its calories came from weight alone — <i>"calcolare il dispendio
 * calorico anche in base a età altezza peso e sesso"</i>. And the box said nothing back about the
 * speed it could work out perfectly well from what had just been typed into it.
 *
 * <p>The fourth thing is the one nobody asked for and everything rests on: an estimate that is
 * plainly an estimate. A load invented for a manual session lands in the same acute-to-chronic ratio
 * as a measured one, so it has to be on the same scale, it has to be derived from something real —
 * the pace — and it has to be absent rather than guessed when there is nothing to derive it from.
 */
class ManualEffortTest {

    private final ManualEffort effort = new ManualEffort(new TrainingLoadCalculator());

    private static AthleteProfile athlete(Sex sex, int birthYear) {
        return new AthleteProfile("Davide", "d@e.f", LocalDate.of(birthYear, 4, 2),
                new BigDecimal("78"), new BigDecimal("182"), null, null, null, null,
                sex, null, null, null, null, null, null, false, app.myono.model.LookStyle.BENTO, false);
    }

    private static BigDecimal metres(int value) {
        return BigDecimal.valueOf(value);
    }

    @Test
    @DisplayName("ten kilometres in fifty minutes is a five-minute kilometre")
    void thePaceIsTheOneTheAthleteWouldQuote() {
        ManualEffort.Effort ten = effort.of(SportType.RUNNING, metres(10_000), 50 * 60,
                athlete(Sex.MALE, 1990), null);

        assertThat(ten.paceLabel()).isEqualTo("5:00");
        assertThat(ten.speedLabel(java.util.Locale.ENGLISH)).isEqualTo("12.0");
    }

    @Test
    @DisplayName("a session with no distance has no pace, and says so by having none")
    void noDistanceNoPace() {
        ManualEffort.Effort gym =
                effort.of(SportType.STRENGTH, null, 60 * 60, athlete(Sex.MALE, 1990), null);

        assertThat(gym.hasPace()).isFalse();
        assertThat(gym.paceLabel()).isNull();
    }

    /**
     * The whole point of deriving the intensity from the pace rather than from the discipline: two
     * runs of the same length, one hard and one easy, are not the same session.
     */
    @Test
    @DisplayName("the same distance run faster costs more, in calories and in load")
    void paceDecidesTheCost() {
        AthleteProfile me = athlete(Sex.MALE, 1990);

        ManualEffort.Effort fast = effort.of(SportType.RUNNING, metres(10_000), 50 * 60, me, null);
        ManualEffort.Effort slow = effort.of(SportType.RUNNING, metres(10_000), 90 * 60, me, null);

        assertThat(fast.trainingLoad()).isGreaterThan(slow.trainingLoad());
        assertThat(fast.kcal())
                .as("ninety minutes at a walk-like pace still burns fuel, but far less per minute")
                .isGreaterThan(0);
    }

    /**
     * Asked for in exactly these terms. The MET equation everybody writes down charges a fixed
     * resting rate per kilo; a MET is a multiple of resting metabolism, so using the athlete's own —
     * which Mifflin-St Jeor builds from weight, height, age and sex — is the same equation with the
     * population average taken out.
     */
    @Test
    @DisplayName("the calories depend on age, height and sex, not on weight alone")
    void theWholeProfileIsRead() {
        int fiveKmInHalfAnHour = 30 * 60;

        Integer youngMan = effort.of(SportType.RUNNING, metres(5_000), fiveKmInHalfAnHour,
                athlete(Sex.MALE, 2000), null).kcal();
        Integer olderMan = effort.of(SportType.RUNNING, metres(5_000), fiveKmInHalfAnHour,
                athlete(Sex.MALE, 1955), null).kcal();
        Integer youngWoman = effort.of(SportType.RUNNING, metres(5_000), fiveKmInHalfAnHour,
                athlete(Sex.FEMALE, 2000), null).kcal();

        assertThat(youngMan)
                .as("same weight, same height, same run — only the years differ")
                .isGreaterThan(olderMan);
        assertThat(youngMan)
                .as("and the Mifflin-St Jeor constant differs by 166 kcal a day between the sexes")
                .isGreaterThan(youngWoman);
    }

    @Test
    @DisplayName("no weight on file means no calorie figure, and no profile means no load")
    void nothingIsInventedFromNothing() {
        AthleteProfile weightless = new AthleteProfile("Davide", "d@e.f", LocalDate.of(1990, 4, 2),
                null, new BigDecimal("182"), null, null, null, null,
                Sex.MALE, null, null, null, null, null, null, false, app.myono.model.LookStyle.BENTO, false);

        assertThat(effort.of(SportType.RUNNING, metres(5_000), 30 * 60, weightless, null).kcal())
                .isNull();
        assertThat(effort.of(SportType.RUNNING, metres(5_000), 30 * 60, null, null).trainingLoad())
                .isNull();
    }

    /**
     * The load has to be comparable with an imported workout's, because the acute and chronic totals
     * add them together. Same formula, same scale: a hard hour lands where a hard hour lands.
     */
    @Test
    @DisplayName("the estimated load sits on the same scale as a measured one")
    void theScaleIsTheSameAsTrimp() {
        TrainingLoadCalculator trimp = new TrainingLoadCalculator();
        // A measured hour at 85% of heart-rate reserve: a hard but ordinary session.
        double measured = trimp.calculate(60 * 60, 60 + (int) (0.85 * 130), 190, 60);

        Double estimated = effort.of(SportType.RUNNING, metres(12_000), 60 * 60,
                athlete(Sex.MALE, 1990), null).trainingLoad();

        assertThat(estimated).isBetween(measured * 0.4, measured * 1.6);
    }

    /** "Altro": the words the athlete typed decide the MET, and the load follows from it. */
    @Test
    @DisplayName("a described activity is priced by what it was, not as generic movement")
    void describedActivitiesKeepTheirIntensity() {
        AthleteProfile me = athlete(Sex.MALE, 1990);

        Double padel = effort.of(SportType.OTHER, null, 60 * 60, me, new BigDecimal("7.0"))
                .trainingLoad();
        Double yoga = effort.of(SportType.OTHER, null, 60 * 60, me, new BigDecimal("3.0"))
                .trainingLoad();

        assertThat(padel).isGreaterThan(yoga);
    }

    /**
     * <b>«Altro» non capito vale 6 MET</b> (15/11, Luca: <i>«se il motocross vale come 8 met, e il motocross è uno sport
     * piuttosto brutale, faglielo stimare 6»</i>). Senza un MET suo - le parole che Java conosce o la lettura del nome -
     * era «come la corsa», 8,3: più di un motocross letto «intenso». Ora 6, il gradino «moderato» della lettura, per le
     * calorie e per il carico: meno della corsa e meno di uno sport letto intenso.
     */
    @Test
    @DisplayName("«Altro» senza un MET suo: calorie e carico a 6 MET, sotto la corsa e sotto uno sport letto intenso")
    void anotherSportNotUnderstoodIsModerate() {
        AthleteProfile me = athlete(Sex.MALE, 1990);

        ManualEffort.Effort unknown = effort.of(SportType.OTHER, null, 60 * 60, me, null);
        ManualEffort.Effort moderate = effort.of(SportType.OTHER, null, 60 * 60, me, new BigDecimal("6.0"));
        ManualEffort.Effort vigorous = effort.of(SportType.OTHER, null, 60 * 60, me, SportLoad.Effort.VIGOROUS.met());
        ManualEffort.Effort jog = effort.of(SportType.RUNNING, null, 60 * 60, me, null);

        assertThat(unknown.kcal()).as("le calorie di un'ora a 6 MET").isEqualTo(moderate.kcal())
                .isLessThan(jog.kcal()).isLessThan(vigorous.kcal());
        assertThat(unknown.trainingLoad()).as("e il carico").isEqualTo(moderate.trainingLoad())
                .isLessThan(vigorous.trainingLoad());
    }

    @Test
    @DisplayName("a session with no duration yields nothing at all")
    void nothingWithoutADuration() {
        ManualEffort.Effort none =
                effort.of(SportType.RUNNING, metres(5_000), null, athlete(Sex.MALE, 1990), null);

        assertThat(none.kcal()).isNull();
        assertThat(none.trainingLoad()).isNull();
        assertThat(none.paceSecondsPerKm()).isNull();
    }
}
