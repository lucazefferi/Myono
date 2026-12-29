package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import app.myono.TestJson;
import app.myono.dto.DisciplineMix;
import app.myono.dto.GymBrief;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanWishes;
import app.myono.model.GymPlace;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;

/**
 * Le parole dell'atleta cambiano le settimane del piano (05/11, Luca: <i>«deve essere proprio solo un riquadro in cui l'utente può
 * scrivere cose e la creazione del piano le tiene in considerazione»</i>, con «domenica sempre corsa, lunedì sempre palestra,
 * mai attività pesanti al giovedì»). Il modello legge le parole in un elenco chiuso ({@link PlanNoteReader#parse}), e
 * {@link MixedWeeks} dispone ogni settimana rispettandolo.
 */
class TheNoteShapesThePlanWeeksTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);
    private static final DisciplineMix MIX = DisciplineMix.read("RUNNING:2,STRENGTH:2,SWIMMING:1");
    private static final List<SportType> RUN_AND_GYM = List.of(SportType.RUNNING, SportType.STRENGTH);
    private static final PlanWishes LUCA = new PlanWishes(Set.of(),
            Map.of(DayOfWeek.SUNDAY, SportType.RUNNING, DayOfWeek.MONDAY, SportType.STRENGTH), Set.of(DayOfWeek.THURSDAY));

    private static PlanWriter.Spec spec() {
        return new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(8).minusDays(1), null, 5, EnumSet.noneOf(DayOfWeek.class), Set.of(), new BigDecimal("25"),
                330, false);
    }

    private static PlanWriter.Session on(MixedWeeks.Week week, DayOfWeek day) {
        return week.sessions().stream().map(MixedWeeks.Placed::session).filter(one -> one.day().getDayOfWeek() == day)
                .findFirst().orElse(null);
    }

    @Test
    @DisplayName("domenica corsa, lunedì palestra, giovedì niente di duro: ogni settimana")
    void everyWeekKeepsTheWords() {
        List<MixedWeeks.Week> weeks = MixedWeeks.write(spec(), MIX, new MixedWeeks.Extras(List.of(), false, List.of(), LUCA));

        assertThat(weeks).hasSize(8);
        for (MixedWeeks.Week week : weeks) {
            assertThat(on(week, DayOfWeek.SUNDAY)).as("settimana " + week.number() + ", domenica").isNotNull()
                    .extracting(PlanWriter.Session::sport).isEqualTo(SportType.RUNNING);
            assertThat(on(week, DayOfWeek.MONDAY)).as("settimana " + week.number() + ", lunedì").isNotNull()
                    .extracting(PlanWriter.Session::sport).isEqualTo(SportType.STRENGTH);
            PlanWriter.Session thursday = on(week, DayOfWeek.THURSDAY);
            assertThat(thursday == null || !thursday.workout().hard())
                    .as("settimana " + week.number() + ", giovedì: " + (thursday == null ? "-" : thursday.workout())).isTrue();
            assertThat(week.sessions()).as("settimana " + week.number() + ": le volte di sempre").hasSize(5);
        }
    }

    /** Corsa e palestra tre volte, la domenica libera: il piano di Luca del 07/11. */
    private static PlanWriter.Spec sixDays() {
        return new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(8).minusDays(1), null, 6, EnumSet.of(DayOfWeek.SUNDAY), Set.of(), new BigDecimal("25"),
                330, false);
    }

    private static void noTwoAlikeInARow(List<MixedWeeks.Week> weeks) {
        for (MixedWeeks.Week week : weeks) {
            List<PlanWriter.Session> days = week.sessions().stream().map(MixedWeeks.Placed::session)
                    .sorted(java.util.Comparator.comparing(PlanWriter.Session::day)).toList();
            for (int i = 1; i < days.size(); i++) {
                PlanWriter.Session before = days.get(i - 1);
                PlanWriter.Session today = days.get(i);
                assertThat(before.day().plusDays(1).equals(today.day()) && before.sport() == today.sport())
                        .as("settimana " + week.number() + ": " + before.sport() + " il " + before.day() + " e il giorno dopo")
                        .isFalse();
            }
        }
    }

    @Test
    @DisplayName("«Mai» due attività uguali di fila vale anche per la corsa, non solo per la palestra")
    void neverTwoRunsInARow() {
        // Luca, 07/11, con il calendario: «non deve mettere sedute vicine, invece mette corsa al test e il giorno dopo corsa».
        DisciplineMix mix = DisciplineMix.read("RUNNING:3,STRENGTH:3");
        noTwoAlikeInARow(MixedWeeks.write(sixDays(), mix, new MixedWeeks.Extras(List.of(), false, List.of(), null, true)));
    }

    @Test
    @DisplayName("e lo stesso quando lo scrive nel riquadro: «mai due sedute uguali di fila»")
    void theBoxSaysNeverTwoInARow() {
        DisciplineMix mix = DisciplineMix.read("RUNNING:3,STRENGTH:3");
        PlanWishes apart = new PlanWishes(Set.of(), Map.of(), Set.of(), true, false);
        noTwoAlikeInARow(MixedWeeks.write(sixDays(), mix, new MixedWeeks.Extras(List.of(), false, List.of(), apart)));
        assertThat(PlanWishes.read(apart.column()).apart()).as("si salva con il piano").isTrue();
    }

    @Test
    @DisplayName("senza le parole le settimane sono un'altra cosa: la regola non è verde per caso")
    void withoutTheWordsTheWeeksDiffer() {
        List<MixedWeeks.Week> weeks = MixedWeeks.write(spec(), MIX);

        assertThat(weeks).anyMatch(week -> {
            PlanWriter.Session sunday = on(week, DayOfWeek.SUNDAY);
            PlanWriter.Session monday = on(week, DayOfWeek.MONDAY);
            PlanWriter.Session thursday = on(week, DayOfWeek.THURSDAY);
            return sunday == null || sunday.sport() != SportType.RUNNING || monday == null
                    || monday.sport() != SportType.STRENGTH || thursday != null && thursday.workout().hard();
        });
    }

    @Test
    @DisplayName("la risposta del modello resta nel vocabolario: giorni veri, discipline del piano, un giorno «no» vince")
    void theReplyStaysInsideTheList() {
        PlanNoteReader reader = new PlanNoteReader(mock(CoachClient.class), mock(AiBudgetGuard.class),
                TestJson.mapper());

        PlanWishes read = reader.parse("""
                {"off":["wednesday","someday"],
                 "sports":[{"day":"sunday","sport":"running"},{"day":"monday","sport":"swimming"},
                           {"day":"wednesday","sport":"strength"},{"day":"friday","sport":"strength"}],
                 "easy":["thursday","wednesday"]}""", List.of(SportType.RUNNING, SportType.STRENGTH)).wishes();

        assertThat(read.off()).containsExactly(DayOfWeek.WEDNESDAY);
        assertThat(read.sports()).as("il nuoto non è del piano, il mercoledì è un giorno «no»")
                .isEqualTo(Map.of(DayOfWeek.SUNDAY, SportType.RUNNING, DayOfWeek.FRIDAY, SportType.STRENGTH));
        assertThat(read.easy()).containsExactly(DayOfWeek.THURSDAY);
        assertThat(reader.parse("non è JSON", List.of(SportType.RUNNING)).failed()).as("una risposta rotta si dice, non è «niente»").isTrue();
    }

    /** A tester, 29/12: three cards said on their weekdays were in the calendar on others. */
    @Test
    @DisplayName("«lunedì la scheda A»: la scheda dell'atleta con quel nome, comunque sia scritto; quello che non è una sua è il tema di quella di Myono")
    void theCardOfADayIsRead() {
        PlanNoteReader reader = new PlanNoteReader(mock(CoachClient.class), mock(AiBudgetGuard.class), TestJson.mapper());
        java.util.UUID legs = java.util.UUID.randomUUID();
        java.util.UUID push = java.util.UUID.randomUUID();
        Map<String, java.util.UUID> theirs = Map.of("Scheda A – Gambe", legs, "Spinta più", push);
        String reply = """
                {"off":["sunday"],"cards":[{"day":"monday","what":"scheda a - gambe"},{"day":"monday","what":"petto"},
                 {"day":"wednesday","what":"  schiena\\n e bicipiti "},{"day":"sunday","what":"Spinta più"},{"day":"someday","what":"gambe"},
                 {"day":null,"what":"SPINTA PIU"},{"day":"friday","what":""}]}""";

        PlanNoteReader.Read read = reader.parse(reply, List.of(SportType.RUNNING, SportType.STRENGTH), theirs);

        app.myono.dto.GymDays gym = read.change().gymDays();
        assertThat(gym.cards()).as("la prima parola su un giorno vale, e un giorno «no» non ha una scheda").isEqualTo(Map.of(DayOfWeek.MONDAY, legs));
        assertThat(gym.asked()).isEqualTo(Map.of(DayOfWeek.WEDNESDAY, "schiena e bicipiti"));
        assertThat(gym.anyDay()).as("nominata senza un giorno").containsExactly(push);
        assertThat(read.change().on()).as("il giorno detto c'è, anche se non era spuntato").contains(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY);
        assertThat(reader.parse(reply, List.of(SportType.RUNNING), theirs).change().gymDays())
                .as("un piano senza palestra non ha schede").isEqualTo(app.myono.dto.GymDays.NONE);
    }

    @Test
    @DisplayName("«mai due sedute uguali di fila» e «parto dalla prossima settimana» si leggono anche loro")
    void apartAndNextWeekAreRead() {
        PlanNoteReader reader = new PlanNoteReader(mock(CoachClient.class), mock(AiBudgetGuard.class),
                TestJson.mapper());

        PlanWishes read = reader.parse("""
                {"off":[],"sports":[],"easy":[],"apart":true,"nextWeek":true}""", List.of(SportType.RUNNING)).wishes();
        assertThat(read.apart()).isTrue();
        assertThat(read.nextWeek()).isTrue();
        assertThat(read.isEmpty()).isFalse();
        assertThat(PlanNoteReader.instructions(List.of(SportType.RUNNING))).contains("\"apart\"").contains("\"nextWeek\"");
        assertThat(PlanWishes.read(read.column()).nextWeek()).as("la partenza vale alla creazione, non si salva").isFalse();
    }

    @Test
    @DisplayName("il piano tiene le regole nella sua colonna, senza i giorni «no», e le rilegge uguali")
    void theColumnKeepsThem() {
        PlanWishes withOff = new PlanWishes(Set.of(DayOfWeek.MONDAY), LUCA.sports(), LUCA.easy());

        String column = withOff.withoutOff().column();
        assertThat(column).isEqualTo("MONDAY=STRENGTH;THURSDAY=EASY;SUNDAY=RUNNING").hasSizeLessThan(PlanWishes.COLUMN);
        assertThat(PlanWishes.read(column)).isEqualTo(LUCA);
        assertThat(PlanWishes.read("MONDAY=NOT_A_SPORT;NOTADAY=EASY")).isEqualTo(PlanWishes.NONE);
        assertThat(PlanWishes.NONE.column()).isNull();
    }

    /** Con mercoledì e sabato «no», come il piano di Luca del 16/12, con «Domenica mai palestra». */
    private static PlanWriter.Spec fiveDays() {
        return new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(8).minusDays(1), null, 5, EnumSet.of(DayOfWeek.WEDNESDAY, DayOfWeek.SATURDAY), Set.of(),
                new BigDecimal("25"), 330, false);
    }

    @Test
    @DisplayName("«Domenica mai palestra»: la domenica resta un giorno d'allenamento, mai con la palestra")
    void neverGymOnSunday() {
        // One run and three gyms (28/12): with two runs the long one has the Sunday, and the rule would have nothing to move.
        DisciplineMix mix = DisciplineMix.read("RUNNING:1,STRENGTH:3");
        PlanWishes noGymOnSunday = new PlanWishes(Set.of(), Map.of(), Set.of(), false, false,
                Map.of(DayOfWeek.SUNDAY, Set.of(SportType.STRENGTH)));

        List<MixedWeeks.Week> without = MixedWeeks.write(fiveDays(), mix);
        assertThat(without).as("senza la regola la palestra cade di domenica: la prova non è verde per caso")
                .anyMatch(week -> on(week, DayOfWeek.SUNDAY) != null
                        && on(week, DayOfWeek.SUNDAY).sport() == SportType.STRENGTH);

        List<MixedWeeks.Week> weeks = MixedWeeks.write(fiveDays(), mix,
                new MixedWeeks.Extras(List.of(), false, List.of(), noGymOnSunday));
        for (MixedWeeks.Week week : weeks) {
            PlanWriter.Session sunday = on(week, DayOfWeek.SUNDAY);
            assertThat(sunday == null || sunday.sport() != SportType.STRENGTH)
                    .as("settimana " + week.number() + ", domenica: " + (sunday == null ? "-" : sunday.sport())).isTrue();
            assertThat(week.sessions()).as("settimana " + week.number() + ": le volte di sempre").hasSize(4);
        }
    }

    @Test
    @DisplayName("il modello dice «mai» con un giorno e una disciplina del piano, e la colonna lo tiene")
    void neverIsReadAndKept() {
        PlanNoteReader reader = new PlanNoteReader(mock(CoachClient.class), mock(AiBudgetGuard.class),
                TestJson.mapper());

        PlanWishes read = reader.parse("""
                {"off":["monday"],"sports":[{"day":"sunday","sport":"strength"}],
                 "never":[{"day":"sunday","sport":"strength"},{"day":"monday","sport":"running"},
                          {"day":"friday","sport":"swimming"}],"easy":[]}""",
                List.of(SportType.RUNNING, SportType.STRENGTH)).wishes();

        assertThat(read.never()).as("il lunedì è «no», il nuoto non è del piano")
                .isEqualTo(Map.of(DayOfWeek.SUNDAY, Set.of(SportType.STRENGTH)));
        assertThat(read.sports()).as("«mai» vince su «sempre» nello stesso giorno").isEmpty();
        assertThat(PlanNoteReader.instructions(List.of(SportType.RUNNING))).contains("\"never\"").contains("Domenica mai palestra");
        assertThat(PlanWishes.read(read.withoutOff().column())).isEqualTo(read.withoutOff());
        assertThat(read.withoutOff().column()).isEqualTo("SUNDAY!=STRENGTH");
    }

    /** «Cambia qualcosa» (28/12): with any one key unread, the athlete paid for a reading that changed nothing. */
    @Test
    @DisplayName("ogni chiave di «Cambia qualcosa» arriva al piano: i giorni, le volte, i minuti, le settimane, i chilometri, dove, la palestra")
    void everyKeyOfAChangeIsRead() {
        PlanNoteReader reader = new PlanNoteReader(mock(CoachClient.class), mock(AiBudgetGuard.class), TestJson.mapper());
        PlanNoteReader.Read read = reader.parse("""
                {"off":["monday"],"on":["saturday","monday"],"sports":[{"day":"sunday","sport":"running"}],"never":[],"easy":[],
                 "apart":false,"nextWeek":false,"runs":[],"total":4,"times":[{"sport":"running","times":3},{"sport":"strength","times":1}],
                 "minutes":45,"weeks":8,"km":40,"place":"home_dumbbells","gym":true,"left":false}""", RUN_AND_GYM);
        assertThat(read.change()).as("la domenica della corsa è un giorno in più, il lunedì tolto no").isEqualTo(new PlanChange(
                Set.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), 4, Map.of(SportType.RUNNING, 3, SportType.STRENGTH, 1), 45, 8,
                GymPlace.HOME_DUMBBELLS, true, 40));
        assertThat(read.left()).as("capito tutto").isFalse();
        PlanNoteReader.Read none = reader.parse("""
                {"off":[],"on":[],"sports":[],"total":0,"times":[],"minutes":null,"weeks":null,"km":0,"place":null,"gym":false,"left":false}""",
                RUN_AND_GYM);
        assertThat(none.nothing()).isTrue();
        assertThat(none.left()).as("zero e null sono «niente», non una richiesta lasciata fuori").isFalse();
    }

    /** «Togli la palestra e corri quattro volte» became four runs beside the same gym, without a word. */
    @Test
    @DisplayName("quello che il piano non può prendere non entra, e la lettura lo dice: sei corse, uno sport che non c'è, un numero fuori misura")
    void whatIsOutOfRangeIsLeftAndSaid() {
        PlanNoteReader reader = new PlanNoteReader(mock(CoachClient.class), mock(AiBudgetGuard.class), TestJson.mapper());
        for (String asked : List.of("\"times\":[{\"sport\":\"running\",\"times\":" + (DisciplineMix.MOST_PER_DISCIPLINE + 1) + "}]",
                "\"times\":[{\"sport\":\"strength\",\"times\":0}]", "\"times\":[{\"sport\":\"swimming\",\"times\":2}]",
                "\"sports\":[{\"day\":\"sunday\",\"sport\":\"swimming\"}]", "\"never\":[{\"day\":\"someday\",\"sport\":\"running\"}]",
                "\"total\":" + (GymBrief.MOST_DAYS + 1), "\"minutes\":50", "\"weeks\":" + (PlanBookService.MOST_WEEKS + 1), "\"weeks\":1",
                "\"km\":400", "\"place\":\"the park\"", "\"left\":true")) {
            PlanNoteReader.Read read = reader.parse("{" + asked + "}", RUN_AND_GYM);
            assertThat(read.nothing()).as(asked + ": niente di preso").isTrue();
            assertThat(read.left()).as(asked + ": e si dice").isTrue();
        }
    }

    /** «Una corsa in meno» and «più corte» are counted from the plan the athlete sees: without it the number is a guess. */
    @Test
    @DisplayName("chi legge le parole ha davanti il piano com'è, e la spiegazione di ogni chiave con cui può rispondere")
    void theReaderSeesThePlanAsItIs() {
        List<Prompt> sent = new ArrayList<>();
        ChatModel model = prompt -> {
            sent.add(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage("{\"total\":2}"))));
        };
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(ChatClient.builder(model).build()));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), any())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        PlanNoteReader.Now now = new PlanNoteReader.Now(RUN_AND_GYM, List.of(new DisciplineMix.Part(SportType.RUNNING, 2),
                new DisciplineMix.Part(SportType.STRENGTH, 1)), null, Set.of(DayOfWeek.FRIDAY, DayOfWeek.MONDAY), 45, 12);

        PlanNoteReader.Read read = new PlanNoteReader(coach, budget, TestJson.mapper()).read(UUID.randomUUID(), now, "un allenamento in meno");

        assertThat(read.change().total()).isEqualTo(2);
        assertThat(sent).as("una lettura sola").hasSize(1);
        assertThat(sent.get(0).getUserMessage().getText()).contains("running strength").contains("trains on monday friday")
                .contains("running 2 a week").contains("strength 1 a week").contains("45 minutes").contains("12 weeks")
                .contains("un allenamento in meno");
        for (String key : List.of("off", "on", "sports", "never", "easy", "apart", "nextWeek", "runs", "total", "times", "km", "minutes", "weeks",
                "place", "gym", "left")) {
            assertThat(sent.get(0).getSystemMessage().getText()).as(key).contains("\"" + key + "\":").contains("- \"" + key + "\": ");
        }
        assertThat(PlanNoteReader.thePlan(new PlanNoteReader.Now(List.of(SportType.OTHER), List.of(new DisciplineMix.Part(SportType.OTHER, 2)),
                "Calcio", Set.of(DayOfWeek.MONDAY), 60, null))).as("uno sport scritto a mano ha il suo nome, e verso una gara non ci sono settimane")
                .contains("other (Calcio)").contains("other 2 a week").doesNotContain("weeks long");
    }

    private static String doc(String name) throws java.io.IOException {
        return Files.readString(Path.of("docs/prodotto/allenamento", name)).replace("\r\n", "\n").strip();
    }

    @Test
    @DisplayName("a plan that runs reads its box with the guide's core and running module, as they are in docs/")
    void theGuideIsInThePromptOfAPlanThatRuns() throws java.io.IOException {
        String running = PlanNoteReader.instructions(List.of(SportType.RUNNING, SportType.STRENGTH));
        String trail = PlanNoteReader.instructions(List.of(SportType.TRAIL));

        assertThat(running).as("the text the team edits is the text the model reads (pom.xml puts it in the jar)")
                .contains(doc("CORE.md")).contains(doc("MODULO-CORSA.md")).contains("\"runs\"");
        assertThat(trail).contains(doc("CORE.md")).contains(doc("MODULO-CORSA.md"));
        assertThat(running.indexOf(doc("CORE.md"))).as("the guide first, the answer's shape after it")
                .isLessThan(running.indexOf("ANSWER WITH JSON AND NOTHING ELSE"));
        assertThat(PlanNoteReader.instructions(List.of(SportType.STRENGTH, SportType.SWIMMING)))
                .as("without running or trail, the shortest prompt: no guide, no hard runs")
                .doesNotContain("MYONO — CORE DI PIANIFICAZIONE").doesNotContain("MODULO CORSA").doesNotContain("\"runs\"")
                .contains("ANSWER WITH JSON AND NOTHING ELSE");
    }

    @Test
    @DisplayName("the hard runs asked by name are read in their turn, and only for a plan that runs")
    void theHardRunsAreReadInTheirTurn() {
        PlanNoteReader reader = new PlanNoteReader(mock(CoachClient.class), mock(AiBudgetGuard.class),
                TestJson.mapper());
        String reply = """
                {"off":[],"sports":[],"easy":[],"runs":["threshold","intervals","sprint","hills","fartlek","threshold"]}""";

        PlanWishes read = reader.parse(reply, List.of(SportType.RUNNING, SportType.STRENGTH)).wishes();
        assertThat(read.runs()).as("a kind that is not ours goes, and a turn is at most four").containsExactly(
                PlanWishes.HardRun.THRESHOLD, PlanWishes.HardRun.INTERVALS, PlanWishes.HardRun.HILLS,
                PlanWishes.HardRun.FARTLEK);
        assertThat(read.isEmpty()).isFalse();
        assertThat(reader.parse(reply, List.of(SportType.STRENGTH)).wishes().runs()).as("a gym plan has no hard runs").isEmpty();

        PlanWishes asked = new PlanWishes(Set.of(), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of(), false, false,
                Map.of(), List.of(PlanWishes.HardRun.THRESHOLD, PlanWishes.HardRun.THRESHOLD, PlanWishes.HardRun.INTERVALS));
        assertThat(asked.column()).as("first in the column, so a long list of days never pushes it out")
                .isEqualTo("RUNS=THRESHOLD,THRESHOLD,INTERVALS;SUNDAY=RUNNING");
        assertThat(PlanWishes.read(asked.column())).isEqualTo(asked);
        assertThat(PlanWishes.read("RUNS=THRESHOLD,GONE;SUNDAY=RUNNING").runs())
                .as("a kind no longer there goes, the rest of the turn stays").containsExactly(PlanWishes.HardRun.THRESHOLD);
    }

    /** The hard runs of a week, by day. */
    private static List<PlanWriter.Workout> hardRuns(List<PlanWriter.Session> sessions) {
        return sessions.stream().filter(one -> PlanWriter.HARD_RUNS.contains(one.workout()))
                .sorted(java.util.Comparator.comparing(PlanWriter.Session::day)).map(PlanWriter.Session::workout).toList();
    }

    @Test
    @DisplayName("«alterna una settimana soglia e una settimana ripetute»: the plan's hard runs take that turn, and no other")
    void thePlanTakesTheTurnAsked() {
        PlanWriter.Spec asked = spec().withHardRuns(PlanWriter.hardRunsOf(
                List.of(PlanWishes.HardRun.THRESHOLD, PlanWishes.HardRun.INTERVALS)));

        List<PlanWriter.Workout> own = PlanWriter.write(spec()).stream().flatMap(week -> hardRuns(week.sessions()).stream())
                .toList();
        assertThat(own).as("without the words the plan has its own turn, fartlek too: the test is not green by chance")
                .contains(PlanWriter.Workout.RUN_FARTLEK);

        int weeksWithTwo = 0;
        Set<PlanWriter.Workout> firsts = EnumSet.noneOf(PlanWriter.Workout.class);
        for (PlanWriter.Week week : PlanWriter.write(asked)) {
            List<PlanWriter.Workout> hard = hardRuns(week.sessions());
            assertThat(hard).as("week " + week.number() + ": only the kinds asked, never twice in a week")
                    .allMatch(one -> one == PlanWriter.Workout.RUN_THRESHOLD || one == PlanWriter.Workout.RUN_INTERVALS)
                    .doesNotHaveDuplicates();
            if (hard.size() == 2) {
                weeksWithTwo++;
                firsts.add(hard.get(0));
            }
        }
        assertThat(weeksWithTwo).as("the test weeks aside, every week has both").isGreaterThan(4);
        assertThat(firsts).as("the one that comes first takes turns, hard week after hard week")
                .containsExactlyInAnyOrder(PlanWriter.Workout.RUN_THRESHOLD, PlanWriter.Workout.RUN_INTERVALS);

        // The box's words send a plan through MixedWeeks (PlanCalendar): the turn crosses it too.
        List<MixedWeeks.Week> mixed = MixedWeeks.write(asked, DisciplineMix.read("RUNNING:3,STRENGTH:2"));
        assertThat(mixed.stream().flatMap(week -> hardRuns(week.sessions().stream().map(MixedWeeks.Placed::session)
                .toList()).stream())).as("a mixed plan keeps the turn asked").isNotEmpty()
                .allMatch(one -> one == PlanWriter.Workout.RUN_THRESHOLD || one == PlanWriter.Workout.RUN_INTERVALS)
                .contains(PlanWriter.Workout.RUN_THRESHOLD, PlanWriter.Workout.RUN_INTERVALS);
    }
}
