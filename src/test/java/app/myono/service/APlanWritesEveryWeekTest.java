package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.service.PlanWriter.Load;
import app.myono.service.PlanWriter.Session;
import app.myono.service.PlanWriter.Week;
import app.myono.service.PlanWriter.Workout;

/**
 * Ogni piano scrive tutte le sue settimane, e le regole dello sport reggono su ogni combinazione.
 *
 * <p><b>Chiesto cosi'</b> (Luca, 03/10): <i>«quando approvo un piano [...] deve gia' creare tutte le settimane,
 * poi gli allenamenti [...] con le varie discipline per ogni allenamento e la spiegazione di cosa deve fare ogni
 * allenamento»</i>, e <i>«decidi tutto tu in base alle regole sportive migliori»</i>. Le regole sono in
 * {@code docs/DECISIONI.md} 2026-10-03 (33); qui si prova che il conto le rispetta, per ogni scopo, ogni
 * disciplina e da due a sette sedute: due sedute dure mai in giorni attaccati, mai un giorno che l'atleta non ha,
 * mai un giorno di un altro piano, i test dove servono e mai a chi rientra da un infortunio, e una nota che sta
 * nella colonna e si legge in tutte e due le lingue.
 */
class APlanWritesEveryWeekTest {

    /** Un lunedi': le settimane si leggono intere. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);

    // Il nuoto non si sceglie più dal 12/12, ma un piano che lo aveva si riscrive ancora con le sue sedute.
    private static final List<SportType> DISCIPLINES = java.util.stream.Stream.concat(SportType.declarable().stream(),
            java.util.stream.Stream.of(SportType.SWIMMING)).toList();

    private static PlanWriter.Spec spec(PlanPurpose purpose, SportType discipline, int perWeek, int weeks) {
        return new PlanWriter.Spec(purpose, discipline, discipline == null ? PlanWriter.Family.RACKET : null,
                MONDAY, MONDAY, MONDAY.plusWeeks(weeks).minusDays(1), null, perWeek, Set.of(), Set.of(),
                new BigDecimal("30"), 270, false);
    }

    private static List<Session> all(List<Week> weeks) {
        return weeks.stream().flatMap(week -> week.sessions().stream()).toList();
    }

    private static List<PlanWriter.Spec> everyPlan() {
        List<PlanWriter.Spec> specs = new ArrayList<>();
        List<SportType> sports = new ArrayList<>(DISCIPLINES);
        sports.add(null);
        for (PlanPurpose purpose : List.of(PlanPurpose.IMPROVE_SPORT, PlanPurpose.ACTIVITY_RETURN,
                PlanPurpose.INJURY_RETURN)) {
            for (SportType sport : sports) {
                for (int perWeek = 2; perWeek <= 7; perWeek++) {
                    specs.add(spec(purpose, sport, perWeek, 12));
                }
            }
        }
        for (SportType sport : sports) {
            for (int perWeek = 2; perWeek <= 7; perWeek++) {
                LocalDate race = MONDAY.plusWeeks(9).plusDays(5);
                specs.add(new PlanWriter.Spec(PlanPurpose.RACE, sport, sport == null ? PlanWriter.Family.TEAM : null,
                        MONDAY, MONDAY, race, race, perWeek, Set.of(), Set.of(), new BigDecimal("30"), 270, false));
            }
        }
        return specs;
    }

    @Test
    @DisplayName("ogni piano scrive tutte le settimane, e ogni settimana fino all'ultima ha le sue sedute")
    void everyWeekIsWritten() {
        for (PlanWriter.Spec spec : everyPlan()) {
            List<Week> weeks = PlanWriter.write(spec);
            assertThat(weeks).as("%s", spec).hasSizeGreaterThanOrEqualTo(10);
            assertThat(weeks.subList(0, weeks.size() - 1))
                    .as("%s: nessuna settimana vuota prima di quella della gara", spec)
                    .allSatisfy(week -> assertThat(week.sessions()).isNotEmpty());
            assertThat(all(weeks)).as("%s: mai prima dell'inizio, mai dopo la fine", spec)
                    .allSatisfy(one -> assertThat(one.day()).isBetween(spec.planStart(), spec.end()));
        }
    }

    @Test
    @DisplayName("due sedute dure non cadono mai in due giorni attaccati")
    void noTwoHardDaysInARow() {
        for (PlanWriter.Spec spec : everyPlan()) {
            List<LocalDate> hard = all(PlanWriter.write(spec)).stream()
                    .filter(one -> one.workout().hard()).map(Session::day).sorted().toList();
            for (int i = 1; i < hard.size(); i++) {
                assertThat(hard.get(i)).as("%s", spec).isAfter(hard.get(i - 1).plusDays(1));
            }
        }
    }

    @Test
    @DisplayName("un giorno che l'atleta non ha, o che e' gia' di un altro piano, resta libero")
    void theDaysItCannotUseStayFree() {
        Set<DayOfWeek> off = EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);
        Set<LocalDate> taken = Set.of(MONDAY.plusDays(2), MONDAY.plusWeeks(3).plusDays(6));
        for (SportType sport : DISCIPLINES) {
            var spec = new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, sport, null, MONDAY, MONDAY,
                    MONDAY.plusWeeks(8).minusDays(1), null, 5, off, taken, new BigDecimal("30"), 270, false);
            assertThat(all(PlanWriter.write(spec))).as("%s", sport)
                    .allSatisfy(one -> {
                        assertThat(off).doesNotContain(one.day().getDayOfWeek());
                        assertThat(taken).doesNotContain(one.day());
                    });
        }
    }

    /**
     * Luca, 03/11, sulla simulazione: il test di fine piano non calibra niente, quindi un test ogni sei settimane almeno,
     * nella settimana di scarico (si arriva riposati).
     */
    @Test
    @DisplayName("migliorare: un test la prima settimana, uno nello scarico ogni sei settimane almeno, e uno l'ultima")
    void improvingIsMeasured() {
        for (SportType sport : DISCIPLINES) {
            List<Week> weeks = PlanWriter.write(spec(PlanPurpose.IMPROVE_SPORT, sport, 4, 12));
            assertThat(weeks.get(0).load()).isEqualTo(Load.START_TEST);
            assertThat(weeks.get(7).load()).as("%s: il test di mezzo, nello scarico", sport).isEqualTo(Load.DELOAD_TEST);
            assertThat(weeks.get(7).sessions()).as("%s", sport)
                    .anyMatch(one -> one.workout().name().endsWith("_TEST"));
            assertThat(weeks.get(11).load()).isEqualTo(Load.DELOAD_TEST);
            assertThat(weeks.get(0).sessions()).as("%s", sport)
                    .anyMatch(one -> one.workout().name().endsWith("_TEST"));
            assertThat(weeks.get(11).sessions()).as("%s", sport)
                    .anyMatch(one -> one.workout().name().endsWith("_TEST"));
            assertThat(weeks.get(3).load()).as("tre di carico e una di scarico, contate dalla fine")
                    .isEqualTo(Load.DELOAD);
        }
    }

    /**
     * Contati dalla fine, i blocchi lasciano un pezzo in testa quando le settimane non sono un multiplo: su nove
     * lo scarico cadeva sulla prima settimana, e il test di partenza spariva (vista rossa il 03/10).
     */
    @Test
    @DisplayName("per ogni durata, la prima settimana non e' mai uno scarico, e l'ultima si'")
    void theFirstWeekIsNeverADeload() {
        for (int weeks = 1; weeks <= 52; weeks++) {
            for (int perWeek : new int[] {2, 3, 5}) {
                List<Week> written = PlanWriter.write(spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, perWeek, weeks));
                assertThat(written).hasSize(weeks);
                assertThat(written.get(0).load()).as("%d settimane, %d sedute", weeks, perWeek)
                        .isNotEqualTo(Load.DELOAD);
                if (weeks >= 4) {
                    assertThat(written.get(weeks - 1).load()).isEqualTo(Load.DELOAD_TEST);
                }
            }
        }
    }

    /**
     * La corsa cambia di settimana in settimana (16/12, Luca: «mette solo soglia e lungo, soglia lungo [...] una volta soglia,
     * una volta ripetute, una volta easy run, una volta lungo»): la seduta dura gira fra soglia, ripetute e fartlek, la seconda
     * non è mai la prima della stessa settimana, e una settimana sì e una no il primo lento chiude con gli allunghi.
     */
    @Test
    @DisplayName("la corsa varia: la seduta dura gira, le due dure sono diverse, il lento con allunghi a settimane alterne")
    void theRunVaries() {
        for (int perWeek = 2; perWeek <= 5; perWeek++) {
            List<Week> weeks = PlanWriter.write(spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, perWeek, 12));
            List<PlanWriter.Workout> hard = all(weeks).stream().map(Session::workout)
                    .filter(w -> PlanWriter.RUN_Q1_TURNS.contains(w) || PlanWriter.RUN_Q2_TURNS.contains(w)).toList();
            assertThat(hard).as(perWeek + " corse").contains(PlanWriter.Workout.RUN_THRESHOLD, PlanWriter.Workout.RUN_INTERVALS,
                    PlanWriter.Workout.RUN_FARTLEK);
            for (Week week : weeks) {
                List<PlanWriter.Workout> ofWeek = week.sessions().stream().map(Session::workout)
                        .filter(w -> PlanWriter.RUN_Q1_TURNS.contains(w) || PlanWriter.RUN_Q2_TURNS.contains(w)).toList();
                assertThat(ofWeek).as(perWeek + " corse, settimana " + week.number()).doesNotHaveDuplicates();
            }
            if (perWeek >= 3) {
                assertThat(all(weeks)).extracting(Session::workout).as(perWeek + " corse")
                        .contains(PlanWriter.Workout.RUN_STRIDES, PlanWriter.Workout.RUN_EASY);
            }
            if (perWeek >= 4) {
                assertThat(hard).as(perWeek + " corse").contains(PlanWriter.Workout.RUN_HILLS);
            }
        }
    }

    @Test
    @DisplayName("migliorare nella corsa: il volume sale piano, scarica, e non passa il tetto")
    void theRunningVolumeRisesSlowly() {
        List<Week> weeks = PlanWriter.write(spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, 4, 12));
        double first = km(weeks.get(1));
        double previousLoad = first;
        for (int i = 2; i < weeks.size(); i++) {
            double now = km(weeks.get(i));
            if (weeks.get(i).load() == Load.DELOAD || weeks.get(i).load() == Load.DELOAD_TEST) {
                assertThat(now).as("lo scarico toglie volume, settimana %d", i + 1).isLessThan(previousLoad);
                continue;
            }
            assertThat(now).as("settimana %d: mai piu' del 10%% (piu' l'arrotondamento al mezzo km)", i + 1)
                    .isLessThanOrEqualTo(previousLoad * 1.10 + 2);
            assertThat(now).as("e mai oltre il tetto").isLessThanOrEqualTo(first * PlanWriter.IMPROVE_CAP + 3);
            previousLoad = now;
        }
    }

    private static double km(Week week) {
        return week.sessions().stream().filter(one -> one.km() != null && one.sport() == SportType.RUNNING)
                .mapToDouble(one -> one.km().doubleValue()).sum();
    }

    @Test
    @DisplayName("rientro da un infortunio: niente test, il rinforzo ogni settimana, sedute dolci all'inizio")
    void anInjuryReturnIsGentle() {
        for (SportType sport : DISCIPLINES) {
            List<Week> weeks = PlanWriter.write(spec(PlanPurpose.INJURY_RETURN, sport, 4, 12));
            assertThat(all(weeks)).as("%s: un massimale non e' un esame per chi rientra", sport)
                    .noneMatch(one -> one.workout().name().endsWith("_TEST"));
            assertThat(weeks).as("%s", sport).allSatisfy(week -> assertThat(week.sessions())
                    .anyMatch(one -> one.workout() == Workout.GYM_REHAB));
            assertThat(weeks.subList(0, 4)).as("%s: nessuna seduta dura nelle prime settimane", sport)
                    .allSatisfy(week -> assertThat(week.sessions()).noneMatch(one -> one.workout().hard()));
        }
        assertThat(PlanWriter.write(spec(PlanPurpose.INJURY_RETURN, SportType.RUNNING, 4, 12)).get(0).sessions())
                .as("la corsa riparte camminando e correndo")
                .anyMatch(one -> one.workout() == Workout.RUN_WALK);
    }

    @Test
    @DisplayName("rientro a un'attivita': il test d'inizio e nient'altro di duro le prime due settimane, un test alla fine")
    void anActivityReturnStartsBelow() {
        for (SportType sport : DISCIPLINES) {
            List<Week> weeks = PlanWriter.write(spec(PlanPurpose.ACTIVITY_RETURN, sport, 4, 8));
            assertThat(weeks.subList(0, 2)).as("%s", sport)
                    .allSatisfy(week -> assertThat(week.sessions())
                            .noneMatch(one -> one.workout().hard() && !PlanTests.Test.is(one.workout())));
            assertThat(weeks.get(7).load()).isEqualTo(Load.DELOAD_TEST);
        }
    }

    @Test
    @DisplayName("ogni piano comincia con il test: la prima seduta della sua disciplina, fuori che dopo un infortunio")
    void everyPlanOpensWithItsTest() {
        for (PlanWriter.Spec spec : everyPlan()) {
            List<Week> weeks = PlanWriter.write(spec);
            String what = spec.purpose() + " " + spec.discipline() + " x" + spec.sessionsPerWeek();
            if (spec.purpose() == PlanPurpose.INJURY_RETURN) {
                assertThat(weeks.get(0).sessions()).as(what).noneMatch(one -> PlanTests.Test.is(one.workout()));
                continue;
            }
            assertThat(weeks.get(0).load()).as(what).isEqualTo(Load.START_TEST);
            List<Session> first = weeks.get(0).sessions().stream()
                    .sorted(java.util.Comparator.comparing(Session::day)).toList();
            Session test = first.stream().filter(one -> PlanTests.Test.is(one.workout())).findFirst().orElse(null);
            assertThat(test).as("%s: il test della prima settimana", what).isNotNull();
            assertThat(first.stream().filter(one -> one.sport() == test.sport()).findFirst().orElseThrow())
                    .as("%s: il test e' la prima seduta della sua disciplina", what).isSameAs(test);
        }
    }

    @Test
    @DisplayName("un piano di una o due settimane comincia anche lui con il test")
    void aShortPlanOpensWithItsTestToo() {
        for (int weeks = 1; weeks <= 2; weeks++) {
            List<Week> written = PlanWriter.write(spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, 3, weeks));
            assertThat(written.get(0).sessions().get(0).workout()).as("%d settimane", weeks).isEqualTo(Workout.RUN_TEST);
        }
    }

    /**
     * 27/12, a Sunday: a plan opened with Monday, Wednesday and Friday as its days had nothing left in its first week, and
     * the start test went with it; the first rewrite then put one on Monday, beside the one of week five.
     */
    @Test
    @DisplayName("aperto di domenica con la settimana già finita, il piano comincia con il test la settimana dopo")
    void aPlanOpenedWhenItsWeekIsOverOpensWithItsTestTheWeekAfter() {
        LocalDate sunday = MONDAY.plusDays(6);
        Set<DayOfWeek> off = EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        for (PlanPurpose purpose : List.of(PlanPurpose.IMPROVE_SPORT, PlanPurpose.ACTIVITY_RETURN)) {
            for (SportType sport : DISCIPLINES) {
                var spec = new PlanWriter.Spec(purpose, sport, null, sunday, sunday, sunday.plusWeeks(6), null, 3, off,
                        Set.of(), new BigDecimal("30"), 270, false);
                List<Week> weeks = PlanWriter.write(spec);
                String what = purpose + " " + sport;
                assertThat(weeks.get(0).sessions()).as("%s: la prima settimana è finita", what).isEmpty();
                Session first = all(weeks).stream().min(java.util.Comparator.comparing(Session::day)).orElseThrow();
                assertThat(PlanTests.Test.is(first.workout())).as("%s: la prima seduta è il test, non %s", what,
                        first.workout()).isTrue();
                assertThat(all(weeks).stream().filter(one -> PlanTests.Test.is(one.workout()))
                        .filter(one -> one.day().isBefore(sunday.plusWeeks(2)))).as("%s: uno solo", what).hasSize(1);
            }
        }
    }

    @Test
    @DisplayName("riscritto dopo il test, il piano non lo rimette nei giorni che restano della stessa settimana")
    void aTestAlreadyRunIsNotWrittenAgain() {
        for (SportType sport : DISCIPLINES) {
            PlanWriter.Spec spec = spec(PlanPurpose.IMPROVE_SPORT, sport, 4, 12);
            SportType tested = PlanWriter.write(spec).get(0).sessions().stream()
                    .filter(one -> PlanTests.Test.is(one.workout())).findFirst().orElseThrow().sport();
            PlanWriter.Spec after = new PlanWriter.Spec(spec.purpose(), sport, null, MONDAY, MONDAY.plusDays(2),
                    spec.end(), null, 4, Set.of(), Set.of(), spec.weeklyKm(), spec.flatPace(), false)
                    .withTested(java.util.Map.of(tested, Set.of(MONDAY)));
            List<Week> weeks = PlanWriter.write(after);
            assertThat(weeks.get(0).sessions()).as("%s", sport).noneMatch(one -> PlanTests.Test.is(one.workout()))
                    .isNotEmpty();
            assertThat(PlanWriter.write(new PlanWriter.Spec(spec.purpose(), sport, null, MONDAY, MONDAY.plusDays(2),
                    spec.end(), null, 4, Set.of(), Set.of(), spec.weeklyKm(), spec.flatPace(), false)).get(0).sessions())
                    .as("%s: senza il test fatto, si rimette", sport).anyMatch(one -> PlanTests.Test.is(one.workout()));
        }
    }

    @Test
    @DisplayName("una gara di un'altra distanza: libera la gara e i due giorni prima, e niente dopo")
    void theRaceWeekIsLight() {
        LocalDate race = MONDAY.plusWeeks(9).plusDays(5);
        for (SportType sport : DISCIPLINES) {
            var spec = new PlanWriter.Spec(PlanPurpose.RACE, sport, null, MONDAY, MONDAY, race, race, 5, Set.of(),
                    Set.of(), new BigDecimal("30"), 270, false);
            List<Week> weeks = PlanWriter.write(spec);
            Week last = weeks.get(weeks.size() - 1);
            assertThat(last.load()).isEqualTo(Load.RACE_WEEK);
            assertThat(last.sessions()).as("%s", sport).hasSizeLessThanOrEqualTo(2)
                    .allSatisfy(one -> {
                        assertThat(one.workout()).isEqualTo(Workout.PRE_RACE);
                        assertThat(one.day()).isBefore(race.minusDays(2));
                    });
        }
    }

    @Test
    @DisplayName("un piano riscritto a meta' settimana non scrive nel passato, e il test resta nella prima")
    void aRewriteStartsToday() {
        LocalDate thursday = MONDAY.plusDays(3);
        var spec = new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, thursday, thursday,
                thursday.plusWeeks(8), null, 4, Set.of(), Set.of(), new BigDecimal("30"), 270, false);
        List<Week> weeks = PlanWriter.write(spec);
        assertThat(all(weeks)).allSatisfy(one -> assertThat(one.day()).isAfterOrEqualTo(thursday));
        assertThat(weeks.get(0).sessions()).anyMatch(one -> one.workout() == Workout.RUN_TEST);
    }

    @Test
    @DisplayName("uno sport che non e' di Myono: la famiglia dallo sport scritto, le sue sedute, e la palestra e la corsa che lo preparano")
    void anotherSportIsSupported() {
        assertThat(PlanWriter.Family.of("Padel")).isEqualTo(PlanWriter.Family.RACKET);
        assertThat(PlanWriter.Family.of("calcetto con gli amici")).isEqualTo(PlanWriter.Family.TEAM);
        assertThat(PlanWriter.Family.of("Muay Thai")).isEqualTo(PlanWriter.Family.COMBAT);
        assertThat(PlanWriter.Family.of("Arrampicata")).isEqualTo(PlanWriter.Family.MOUNTAIN);
        assertThat(PlanWriter.Family.of("ciclismo su strada")).isEqualTo(PlanWriter.Family.ENDURANCE);
        assertThat(PlanWriter.Family.of("qualcosa di nuovo")).as("quello che non si riconosce")
                .isEqualTo(PlanWriter.Family.ENDURANCE);

        List<Week> weeks = PlanWriter.write(spec(PlanPurpose.IMPROVE_SPORT, null, 7, 8));
        assertThat(all(weeks)).allSatisfy(one -> assertThat(one.workout().name()).matches("SUPPORT_.*|OTHER_TEST|OTHER_OWN"));
        // The times on the tile are the sport's own (12/12, Luca): two times are the mock's week, the sport twice, a gym and
        // a run that prepare it.
        List<Week> four = PlanWriter.write(spec(PlanPurpose.IMPROVE_SPORT, null, 2, 8));
        assertThat(four.get(1).sessions()).extracting(Session::workout).containsExactlyInAnyOrder(Workout.OTHER_OWN,
                Workout.SUPPORT_POWER, Workout.SUPPORT_RUN, Workout.OTHER_OWN);
        assertThat(four.get(1).sessions()).filteredOn(one -> one.workout() == Workout.OTHER_OWN)
                .allSatisfy(one -> assertThat(one.sport()).isEqualTo(SportType.OTHER));
        assertThat(four.get(1).sessions()).filteredOn(one -> one.workout() == Workout.SUPPORT_RUN)
                .allSatisfy(one -> assertThat(one.sport()).isEqualTo(SportType.RUNNING));
        assertThat(PlanWriter.write(spec(PlanPurpose.IMPROVE_SPORT, null, 4, 8)).get(1).sessions())
                .extracting(Session::workout).as("four times: the sport four times and a gym")
                .containsExactlyInAnyOrder(Workout.OTHER_OWN, Workout.OTHER_OWN, Workout.OTHER_OWN, Workout.OTHER_OWN,
                        Workout.SUPPORT_POWER);
        assertThat(PlanWriter.write(spec(PlanPurpose.IMPROVE_SPORT, null, 1, 8)).get(1).sessions())
                .extracting(Session::workout).as("once: the sport, a gym and a run")
                .containsExactlyInAnyOrder(Workout.OTHER_OWN, Workout.SUPPORT_POWER, Workout.SUPPORT_RUN);
        // The weeks are not alike (12/12, «non c'è un minimo di variabilità»): the run turns over three kinds of work, the
        // gym over two cards.
        List<Object> runs = four.stream().flatMap(week -> week.sessions().stream())
                .filter(one -> one.workout() == Workout.SUPPORT_RUN).map(one -> one.args().get(1)).distinct().toList();
        assertThat(runs).hasSize(PlanWriter.RUN_TURNS);
        List<Object> gyms = four.stream().flatMap(week -> week.sessions().stream())
                .filter(one -> one.workout() == Workout.SUPPORT_POWER).map(one -> one.args().get(1)).distinct().toList();
        assertThat(gyms).hasSize(PlanWriter.POWER_TURNS);
        // Il test anche per gli sport senza un test loro (03/11, Luca: «Test e carta test devono esserci per tutte le
        // discipline disponibili nei piani»): venti minuti a tutta nel proprio sport, la prima settimana e l'ultima.
        assertThat(weeks.get(0).sessions()).anyMatch(one -> one.workout() == PlanWriter.Workout.OTHER_TEST);
        assertThat(weeks.get(7).sessions()).anyMatch(one -> one.workout() == PlanWriter.Workout.OTHER_TEST);
    }

    @Test
    @DisplayName("ogni nota sta nei trecento caratteri, e si legge: in italiano e in inglese, senza segnaposti")
    void everyNoteFitsAndReads() {
        ResourceBundleMessageSource words = new ResourceBundleMessageSource();
        words.setBasename("messages");
        words.setDefaultEncoding("UTF-8");
        words.setFallbackToSystemLocale(false);
        PlanCalendar calendar = new PlanCalendar(mock(MacroCycleRepository.class), mock(MacroCycleService.class),
                mock(PlannedSessionRepository.class), mock(PlannedSessionService.class),
                mock(UserDisciplineRepository.class), mock(app.myono.repository.MacroCycleDayRepository.class),
                mock(TrainingPlanService.class),
                mock(AthleteClock.class), words, mock(SessionLoads.class), mock(app.myono.repository.UserAccountRepository.class),
                mock(app.myono.repository.MacroCycleCardRepository.class), mock(PlanTests.class));
        Set<Workout> seen = EnumSet.noneOf(Workout.class);
        for (PlanWriter.Spec spec : everyPlan()) {
            for (Session one : all(PlanWriter.write(spec))) {
                seen.add(one.workout());
                for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
                    String note = calendar.note(one.workout(), one.args(), locale);
                    assertThat(note).as("%s %s", one.workout(), locale)
                            .doesNotStartWith("planWorkout").doesNotContain("{").doesNotContain("''")
                            .doesNotContain("station.any").contains(" · ");
                    assertThat(note.length()).as("%s %s: %s", one.workout(), locale, note)
                            .isLessThanOrEqualTo(PlanCalendar.MOST_NOTE);
                }
            }
        }
        // Le due che scrive solo il blocco di maratona, mezza e Hyrox, con le sue parole (PlanCalendar.noteFor).
        seen.add(Workout.RUN_STRENGTH);
        assertThat(calendar.note(Workout.RUN_STRENGTH, List.of(45), Locale.ITALIAN)).startsWith("Forza per la corsa");
        // The medium-long run from 40 km a week (these plans run 30) and the long run with a race-pace finish, which only a
        // race block writes (20/12); and the recovery run with its race block's words.
        for (var race : java.util.Map.of(Workout.RUN_RECOVERY, List.<Object>of(8, "6:15"),
                Workout.RUN_MEDIUM, List.<Object>of(16, "6:00"),
                Workout.RUN_LONG_FINISH, List.<Object>of(28, "6:10", 10, "5:25")).entrySet()) {
            seen.add(race.getKey());
            for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
                String note = calendar.note(race.getKey(), race.getValue(), locale);
                assertThat(note).as("%s %s", race.getKey(), locale).doesNotStartWith("planWorkout")
                        .doesNotContain("{").doesNotContain("''").contains(" · ");
                assertThat(note.length()).isLessThanOrEqualTo(PlanCalendar.MOST_NOTE);
            }
        }
        // Le due metà della pesante, che scrive solo il piano di più discipline (MixedWeeks.split, 31/10): con gli argomenti
        // della pesante, minuti e serie.
        for (Workout half : List.of(Workout.GYM_HEAVY_LOWER, Workout.GYM_HEAVY_UPPER)) {
            seen.add(half);
            for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
                String note = calendar.note(half, List.of(60, 4), locale);
                assertThat(note).as("%s %s", half, locale).doesNotStartWith("planWorkout").doesNotContain("{")
                        .doesNotContain("''").contains(" · ");
                assertThat(note.length()).isLessThanOrEqualTo(PlanCalendar.MOST_NOTE);
            }
        }
        assertThat(seen).as("nessuna seduta del catalogo e' morta").containsExactlyInAnyOrder(Workout.values());
    }
}
