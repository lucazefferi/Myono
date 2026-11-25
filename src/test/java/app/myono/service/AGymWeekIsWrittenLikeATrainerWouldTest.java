package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Pattern;
import app.myono.dto.GymNeeds;
import app.myono.model.ExerciseLoad;
import app.myono.model.GymExperience;
import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.GymSplit;
import app.myono.model.SportType;
import app.myono.service.GymCandidates.ChosenCard;
import app.myono.service.GymSkeleton.Kind;

/**
 * <b>La settimana in palestra si scrive come la scriverebbe un personal trainer</b> (04/10,
 * `docs/lavoro/CATALOGO-ESERCIZI.md` §5 e §6, lotto 2). Luca: <i>«le schede devono seguire la logica di costruzione che
 * userebbe un PT professionale, tenendo conto anche delle abitudini e del contesto generale dello user»</i>, e
 * <i>«devono tenere conto anche delle varie discipline che abbiamo nella nostra app»</i>.
 *
 * <p>Gli atleti tipo del piano, uno per prova, e per ognuno le regole e non gli esercizi esatti: gli esercizi li
 * sceglie l'ordine del catalogo, che Davide può cambiare, e una prova che li nomina tutti diventerebbe rossa a ogni
 * revisione senza che niente sia sbagliato. Tutto in memoria: niente database, niente modello.
 */
class AGymWeekIsWrittenLikeATrainerWouldTest {

    private static final GymCandidates CANDIDATES = new GymCandidates(new ExerciseCatalog(app.myono.TestJson.mapper()));

    /** La settimana con il primo candidato di ogni spazio: il ripiego senza modello di {@link GymPlanFromCatalog}. */
    private static List<ChosenCard> first(GymNeeds needs) {
        return CANDIDATES.week(needs).stream().map(card -> GymCandidates.pick(card, List.of())).toList();
    }

    private static final Set<Pattern> PUSHES = EnumSet.of(Pattern.HORIZONTAL_PUSH, Pattern.VERTICAL_PUSH);
    private static final Set<Pattern> PULLS = EnumSet.of(Pattern.HORIZONTAL_PULL, Pattern.VERTICAL_PULL);

    private static GymNeeds needs(List<DayOfWeek> days, int minutes, GymFocus focus, GymExperience experience,
            GymPlace place, Map<SportType, Integer> disciplines, SportType goal) {
        return new GymNeeds(days, false, GymSplit.COACH_DECIDES, minutes, focus, experience, place, disciplines, goal,
                false, Set.of(), false, false, Set.of(), false, Set.of(), Set.of());
    }

    private static List<CatalogExercise> exercises(ChosenCard card) {
        return card.exercises().stream().map(GymCandidates.Chosen::exercise).toList();
    }

    /**
     * Ogni scheda ha i suoi spazi della disciplina, e la settimana scritta li riempie tutti con esercizi che la
     * servono: tanti esercizi quanti spazi, e almeno tanti che servono la disciplina quanti sono i suoi spazi.
     */
    private static void everyCardServes(GymNeeds needs, SportType sport, int slotsPerCard) {
        List<GymSkeleton.Card> skeleton = GymSkeleton.of(needs);
        List<ChosenCard> week = first(needs);
        for (int i = 0; i < skeleton.size(); i++) {
            assertThat(skeleton.get(i).slots()).as("%s: gli spazi della disciplina", sport)
                    .filteredOn(slot -> slot.discipline() == sport).hasSize(slotsPerCard);
            assertThat(week.get(i).exercises()).as("%s: ogni spazio riempito", sport)
                    .hasSize(skeleton.get(i).slots().size());
            assertThat(exercises(week.get(i))).as("%s: esercizi che la servono", sport)
                    .filteredOn(exercise -> exercise.serves().contains(sport)).hasSizeGreaterThanOrEqualTo(slotsPerCard);
        }
    }

    private static long count(List<ChosenCard> week, Set<Pattern> patterns) {
        return week.stream().flatMap(card -> exercises(card).stream())
                .filter(exercise -> patterns.contains(exercise.pattern())).count();
    }

    @Test
    @DisplayName("principiante a casa, due giorni: total body A e B, tutto a corpo libero, tecnica semplice, "
            + "e una spinta e una tirata ogni giorno anche senza sbarra")
    void aBeginnerAtHome() {
        List<ChosenCard> week = first(needs(List.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), 45,
                GymFocus.COACH_DECIDES, GymExperience.BEGINNER, GymPlace.BODYWEIGHT, Map.of(), null));

        assertThat(week).extracting(ChosenCard::kind).containsExactly(Kind.FULL_A, Kind.FULL_B);
        for (ChosenCard card : week) {
            assertThat(exercises(card)).as("a corpo libero e semplice")
                    .allMatch(exercise -> exercise.minPlace() == GymPlace.BODYWEIGHT && exercise.technique() == 1);
            assertThat(exercises(card)).as("una spinta").anyMatch(exercise -> PUSHES.contains(exercise.pattern()));
            assertThat(exercises(card)).as("una tirata, o le scapole dove non c'e' una sbarra")
                    .anyMatch(exercise -> PULLS.contains(exercise.pattern())
                            || exercise.pattern() == Pattern.SHOULDER_ISOLATION);
            assertThat(card.exercises().get(0).reps()).as("principiante: 10 sui principali, un numero solo").isEqualTo("10");
        }
    }

    /**
     * Chi corre quattro volte non ha un giorno di sole gambe, il giovedì prima delle ripetute non ha gambe pesanti, e
     * ogni seduta ha qualcosa per la corsa.
     */
    @Test
    @DisplayName("corre quattro volte, palestra due: total body, niente gambe pesanti prima delle ripetute, "
            + "qualcosa per la corsa ogni giorno")
    void aRunner() {
        GymNeeds runner = new GymNeeds(List.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), false, GymSplit.COACH_DECIDES,
                60, GymFocus.COACH_DECIDES, GymExperience.UNDER_TWO_YEARS, GymPlace.FULL_GYM,
                Map.of(SportType.RUNNING, 4), null, false, Set.of(DayOfWeek.THURSDAY), false, false, Set.of(), false,
                Set.of(), Set.of());
        List<ChosenCard> week = first(runner);

        assertThat(week).extracting(ChosenCard::kind).doesNotContain(Kind.LEGS, Kind.LOWER);
        assertThat(exercises(week.get(1))).as("giovedi', il giorno prima delle ripetute")
                .noneMatch(exercise -> exercise.load() == ExerciseLoad.HEAVY_LEGS);
        assertThat(exercises(week.get(0))).as("lunedi' le gambe pesanti ci sono")
                .anyMatch(exercise -> exercise.load() == ExerciseLoad.HEAVY_LEGS);
        everyCardServes(runner, SportType.RUNNING, 1);

        GymNeeds fiveDays = needs(List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY), 60, GymFocus.HYPERTROPHY, GymExperience.OVER_TWO_YEARS,
                GymPlace.FULL_GYM, Map.of(SportType.RUNNING, 3), null);
        assertThat(GymSkeleton.of(fiveDays)).extracting(GymSkeleton.Card::kind).as("mai un giorno di sole gambe")
                .doesNotContain(Kind.LEGS);
    }

    @Test
    @DisplayName("trail, bici, nuoto, OCR: ogni seduta ha un esercizio della disciplina")
    void everyDisciplineGetsItsSpace() {
        for (SportType sport : List.of(SportType.TRAIL, SportType.CYCLING, SportType.SWIMMING, SportType.OCR,
                SportType.WALKING, SportType.HIKING)) {
            everyCardServes(needs(List.of(DayOfWeek.TUESDAY, DayOfWeek.FRIDAY), 60, GymFocus.COACH_DECIDES,
                    GymExperience.UNDER_TWO_YEARS, GymPlace.FULL_GYM, Map.of(sport, 3), null), sport, 1);
        }
        List<ChosenCard> swimmer = first(needs(List.of(DayOfWeek.TUESDAY, DayOfWeek.FRIDAY), 60,
                GymFocus.COACH_DECIDES, GymExperience.UNDER_TWO_YEARS, GymPlace.BASIC_GYM,
                Map.of(SportType.SWIMMING, 3), null));
        assertThat(swimmer).allSatisfy(card -> assertThat(exercises(card)).as("le spalle di chi nuota")
                .anyMatch(exercise -> exercise.pattern() == Pattern.SHOULDER_ISOLATION
                        && exercise.serves().contains(SportType.SWIMMING)));
    }

    /** Hyrox quattro giorni a tre settimane dalla gara: upper/lower, e due stazioni in ogni seduta, dopo i principali. */
    @Test
    @DisplayName("Hyrox, quattro giorni: upper/lower e due esercizi delle stazioni in ogni seduta; "
            + "a due settimane dalla gara, mantenimento")
    void aHyroxAthlete() {
        GymNeeds hyrox = needs(List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
                60, GymFocus.COACH_DECIDES, GymExperience.OVER_TWO_YEARS, GymPlace.FULL_GYM,
                Map.of(SportType.HYROX, 2, SportType.RUNNING, 3), SportType.HYROX);
        List<ChosenCard> week = first(hyrox);

        assertThat(week).extracting(ChosenCard::kind).containsExactly(Kind.UPPER, Kind.LOWER, Kind.UPPER, Kind.LOWER);
        everyCardServes(hyrox, SportType.HYROX, 2);
        assertThat(week.stream().flatMap(card -> exercises(card).stream()))
                .as("le stazioni: slitta, SkiErg, vogatore, wall ball, farmer's walk")
                .filteredOn(exercise -> exercise.pattern() == Pattern.CONDITIONING || exercise.pattern() == Pattern.CARRY)
                .hasSizeGreaterThanOrEqualTo(4);

        GymNeeds soon = new GymNeeds(hyrox.days(), false, GymSplit.COACH_DECIDES, 60, GymFocus.COACH_DECIDES,
                GymExperience.OVER_TWO_YEARS, GymPlace.FULL_GYM, hyrox.disciplines(), SportType.HYROX, true, Set.of(),
                false, false, Set.of(), false, Set.of(), Set.of());
        List<ChosenCard> close = first(soon);
        assertThat(close.get(0).exercises().get(0).sets()).as("una serie in meno sui principali")
                .isEqualTo(week.get(0).exercises().get(0).sets() - 1);
        assertThat(close.get(0).exercises()).as("e un esercizio in meno")
                .hasSizeLessThan(week.get(0).exercises().size());
    }

    /** Nello spazio della disciplina conta quanto l'esercizio è suo: la slitta è dell'Hyrox, un affondo di tutti. */
    @Test
    @DisplayName("nello spazio dell'Hyrox la slitta batte gli affondi")
    void theDisciplineSpaceWantsItsOwnExercise() {
        ExerciseCatalog catalog = new ExerciseCatalog(app.myono.TestJson.mapper());
        GymNeeds hyrox = needs(List.of(DayOfWeek.MONDAY), 60, GymFocus.CONDITIONING, GymExperience.OVER_TWO_YEARS,
                GymPlace.FULL_GYM, Map.of(SportType.HYROX, 2, SportType.RUNNING, 3), SportType.HYROX);
        GymSkeleton.Slot station = new GymSkeleton.Slot(null, CatalogExercise.Role.ACCESSORY, SportType.HYROX, 2,
                "10-15", 60, false);

        assertThat(GymCandidates.score(catalog.find("Sled_Push").orElseThrow(), station, hyrox))
                .isGreaterThan(GymCandidates.score(catalog.find("Barbell_Lunge").orElseThrow(), station, hyrox));
    }

    @Test
    @DisplayName("CrossFit: i sollevamenti tecnici solo a chi si allena da piu' di due anni")
    void theTechnicalLiftsWaitForExperience() {
        GymNeeds expert = needs(List.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), 60,
                GymFocus.CONDITIONING, GymExperience.OVER_TWO_YEARS, GymPlace.FULL_GYM,
                Map.of(SportType.CROSSFIT, 3), SportType.CROSSFIT);
        GymNeeds younger = needs(expert.days(), 60, GymFocus.CONDITIONING, GymExperience.UNDER_TWO_YEARS,
                GymPlace.FULL_GYM, Map.of(SportType.CROSSFIT, 3), SportType.CROSSFIT);

        assertThat(first(expert).stream().flatMap(card -> exercises(card).stream()))
                .anyMatch(exercise -> exercise.technique() == 3);
        assertThat(first(younger).stream().flatMap(card -> exercises(card).stream()))
                .allMatch(exercise -> exercise.technique() <= 2);
    }

    @Test
    @DisplayName("massa, cinque giorni da esperto: alto, basso, spinta, tirata, gambe; 4 x 6-10 sui principali")
    void massFiveDays() {
        GymNeeds mass = needs(List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY), 75, GymFocus.HYPERTROPHY, GymExperience.OVER_TWO_YEARS, GymPlace.FULL_GYM,
                Map.of(), null);
        List<ChosenCard> week = first(mass);

        assertThat(week).extracting(ChosenCard::kind)
                .containsExactly(Kind.UPPER, Kind.LOWER, Kind.PUSH, Kind.PULL, Kind.LEGS);
        assertThat(week.get(0).exercises().get(0)).satisfies(first -> {
            assertThat(first.sets()).isEqualTo(4);
            assertThat(first.reps()).as("massa: 8, un numero solo (14/10)").isEqualTo("8");
            assertThat(first.restSeconds()).as("8 ripetizioni sono forza: 150 (Luca, 02/11)").isEqualTo(150);
        });
        assertThat(count(week, PUSHES)).as("spinta e tirata pari, per le spalle").isEqualTo(count(week, PULLS));
    }

    /** Una spalla da proteggere: niente sopra la testa, e spinta e tirata restano pari. */
    @Test
    @DisplayName("spalla operata: niente sopra la testa, e spinta e tirata pari")
    void aShoulderToProtect() {
        GymNeeds shoulder = new GymNeeds(List.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), false,
                GymSplit.COACH_DECIDES, 60, GymFocus.COACH_DECIDES, GymExperience.UNDER_TWO_YEARS, GymPlace.FULL_GYM,
                Map.of(SportType.SWIMMING, 2), null, false, Set.of(), false, false, Set.of("Barbell_Shrug"), true,
                Set.of(), Set.of());
        List<ChosenCard> week = first(shoulder);

        assertThat(week.stream().flatMap(card -> exercises(card).stream()))
                .noneMatch(exercise -> exercise.pattern() == Pattern.VERTICAL_PUSH
                        || exercise.pattern() == Pattern.VERTICAL_PULL
                        || GymCandidates.OVERHEAD.contains(exercise.id())
                        || exercise.id().equals("Barbell_Shrug"));
        assertThat(count(week, EnumSet.of(Pattern.HORIZONTAL_PUSH)))
                .isEqualTo(count(week, EnumSet.of(Pattern.HORIZONTAL_PULL)));
    }

    /**
     * Lo stesso per chi fa CrossFit da più di due anni e prepara una gara: dal 10/10 il catalogo ha gli strappi, il
     * thruster, i toes to bar e gli altri movimenti che finiscono sopra la testa con uno schema che non è una spinta o
     * una tirata verticale. Il nuotatore qui sopra non li vedrebbe mai: non servono il suo sport.
     */
    @Test
    @DisplayName("spalla da proteggere anche nel CrossFit: niente strappi, thruster o toes to bar")
    void aShoulderToProtectInCrossfit() {
        GymNeeds shoulder = new GymNeeds(List.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), false,
                GymSplit.COACH_DECIDES, 75, GymFocus.COACH_DECIDES, GymExperience.OVER_TWO_YEARS, GymPlace.FULL_GYM,
                Map.of(SportType.CROSSFIT, 4), SportType.CROSSFIT, false, Set.of(), false, false, Set.of(), true,
                Set.of(), Set.of());
        List<ChosenCard> week = first(shoulder);

        assertThat(week.stream().flatMap(card -> exercises(card).stream()))
                .noneMatch(exercise -> exercise.pattern() == Pattern.VERTICAL_PUSH
                        || exercise.pattern() == Pattern.VERTICAL_PULL
                        || GymCandidates.OVERHEAD.contains(exercise.id()))
                .noneMatch(exercise -> List.of("Snatch", "Power_Snatch", "Hang_Snatch", "Clean_and_Jerk",
                        "Overhead_Squat", "Snatch_Balance", "own_thruster", "own_devil_press",
                        "own_dumbbell_snatch", "own_dumbbell_clean_to_overhead", "own_american_swing",
                        "own_overhead_walking_lunge", "own_toes_to_bar").contains(exercise.id()));
    }

    /**
     * Le estensioni dei tricipiti sopra la testa e lo slam con la palla medica portano la spalla in flessione completa
     * sotto carico: fuori, per chi ha una spalla da proteggere (deciso il 10/10, su delega di Luca, dal protocollo per
     * il dolore subacromiale che toglie il lavoro sopra la testa nella prima fase). Il burpee resta: le braccia vanno su
     * solo nel salto, senza carico, e la parte a terra è un piegamento, che a una spalla da proteggere si propone già.
     */
    @Test
    @DisplayName("spalla da proteggere: fra i candidati né le estensioni dei tricipiti sopra la testa né lo slam")
    void noOverheadTricepsOrSlamForAShoulder() {
        GymNeeds shoulder = new GymNeeds(List.of(DayOfWeek.MONDAY), false, GymSplit.COACH_DECIDES, 60,
                GymFocus.HYPERTROPHY, GymExperience.OVER_TWO_YEARS, GymPlace.FULL_GYM, Map.of(), null, false, Set.of(),
                false, false, Set.of(), true, Set.of(), Set.of());
        Set<String> overhead = Set.of("Cable_Rope_Overhead_Triceps_Extension", "Standing_Dumbbell_Triceps_Extension",
                "One-Arm_Medicine_Ball_Slam");
        for (Pattern pattern : List.of(Pattern.TRICEPS, Pattern.POWER)) {
            GymSkeleton.Slot slot = new GymSkeleton.Slot(pattern, CatalogExercise.Role.ACCESSORY, null, 3, "10-12", 60,
                    false);
            assertThat(CANDIDATES.forSlot(slot, shoulder, Set.of())).as(pattern.name())
                    .extracting(CatalogExercise::id).doesNotContainAnyElementsOf(overhead);
        }
        GymNeeds atHome = new GymNeeds(List.of(DayOfWeek.MONDAY), false, GymSplit.COACH_DECIDES, 60,
                GymFocus.CONDITIONING, GymExperience.OVER_TWO_YEARS, GymPlace.BODYWEIGHT, Map.of(), null, false,
                Set.of(), false, false, Set.of(), true, Set.of(), Set.of());
        assertThat(CANDIDATES.forSlot(new GymSkeleton.Slot(Pattern.CONDITIONING, CatalogExercise.Role.ACCESSORY, null, 3,
                "10-12", 60, false), atHome, Set.of())).extracting(CatalogExercise::id)
                .as("il burpee resta, anche con la spalla da proteggere").contains("own_burpee");
    }

    /** Le regole della settimana: lo stesso esercizio non torna in due giorni, e ogni schema principale due volte. */
    @Test
    @DisplayName("la settimana: nessun esercizio in due giorni, squat e stacco due volte, spinta e tirata pari")
    void theWeekRules() {
        List<ChosenCard> week = first(needs(List.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), 60,
                GymFocus.STRENGTH, GymExperience.OVER_TWO_YEARS, GymPlace.FULL_GYM, Map.of(), null));

        List<String> ids = new ArrayList<>();
        week.forEach(card -> exercises(card).forEach(exercise -> ids.add(exercise.id())));
        assertThat(new HashSet<>(ids)).as("nessun esercizio in due giorni").hasSize(ids.size());
        assertThat(count(week, EnumSet.of(Pattern.SQUAT))).isGreaterThanOrEqualTo(2);
        assertThat(count(week, EnumSet.of(Pattern.HINGE))).isGreaterThanOrEqualTo(2);
        assertThat(count(week, PUSHES)).isEqualTo(count(week, PULLS));
        assertThat(week.get(0).exercises().get(0)).as("forza: pochi, pesanti, recuperi lunghi")
                .satisfies(first -> assertThat(first.reps()).isEqualTo("5"));
    }

    @Test
    @DisplayName("i minuti: con 30 si tolgono gli accessori e mai un principale, con 90 c'e' tutto")
    void theMinutes() {
        GymNeeds thirty = needs(List.of(DayOfWeek.MONDAY), 30, GymFocus.HYPERTROPHY, GymExperience.OVER_TWO_YEARS,
                GymPlace.FULL_GYM, Map.of(), null);
        GymNeeds ninety = needs(List.of(DayOfWeek.MONDAY), 90, GymFocus.HYPERTROPHY, GymExperience.OVER_TWO_YEARS,
                GymPlace.FULL_GYM, Map.of(), null);
        GymSkeleton.Card shortDay = GymSkeleton.of(thirty).get(0);
        GymSkeleton.Card longDay = GymSkeleton.of(ninety).get(0);

        assertThat(shortDay.slots()).hasSizeLessThan(longDay.slots().size());
        assertThat(longDay.slots()).hasSize(Kind.FULL_A.patterns().size());
        assertThat(shortDay.slots()).filteredOn(slot -> slot.role() == CatalogExercise.Role.MAIN).hasSize(2);
        assertThat(shortDay.slots().stream().mapToInt(slot -> slot.sets() * (GymSkeleton.WORK_SECONDS
                + slot.restSeconds())).sum())
                .as("dentro ai minuti, riscaldamento escluso")
                .isLessThanOrEqualTo((30 - GymSkeleton.WARM_UP_MINUTES) * 60);
    }

    @Test
    @DisplayName("una scheda sola: total body per tutti i giorni; chi salta spesso ha una seduta piu' corta")
    void oneCardAndAShorterSessionForWhoSkips() {
        // Novanta minuti: con i recuperi della forza (02/11) un'ora toglie gia' un accessorio per i minuti, e la seduta di
        // chi salta spesso non sarebbe piu' corta di quella di tutti.
        GymNeeds one = new GymNeeds(List.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), true, GymSplit.COACH_DECIDES, 90,
                GymFocus.COACH_DECIDES, GymExperience.UNDER_TWO_YEARS, GymPlace.FULL_GYM, Map.of(), null, false,
                Set.of(), false, false, Set.of(), false, Set.of(), Set.of());
        assertThat(GymSkeleton.of(one)).singleElement().satisfies(card -> {
            assertThat(card.kind()).isEqualTo(Kind.FULL_A);
            assertThat(card.days()).containsExactly(DayOfWeek.MONDAY, DayOfWeek.THURSDAY);
        });

        GymNeeds skips = new GymNeeds(one.days(), true, GymSplit.COACH_DECIDES, 90, GymFocus.COACH_DECIDES,
                GymExperience.UNDER_TWO_YEARS, GymPlace.FULL_GYM, Map.of(), null, false, Set.of(), true, false,
                Set.of(), false, Set.of(), Set.of());
        assertThat(GymSkeleton.of(skips).get(0).slots()).hasSize(GymSkeleton.of(one).get(0).slots().size() - 1);
    }

    @Test
    @DisplayName("la divisione scelta dall'atleta si rispetta")
    void theChosenSplitHolds() {
        GymNeeds ppl = new GymNeeds(List.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), false,
                GymSplit.PUSH_PULL_LEGS, 60, GymFocus.COACH_DECIDES, GymExperience.BEGINNER, GymPlace.FULL_GYM,
                Map.of(SportType.RUNNING, 4), null, false, Set.of(), false, false, Set.of(), false, Set.of(), Set.of());

        assertThat(GymSkeleton.of(ppl)).extracting(GymSkeleton.Card::kind)
                .containsExactly(Kind.PUSH, Kind.PULL, Kind.LEGS);
    }

    /**
     * Gli esercizi a un lato (05/10, Luca: «scrivila ora»). Lo spazio a una gamba conta il lavoro di ogni serie due
     * volte, una per lato: nel catalogo 12 esercizi su 13 di quello schema sono a un lato, e lo scheletro conta i
     * minuti prima di sapere quale. Altrove, a pari merito, viene prima l'esercizio a due lati: il tempo contato resta
     * vero, e il lavoro a un lato sta nel suo spazio. Lo spazio della disciplina no: lì un ponte a una gamba per chi
     * corre è proprio quello che serve.
     */
    @Test
    @DisplayName("a un lato: lo spazio a una gamba conta il lavoro due volte, e altrove a pari merito vince il gemello a due lati")
    void oneSideAtATime() {
        GymSkeleton.Slot lunge = new GymSkeleton.Slot(Pattern.SINGLE_LEG, CatalogExercise.Role.ASSISTANCE, null, 3,
                "8-10", 60, false);
        GymSkeleton.Slot squat = new GymSkeleton.Slot(Pattern.SQUAT, CatalogExercise.Role.ASSISTANCE, null, 3,
                "8-10", 60, false);
        assertThat(lunge.seconds()).isEqualTo(3 * (2 * GymSkeleton.WORK_SECONDS + 60));
        assertThat(squat.seconds()).isEqualTo(3 * (GymSkeleton.WORK_SECONDS + 60));

        GymNeeds plain = needs(List.of(DayOfWeek.MONDAY), 60, GymFocus.HYPERTROPHY, GymExperience.UNDER_TWO_YEARS,
                GymPlace.FULL_GYM, Map.of(), null);
        CatalogExercise row = new ExerciseCatalog(app.myono.TestJson.mapper()).find("One-Arm_Dumbbell_Row").orElseThrow();
        CatalogExercise both = new CatalogExercise(row.id() + "_both", row.source(), row.nameIt(), row.nameEn(),
                row.aliases(), row.searchWords(), row.pattern(), row.equipment(), row.level(), row.role(),
                row.technique(), false, row.load(), row.minPlace(), row.serves(), row.dose(), row.cueIt(), row.cueEn(),
                row.primaryMuscles(), row.secondaryMuscles(), false, null);
        GymSkeleton.Slot pull = new GymSkeleton.Slot(Pattern.HORIZONTAL_PULL, row.role(), null, 3, "8-10", 60, false);
        assertThat(GymCandidates.score(both, pull, plain)).isGreaterThan(GymCandidates.score(row, pull, plain));

        GymSkeleton.Slot station = new GymSkeleton.Slot(null, row.role(), SportType.RUNNING, 2, "10-15", 60, false);
        assertThat(GymCandidates.score(row, station, plain)).as("lo spazio della disciplina")
                .isEqualTo(GymCandidates.score(both, station, plain));
        GymSkeleton.Slot oneLeg = new GymSkeleton.Slot(Pattern.SINGLE_LEG, row.role(), null, 3, "8-10", 60, false);
        assertThat(GymCandidates.score(row, oneLeg, plain)).as("lo spazio a una gamba, che è a un lato")
                .isEqualTo(GymCandidates.score(both, oneLeg, plain));
    }

    @Test
    @DisplayName("ogni esercizio che va sopra la testa, nominato a mano, esiste nel catalogo")
    void theOverheadListNamesRealExercises() {
        ExerciseCatalog catalog = new ExerciseCatalog(app.myono.TestJson.mapper());
        assertThat(GymCandidates.OVERHEAD).allMatch(id -> catalog.find(id).isPresent());
    }

    /**
     * Le parole di un nome inglese che dicono «sopra la testa» o «appeso»: lo strappo (non la sua tirata), lo slancio,
     * i trasporti e le estensioni overhead, il thruster, la wall ball, lo slam, il get-up, il windmill, l'halo, le
     * sospensioni, una spinta dopo una girata o un affondo.
     */
    private static final java.util.regex.Pattern SAYS_OVERHEAD = java.util.regex.Pattern.compile(
            "\\b(?:overhead|jerk|windmill|halo|dead hang|hanging|thruster|wall ball|devil press|get up|skierg|slam"
                    + "|toes to bar|american)\\b|\\bsnatch\\b(?! pull)|\\b(?:and|lunge) press\\b");

    /**
     * L'elenco degli esercizi sopra la testa si scrive a mano, e un esercizio dimenticato lì finiva nella scheda di chi
     * ha una spalla da proteggere senza che niente diventasse rosso (24/11: l'affondo con la spinta sopra la testa, nel
     * confronto delle schede prima e dopo i 78 esercizi di RepDB). Un nome che lo dice è una spinta o una tirata
     * verticale, che si tolgono da sole, o sta nell'elenco.
     */
    @Test
    @DisplayName("un esercizio che nel nome va sopra la testa si toglie a chi ha una spalla da proteggere")
    void anExerciseNamedOverheadIsKeptFromAShoulderToProtect() {
        List<String> forgotten = new ArrayList<>();
        for (CatalogExercise exercise : new ExerciseCatalog(app.myono.TestJson.mapper()).all()) {
            if (!exercise.retired() && SAYS_OVERHEAD.matcher(ExerciseCatalog.normalize(exercise.nameEn())).find()
                    && exercise.pattern() != Pattern.VERTICAL_PUSH && exercise.pattern() != Pattern.VERTICAL_PULL
                    && !GymCandidates.OVERHEAD.contains(exercise.id())) {
                forgotten.add(exercise.id());
            }
        }
        assertThat(forgotten).as("da aggiungere a GymCandidates.OVERHEAD").isEmpty();
    }

    /** La guardia sopra prova anche il suo pattern: ogni forma che promette di vedere, e quelle che deve lasciare. */
    @Test
    @DisplayName("il pattern dei nomi sopra la testa vede ogni forma, e lascia la tirata, la girata e le distensioni")
    void theOverheadWordsSeeEverySpelling() {
        for (String name : List.of("Overhead squat", "Split jerk", "Kettlebell windmill", "Kettlebell halo", "Dead hang",
                "Hanging leg raise", "Barbell thruster", "Wall ball", "Devil press", "Turkish get-up", "SkiErg",
                "Medicine ball slam", "Toes to bar", "American kettlebell swing", "Power snatch",
                "Double kettlebell swing snatch", "Clean and press", "Kettlebell lunge press")) {
            assertThat(SAYS_OVERHEAD.matcher(ExerciseCatalog.normalize(name)).find()).as(name).isTrue();
        }
        for (String name : List.of("Snatch pull", "Hang clean", "Barbell bench press", "Kettlebell floor press",
                "Kettlebell Svend press", "Pallof press", "Kettlebell swing", "Face pull")) {
            assertThat(SAYS_OVERHEAD.matcher(ExerciseCatalog.normalize(name)).find()).as(name).isFalse();
        }
    }
    /**
     * Un esercizio chiesto con le parole dell'atleta («mi piace lo stacco rumeno», letto al passo B) passa davanti agli
     * altri del suo schema: la scheda è sua.
     */
    @Test
    @DisplayName("un esercizio chiesto con le sue parole passa davanti agli altri del suo schema")
    void anExerciseAskedForComesFirst() {
        GymNeeds plain = needs(List.of(DayOfWeek.MONDAY), 60, GymFocus.HYPERTROPHY, GymExperience.UNDER_TWO_YEARS,
                GymPlace.FULL_GYM, Map.of(), null);
        GymSkeleton.Slot hinge = GymSkeleton.of(plain).get(0).slots().stream()
                .filter(slot -> slot.pattern() == Pattern.HINGE).findFirst().orElseThrow();
        List<CatalogExercise> before = CANDIDATES.forSlot(hinge, plain, Set.of());
        String asked = before.get(before.size() - 1).id();
        GymNeeds wanting = plain.withWords(Set.of(), false, Set.of(asked));

        assertThat(CANDIDATES.forSlot(hinge, wanting, Set.of()).get(0).id()).isEqualTo(asked);
        assertThat(before.get(0).id()).isNotEqualTo(asked);
    }

    /**
     * Le parole sulla forma della seduta valgono in ogni seduta (Luca, 14/10, con tre schede senza spalle né braccia).
     * Corre tre volte, palestra tre giorni da un'ora, e chiede spalle, addome, bicipiti e tricipiti a ogni seduta, le
     * alzate laterali con e senza cavo, e dieci esercizi almeno: ogni scheda li ha, anche oltre l'ora (la richiesta vince
     * sui minuti), e le due alzate si alternano, una per seduta.
     */
    @Test
    @DisplayName("spalle, addome, bicipiti e tricipiti in ogni seduta, dieci esercizi anche oltre l'ora, alzate alternate")
    void whatTheAthleteAskedForIsInEverySession() {
        GymNeeds plain = needs(List.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY), 60,
                GymFocus.HYPERTROPHY, GymExperience.OVER_TWO_YEARS, GymPlace.FULL_GYM, Map.of(SportType.RUNNING, 3),
                null);
        GymNeeds asked = plain.withWords(Set.of(), false, Set.of("Side_Lateral_Raise", "Cable_Seated_Lateral_Raise"),
                new app.myono.dto.GymWishes(EnumSet.of(Pattern.SHOULDER_ISOLATION, Pattern.CORE, Pattern.BICEPS,
                        Pattern.TRICEPS), List.of(Pattern.SINGLE_LEG), 10));

        List<ChosenCard> week = first(asked);
        assertThat(week).hasSize(3);
        List<String> raises = new ArrayList<>();
        for (ChosenCard card : week) {
            List<Pattern> patterns = exercises(card).stream().map(CatalogExercise::pattern).toList();
            assertThat(patterns).as("%s: quello che ha chiesto in ogni seduta", card.kind())
                    .contains(Pattern.SHOULDER_ISOLATION, Pattern.CORE, Pattern.BICEPS, Pattern.TRICEPS);
            assertThat(card.exercises()).as("%s: dieci esercizi almeno", card.kind()).hasSizeGreaterThanOrEqualTo(10);
            assertThat(patterns.get(patterns.size() - 1)).as("il core chiude la seduta").isEqualTo(Pattern.CORE);
            exercises(card).stream().map(CatalogExercise::id)
                    .filter(id -> id.equals("Side_Lateral_Raise") || id.equals("Cable_Seated_Lateral_Raise"))
                    .forEach(raises::add);
        }
        assertThat(raises).as("un'alzata laterale per seduta, alternate")
                .containsExactly("Side_Lateral_Raise", "Cable_Seated_Lateral_Raise", "Side_Lateral_Raise");
        int seconds = GymSkeleton.of(asked).get(0).slots().stream().mapToInt(GymSkeleton.Slot::seconds).sum();
        assertThat(seconds).as("oltre l'ora scelta: la richiesta vince sui minuti")
                .isGreaterThan((60 - GymSkeleton.WARM_UP_MINUTES) * 60);
        assertThat(first(plain).get(0).exercises()).as("senza parole, lo scheletro di prima").hasSizeLessThan(10);
    }

    /** Un numero solo, mai un intervallo (Luca, 14/10: «le schede proposte devono avere rep fisse, non range 6-10 o 10-15»). */
    @Test
    @DisplayName("ripetizioni, secondi e metri fissi in ogni scopo ed esperienza")
    void everyDoseIsOneNumber() {
        for (GymFocus focus : GymFocus.values()) {
            for (GymExperience experience : GymExperience.values()) {
                GymSkeleton.Dosage dosage = GymSkeleton.dosage(focus, experience);
                assertThat(List.of(dosage.mainReps(), dosage.otherReps())).as("%s %s", focus, experience)
                        .allMatch(reps -> reps.matches("[0-9]+"));
            }
        }
        for (CatalogExercise exercise : new ExerciseCatalog(app.myono.TestJson.mapper()).all()) {
            assertThat(new GymSkeleton.Slot(exercise.pattern(), exercise.role(), null, 3, "12", 60, false).dose(exercise))
                    .as(exercise.id()).doesNotContain("-");
        }
    }

    /**
     * I recuperi dalle ripetizioni, con le regole di Luca (02/11): forza fino a 8, 150 a 8 e 180 sotto; ipertrofia da 9 a 12
     * fra 90 e 150; condizionamento oltre 12, da 60 a 90. E sempre sulla griglia delle schede, da 60 a 300 ogni 30.
     */
    @Test
    @DisplayName("i recuperi dalle ripetizioni, sempre sulla griglia: 5 è 180, 8 è 150, 10 è 120, 12 è 90, 15 è 60; a tempo 60")
    void everyRestFollowsTheRepsOnTheGrid() {
        assertThat(List.of("5", "8", "10", "12", "15")).extracting(GymSkeleton::restFor)
                .containsExactly(180, 150, 120, 90, 60);
        for (GymFocus focus : GymFocus.values()) {
            for (GymExperience experience : GymExperience.values()) {
                GymSkeleton.Dosage dosage = GymSkeleton.dosage(focus, experience);
                assertThat(List.of(dosage.mainRest(), dosage.otherRest())).as("%s %s", focus, experience)
                        .allMatch(app.myono.dto.SetFields.restGrid()::contains);
            }
        }
        for (CatalogExercise exercise : new ExerciseCatalog(app.myono.TestJson.mapper()).all()) {
            int rest = new GymSkeleton.Slot(exercise.pattern(), exercise.role(), null, 3, "5", 180, false).rest(exercise);
            assertThat(rest).as(exercise.id())
                    .isEqualTo(exercise.dose() == CatalogExercise.Dose.REPS ? 180 : 60);
        }
        assertThat(app.myono.dto.SetFields.restGrid()).containsExactly(60, 90, 120, 150, 180, 210, 240, 270, 300);
    }
}
