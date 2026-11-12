package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.CycleWeek;
import app.myono.dto.PlannedDay;
import app.myono.dto.ProgrammeSetup;
import app.myono.dto.WeekProgramme;
import app.myono.model.CyclePhase;
import app.myono.model.RaceGoal;
import app.myono.model.SessionKind;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il programma è un conto, e un conto si verifica con dei numeri.
 *
 * <p><i>"Deve generare un programma di 12 settimane."</i> Questi test sono la ragione per cui il
 * programma non lo scrive un modello: <b>si può dire cosa deve essere vero di tutte e dodici</b>. Di
 * dodici settimane scritte da un modello si può dire che sembrano ragionevoli, che è un'altra cosa e
 * non si verifica.
 *
 * <p>Ognuno di questi controlli viene da un difetto visto guardando l'uscita, non da un'idea di cosa
 * potesse andare storto: il fondo facile più lungo del lungo, la settimana della gara senza la gara,
 * lo scarico identico alla settimana prima, cinque sedute attaccate da mercoledì a domenica.
 */
class ProgrammeWriterTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);
    private static final LocalDate RACE = MONDAY.plusWeeks(11).plusDays(6);

    private static ProgrammeSetup setup(int days, String km, Set<DayOfWeek> off) {
        return new ProgrammeSetup((short) days, new BigDecimal(km), 285, BigDecimal.ONE, off);
    }

    private static List<WeekProgramme> programme(RaceGoal goal, ProgrammeSetup setup) {
        return ProgrammeWriter.write(goal, Periodisation.of(goal, MONDAY, RACE), RACE, setup);
    }

    private static List<PlannedDay> working(WeekProgramme week) {
        return week.days().stream().filter(day -> !day.isRest()).toList();
    }

    @Test
    @DisplayName("dodici settimane, sette giorni ognuna, nessun buco")
    void twelveWeeksOfSevenDays() {
        for (RaceGoal goal : RaceGoal.values()) {
            List<WeekProgramme> programme = programme(goal, setup(4, "30", Set.of()));

            assertThat(programme).as(goal.name()).hasSize(12);
            for (WeekProgramme week : programme) {
                assertThat(week.days()).hasSize(7);
                assertThat(week.days().get(0).weekday()).isEqualTo(DayOfWeek.MONDAY);
                assertThat(week.days().get(6).weekday()).isEqualTo(DayOfWeek.SUNDAY);
            }
        }
    }

    /**
     * Il difetto che si è visto per primo guardando l'uscita: un fondo facile da 17 km accanto a un
     * lungo da 13. Non è un numero brutto, è un piano sbagliato — la gerarchia fra le due sedute si
     * era invertita senza dirlo a nessuno.
     */
    @Test
    @DisplayName("il lungo è la seduta più lunga della settimana, sempre")
    void theLongRunIsTheLongestRun() {
        for (RaceGoal goal : RaceGoal.values()) {
            for (int days = 2; days <= 7; days++) {
                for (WeekProgramme week : programme(goal, setup(days, "45", Set.of()))) {
                    var longRun = working(week).stream()
                            .filter(day -> day.kind() == SessionKind.LONG_RUN)
                            .findFirst();
                    if (longRun.isEmpty()) {
                        continue;
                    }
                    for (PlannedDay day : working(week)) {
                        if (day.kind() == SessionKind.LONG_RUN || !day.hasKm()) {
                            continue;
                        }
                        assertThat(day.km())
                                .as(goal + " " + days + "gg settimana " + week.week().number()
                                        + ": " + day.kind() + " contro il lungo")
                                .isLessThanOrEqualTo(longRun.get().km());
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("nessuna singola uscita passa il tetto della gara")
    void noSingleRunGoesOverTheCap() {
        record Cap(RaceGoal goal, int km) { }
        for (Cap cap : List.of(new Cap(RaceGoal.MARATHON, 32), new Cap(RaceGoal.HALF_MARATHON, 20),
                new Cap(RaceGoal.HYROX, 14))) {
            for (int days = 2; days <= 7; days++) {
                for (WeekProgramme week : programme(cap.goal(), setup(days, "90", Set.of()))) {
                    for (PlannedDay day : working(week)) {
                        if (!day.hasKm()) {
                            continue;
                        }
                        assertThat(day.km().intValue())
                                .as(cap.goal() + " " + days + "gg: " + day.kind()
                                        + " nella settimana " + week.week().number())
                                .isLessThanOrEqualTo(cap.km());
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("il volume sale fino al picco e poi scende: è quello che vuol dire periodizzare")
    void volumeRisesToThePeakAndThenFalls() {
        List<WeekProgramme> programme = programme(RaceGoal.MARATHON, setup(5, "40", Set.of()));

        BigDecimal first = programme.get(0).totalKm();
        BigDecimal peak = programme.stream()
                .filter(week -> week.week().phase() == CyclePhase.PEAK)
                .map(WeekProgramme::totalKm)
                .max(BigDecimal::compareTo).orElseThrow();
        BigDecimal lastBeforeRace = programme.get(programme.size() - 2).totalKm();

        assertThat(peak).as("il picco è più alto della prima settimana").isGreaterThan(first);
        assertThat(lastBeforeRace)
                .as("e lo scarico è più basso della prima: si arriva scarichi, non stanchi")
                .isLessThan(first);
    }

    /**
     * Su Hyrox il volume di corsa è basso e sbatte contro il tetto della singola uscita, quindi lo
     * scarico usciva identico alla settimana prima — un'etichetta che diceva "scarico" sopra sette
     * giorni che non scaricavano niente. Si scarica anche la seduta che si misura.
     */
    @Test
    @DisplayName("una settimana di scarico scarica davvero, anche su Hyrox")
    void aDeloadWeekActuallyUnloads() {
        for (RaceGoal goal : RaceGoal.values()) {
            List<WeekProgramme> programme = programme(goal, setup(5, "30", Set.of()));
            for (int i = 1; i < programme.size(); i++) {
                WeekProgramme week = programme.get(i);
                if (!week.week().deload()) {
                    continue;
                }
                WeekProgramme before = programme.get(i - 1);
                int load = load(week);
                assertThat(load)
                        .as(goal + " settimana " + week.week().number() + ": scarico")
                        .isLessThan(load(before));
            }
        }
    }

    /** Chilometri più ripetizioni: due modi di caricare, e uno scarico deve abbassarne almeno uno. */
    private static int load(WeekProgramme week) {
        int reps = working(week).stream()
                .filter(PlannedDay::hasIntervals)
                .mapToInt(PlannedDay::reps).sum();
        return week.totalKm().intValue() + reps;
    }

    @Test
    @DisplayName("nella settimana della gara c'è la gara, il giorno giusto")
    void theRaceWeekHoldsTheRace() {
        for (RaceGoal goal : RaceGoal.values()) {
            WeekProgramme last = programme(goal, setup(4, "30", Set.of())).get(11);

            var race = last.days().stream()
                    .filter(day -> day.kind() == SessionKind.RACE)
                    .findFirst();
            assertThat(race).as(goal + ": la gara è nel programma").isPresent();
            assertThat(race.get().day()).isEqualTo(RACE);
            assertThat(working(last))
                    .as("niente ripetute e niente pesi nella settimana in cui si corre")
                    .noneMatch(day -> day.kind() == SessionKind.QUALITY
                            || day.kind() == SessionKind.STRENGTH
                            || day.kind() == SessionKind.METCON);
        }
    }

    @Test
    @DisplayName("un giorno dichiarato occupato resta vuoto, e la seduta si sposta")
    void anUnavailableDayStaysEmpty() {
        Set<DayOfWeek> off = Set.of(DayOfWeek.SUNDAY, DayOfWeek.WEDNESDAY);
        for (RaceGoal goal : RaceGoal.values()) {
            for (int days = 2; days <= 7; days++) {
                List<WeekProgramme> programme = programme(goal, setup(days, "35", off));
                for (WeekProgramme week : programme) {
                    if (week.week().isRaceWeek()) {
                        continue;  // la gara cade dove l'ha segnata l'atleta, non dove decidiamo noi
                    }
                    for (PlannedDay day : working(week)) {
                        assertThat(off)
                                .as(goal + " " + days + "gg settimana " + week.week().number())
                                .doesNotContain(day.weekday());
                    }
                }
                assertThat(working(programme.get(3)))
                        .as("e le sedute non spariscono, si spostano")
                        .isNotEmpty();
            }
        }
    }

    /**
     * Cinque sedute finivano tutte fra mercoledì e domenica: cinque giorni attaccati e poi due di
     * fila di riposo, cioè la settimana peggiore fra quelle che contengono cinque allenamenti.
     *
     * <p>Il limite non è un numero scelto, è il migliore possibile: con {@code n} sedute in sette
     * giorni restano {@code 7 - n} riposi, e distribuendoli il meglio che si può la fila più lunga è
     * {@code ceil(n / (riposi + 1))}. Scritto così regge anche a sette sedute, dove i riposi sono
     * zero e la risposta giusta è "tutte di fila" invece di un fallimento.
     */
    @Test
    @DisplayName("le sedute stanno larghe quanto si può, per ogni numero di giorni")
    void theSessionsAreSpreadOutAcrossTheWeek() {
        for (RaceGoal goal : RaceGoal.values()) {
            for (int days = 2; days <= 7; days++) {
                WeekProgramme week = programme(goal, setup(days, "35", Set.of())).get(3);
                List<PlannedDay> sessions = working(week);

                int run = 1;
                int longest = 1;
                for (int i = 1; i < sessions.size(); i++) {
                    boolean touching = sessions.get(i).weekday().getValue()
                            == sessions.get(i - 1).weekday().getValue() + 1;
                    run = touching ? run + 1 : 1;
                    longest = Math.max(longest, run);
                }
                int rests = 7 - sessions.size();
                int best = (int) Math.ceil((double) sessions.size() / (rests + 1));
                assertThat(longest)
                        .as(goal + " con " + days + " sedute: giorni consecutivi di fila")
                        .isLessThanOrEqualTo(best);
            }
        }
    }

    /**
     * <i>"Io mi alleno 6 giorni settimanali ad esempio, e chi prepara gare difficilmente sta sotto i
     * 5."</i> L'intervallo era tre-sei e sbagliava da tutte e due le parti.
     */
    @Test
    @DisplayName("da due a sette giorni, e ognuno dà il numero di sedute che dice")
    void twoToSevenDaysAllWork() {
        for (RaceGoal goal : RaceGoal.values()) {
            for (int days = 2; days <= 7; days++) {
                WeekProgramme week = programme(goal, setup(days, "40", Set.of())).get(3);

                assertThat(working(week))
                        .as(goal + " con " + days + " giorni")
                        .hasSize(days);
            }
        }
    }

    @Test
    @DisplayName("meno volume vuol dire meno chilometri e nient'altro")
    void lessVolumeMovesOnlyTheKilometres() {
        ProgrammeSetup full = setup(5, "40", Set.of());
        ProgrammeSetup cut = new ProgrammeSetup(full.daysPerWeek(), full.baselineKmPerWeek(),
                full.baselinePaceSecPerKm(), new BigDecimal("0.90"), full.unavailable());

        List<WeekProgramme> before = programme(RaceGoal.MARATHON, full);
        List<WeekProgramme> after = programme(RaceGoal.MARATHON, cut);

        for (int i = 0; i < before.size() - 1; i++) {
            assertThat(after.get(i).totalKm())
                    .as("settimana " + (i + 1) + ": meno chilometri")
                    .isLessThanOrEqualTo(before.get(i).totalKm());
            assertThat(working(after.get(i)).stream().map(PlannedDay::weekday).toList())
                    .as("stessi giorni")
                    .isEqualTo(working(before.get(i)).stream().map(PlannedDay::weekday).toList());
            assertThat(working(after.get(i)).stream().map(PlannedDay::kind).toList())
                    .as("stesse sedute")
                    .isEqualTo(working(before.get(i)).stream().map(PlannedDay::kind).toList());
        }
    }

    /**
     * La ragione per cui il programma non lo scrive un modello: chiedere due volte la stessa cosa
     * deve dare due volte la stessa cosa, se no il feedback non vuol dire niente.
     */
    @Test
    @DisplayName("gli stessi ingressi danno lo stesso programma")
    void theSameInputGivesTheSameProgramme() {
        ProgrammeSetup setup = setup(4, "32", Set.of(DayOfWeek.FRIDAY));
        assertThat(programme(RaceGoal.HYROX, setup)).isEqualTo(programme(RaceGoal.HYROX, setup));
    }

    @Test
    @DisplayName("il totale in cima è la somma di quello che c'è sotto")
    void theTotalIsTheSumOfTheDays() {
        for (WeekProgramme week : programme(RaceGoal.MARATHON, setup(5, "40", Set.of()))) {
            BigDecimal summed = week.days().stream().map(PlannedDay::km)
                    .filter(km -> km != null)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(week.totalKm()).isEqualByComparingTo(summed);
        }
    }

    @Test
    @DisplayName("niente blocco, niente programma, e nessuna eccezione")
    void nothingToWriteIsNotAnError() {
        ProgrammeSetup setup = setup(4, "30", Set.of());
        assertThat(ProgrammeWriter.write(null, List.of(new CycleWeek(1, 1, CyclePhase.TAPER, false,
                MONDAY, MONDAY.plusDays(6))), RACE, setup)).isEmpty();
        assertThat(ProgrammeWriter.write(RaceGoal.MARATHON, List.of(), RACE, setup)).isEmpty();
        assertThat(ProgrammeWriter.write(RaceGoal.MARATHON, null, RACE, setup)).isEmpty();
    }
}
