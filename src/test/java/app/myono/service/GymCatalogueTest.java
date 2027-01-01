package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Equipment;
import app.myono.dto.CatalogExercise.Pattern;
import app.myono.model.BodyArea;
import app.myono.model.GymPlace;

/**
 * <b>Il catalogo che riceve il coach è tutto, meno l'impossibile</b> (28/11, Luca: un prefiltraggio «che ha senso»). Fino
 * ad allora Java sceglieva quattro candidati per spazio, e a un intermedio in palestra completa toglieva lo squat con il
 * bilanciere. Il catalogo vero; i dolori e il luogo sono quelli che la prova dice.
 */
class GymCatalogueTest {

    private static final List<CatalogExercise> ALL = new ExerciseCatalog(app.myono.TestJson.mapper()).all();
    private static final Set<BodyArea> NO_PAIN = EnumSet.noneOf(BodyArea.class);

    private static List<String> ids(GymCatalogue.Allowed allowed) {
        return allowed.exercises().stream().map(CatalogExercise::id).toList();
    }

    @Test
    @DisplayName("in palestra completa e senza dolori il coach riceve ogni esercizio, fondamentali con il bilanciere compresi")
    void theWholeCatalogueInAFullGym() {
        GymCatalogue.Allowed allowed = GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, NO_PAIN, false);

        assertThat(allowed.exercises()).hasSameSizeAs(ALL.stream().filter(exercise -> !exercise.retired()).toList());
        assertThat(ids(allowed)).contains("Barbell_Squat", "Barbell_Deadlift", "Barbell_Bench_Press_-_Medium_Grip");
    }

    @Test
    @DisplayName("il luogo toglie quello che lì non c'è: a corpo libero nessun bilanciere, nessun cavo e nessun manubrio")
    void thePlaceRemovesWhatIsNotThere() {
        GymCatalogue.Allowed bodyweight = GymCatalogue.allowed(ALL, GymPlace.BODYWEIGHT, NO_PAIN, false);

        assertThat(bodyweight.exercises()).isNotEmpty().extracting(CatalogExercise::equipment)
                .doesNotContain(Equipment.BARBELL, Equipment.CABLE, Equipment.DUMBBELL);
        assertThat(GymCatalogue.allowed(ALL, GymPlace.HOME_DUMBBELLS, NO_PAIN, false).exercises())
                .hasSizeGreaterThan(bodyweight.exercises().size());
    }

    /**
     * Il calisthenics (12/12, Luca: «anche calisthenics»): il corpo, la sbarra, le parallele e gli anelli. Le trazioni e i dip
     * ci sono, che il corpo libero di casa non ha; il bilanciere, i manubri e le macchine no.
     */
    @Test
    @DisplayName("calisthenics: corpo libero e anelli, con le trazioni; niente bilanciere, manubri, cavi o macchine")
    void calisthenicsIsTheBodyTheBarAndTheRings() {
        GymCatalogue.Allowed calisthenics = GymCatalogue.allowed(ALL, GymPlace.CALISTHENICS, NO_PAIN, false);

        assertThat(calisthenics.exercises()).isNotEmpty().extracting(CatalogExercise::equipment)
                .doesNotContain(Equipment.BARBELL, Equipment.DUMBBELL, Equipment.CABLE, Equipment.MACHINE,
                        Equipment.KETTLEBELL);
        assertThat(ids(calisthenics)).contains("Pullups");
        assertThat(calisthenics.exercises()).anyMatch(exercise -> exercise.equipment() == Equipment.RINGS);
        assertThat(GymPlace.offered()).contains(GymPlace.CALISTHENICS);
        assertThat(GymPlace.CALISTHENICS.instruction()).contains("pull-up bar").contains("rings");
    }

    /**
     * Un dolore medio, o un infortunio, toglie solo i pesanti della zona (dal 30/11 per il dolore forte, DA-FARE §115 B; dal
     * 01/12 per il medio): restano le varianti guidate, che sono le sostitute. Roberto, trainer della prova, su «ogni
     * esercizio della zona»: <i>«non ti fa fare più niente»</i>; Luca: <i>«non possiamo correre il rischio che consigli di
     * fare squat con 120 kg se segnali un dolore alla schiena»</i>.
     */
    @Test
    @DisplayName("un dolore medio al ginocchio toglie lo squat con il bilanciere e gli affondi carichi; la pressa e la panca restano")
    void aModeratePainRemovesTheHeavyWorkOfItsZone() {
        GymCatalogue.Allowed allowed = GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, EnumSet.of(BodyArea.KNEE), false);

        assertThat(ids(allowed)).doesNotContain("Barbell_Squat").contains("Leg_Press", "Barbell_Bench_Press_-_Medium_Grip");
        assertThat(allowed.exercises()).as("niente di pesante sulle gambe")
                .noneMatch(one -> one.pattern() == Pattern.SQUAT && GymCatalogue.heavy(one));
        assertThat(ids(GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, EnumSet.of(BodyArea.LOWER_BACK), false)))
                .as("la schiena: via lo squat e lo stacco con il bilanciere").doesNotContain("Barbell_Squat", "Barbell_Deadlift");
    }

    /**
     * Un dolore forte toglie ogni esercizio che carica la zona (Luca, 01/12: <i>«Dolore forte sarebbe meglio togliere esercizi
     * che caricano»</i>, e <i>«Portale adesso nella scheda»</i>): anche la pressa; quello che non la carica resta.
     */
    @Test
    @DisplayName("un dolore forte al ginocchio toglie anche la pressa; la panca resta")
    void aStrongPainRemovesEveryExerciseOfItsZone() {
        GymCatalogue.Allowed allowed = GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, EnumSet.of(BodyArea.KNEE), NO_PAIN,
                false);

        assertThat(ids(allowed)).doesNotContain("Barbell_Squat", "Leg_Press")
                .contains("Barbell_Bench_Press_-_Medium_Grip");
        assertThat(allowed.exercises()).as("niente che carichi il ginocchio")
                .noneMatch(one -> PainAdaptation.loadedBy(one).map(zones -> zones.contains(BodyArea.KNEE)).orElse(false));
    }

    /** Dai dolori aperti alle fasce: da 6 tutto, da 3 a 5 i pesanti, da 1 a 2 niente. */
    @Test
    @DisplayName("dai dolori aperti: il 7 toglie tutto della zona, il 4 i pesanti, il 2 niente")
    void theOpenPainsChooseTheirBand() {
        java.util.UUID athlete = java.util.UUID.randomUUID();
        ExerciseCatalog catalog = new ExerciseCatalog(app.myono.TestJson.mapper());
        app.myono.repository.PainReportRepository pains = org.mockito.Mockito.mock(
                app.myono.repository.PainReportRepository.class);
        HistoryAndRecordsService history = org.mockito.Mockito.mock(HistoryAndRecordsService.class);
        AthleteClock clock = org.mockito.Mockito.mock(AthleteClock.class);
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 1);
        org.mockito.Mockito.when(clock.today(athlete)).thenReturn(today);
        GymCatalogue catalogue = new GymCatalogue(catalog, pains, history, clock);

        for (int[] band : new int[][] {{7, 0, 0}, {4, 1, 0}, {2, 1, 1}}) {
            org.mockito.Mockito.when(pains.openFor(athlete)).thenReturn(List.of(
                    new app.myono.repository.PainReportRepository.PainReport(BodyArea.KNEE, BodyArea.Side.RIGHT, band[0],
                            today, null)));
            List<String> ids = ids(catalogue.allowedFor(athlete, GymPlace.FULL_GYM));
            assertThat(ids.contains("Leg_Press")).as("la pressa con un dolore da " + band[0]).isEqualTo(band[1] == 1);
            assertThat(ids.contains("Barbell_Squat")).as("lo squat con un dolore da " + band[0]).isEqualTo(band[2] == 1);
        }
    }

    /**
     * Luca, 21/12: <i>«Preferenze utente prima della sicurezza se atleta esperto/ amatore esperto, da lui cosa vuole e non vuole
     * fare»</i>, <i>«Anche dolore e referti»</i>, <i>«Avanzato ed esperto»</i>. With a knee at 7 the squat leaves the catalogue;
     * the expert who asked for it gets it back, and nothing else of the knee.
     */
    @Test
    @DisplayName("un atleta avanzato o esperto riceve l'esercizio che ha chiesto anche con un dolore forte; un amatore no")
    void anExpertGetsWhatTheyAskedPastThePain() {
        java.util.UUID athlete = java.util.UUID.randomUUID();
        app.myono.repository.PainReportRepository pains = org.mockito.Mockito.mock(
                app.myono.repository.PainReportRepository.class);
        HistoryAndRecordsService history = org.mockito.Mockito.mock(HistoryAndRecordsService.class);
        AthleteClock clock = org.mockito.Mockito.mock(AthleteClock.class);
        app.myono.repository.UserDisciplineRepository disciplines = org.mockito.Mockito.mock(
                app.myono.repository.UserDisciplineRepository.class);
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 21);
        org.mockito.Mockito.when(clock.today(athlete)).thenReturn(today);
        org.mockito.Mockito.when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository
                .PainReport(BodyArea.KNEE, BodyArea.Side.RIGHT, 7, today, null)));
        GymCatalogue catalogue = new GymCatalogue(new ExerciseCatalog(app.myono.TestJson.mapper()), pains, history, clock);
        catalogue.setDisciplines(disciplines);
        Set<String> asked = Set.of("Barbell_Squat");

        for (app.myono.model.Experience band : app.myono.model.Experience.values()) {
            org.mockito.Mockito.when(disciplines.findFor(athlete)).thenReturn(List.of(new app.myono.dto.AthleteDiscipline(
                    app.myono.model.SportType.STRENGTH, null, 3, new app.myono.dto.AthleteDiscipline.Level(null, null,
                            null, null, null, null, null, null, null, band))));
            GymCatalogue.Allowed allowed = catalogue.allowedFor(athlete, GymPlace.FULL_GYM, asked);
            boolean expert = GymCatalogue.ASKS_FIRST.contains(band);
            assertThat(ids(allowed).contains("Barbell_Squat")).as("lo squat chiesto, " + band).isEqualTo(expert);
            assertThat(allowed.expert()).as(band.name()).isEqualTo(expert);
            assertThat(ids(allowed)).as("la pressa non l'ha chiesta").doesNotContain("Leg_Press");
        }
        assertThat(GymCatalogue.ASKS_FIRST).containsExactlyInAnyOrder(app.myono.model.Experience.TWO_TO_FOUR,
                app.myono.model.Experience.OVER_FIVE);

        // A plan with the gym for who has only the run in their goals: the level of the run, as in the rest of the plan (01/01).
        org.mockito.Mockito.when(disciplines.findFor(athlete)).thenReturn(List.of(new app.myono.dto.AthleteDiscipline(
                app.myono.model.SportType.RUNNING, null, 3, new app.myono.dto.AthleteDiscipline.Level(null, null,
                        null, null, null, null, null, null, null, app.myono.model.Experience.ONE_TO_TWO))));
        assertThat(catalogue.gymBand(athlete)).isEqualTo(app.myono.model.Experience.ONE_TO_TWO);
        org.mockito.Mockito.when(disciplines.findFor(athlete)).thenReturn(List.of());
        assertThat(catalogue.gymBand(athlete)).as("niente detto, niente inventato").isNull();
    }

    /**
     * Luca, 21/12: the gym's pain bands for every discipline. The guide's core and gym module say them to the model, and
     * {@link GymCatalogue} applies them: if one moves without the other, the coach and the catalogue disagree.
     */
    @Test
    @DisplayName("le fasce del dolore della guida, nel nucleo e nel modulo, sono quelle che il catalogo applica")
    void theGuidesPainBandsAreTheCatalogues() throws java.io.IOException {
        String core = java.nio.file.Files.readString(java.nio.file.Path.of("docs/prodotto/allenamento/CORE.md"));
        String gym = java.nio.file.Files.readString(java.nio.file.Path.of("docs/prodotto/allenamento/MODULO-PALESTRA.md"));
        int moderate = GymCatalogue.MODERATE_FROM;
        int severe = GymCatalogue.SEVERE_FROM;
        String light = "1-" + (moderate - 1);
        String middle = moderate + "-" + (severe - 1);

        assertThat(core).contains("| Dolore " + light + "/10").contains("| Dolore " + middle + "/10")
                .contains("| Dolore ≥ " + severe + "/10");
        assertThat(gym).contains("| " + light + " |").contains("| " + middle + ", o un infortunio che limita |")
                .contains("| ≥ " + severe + " |");
    }

    @Test
    @DisplayName("una spalla che fa male toglie il lavoro sopra la testa, e solo quello")
    void aSoreShoulderRemovesTheOverheadWork() {
        GymCatalogue.Allowed allowed = GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, NO_PAIN, true);

        assertThat(allowed.exercises()).extracting(CatalogExercise::pattern)
                .doesNotContain(Pattern.VERTICAL_PUSH, Pattern.VERTICAL_PULL);
        assertThat(ids(allowed)).doesNotContainAnyElementsOf(GymCatalogue.OVERHEAD)
                .contains("Barbell_Squat", "Barbell_Bench_Press_-_Medium_Grip");
    }

    /**
     * Ogni id della lista «sopra la testa» è un esercizio vero: un id rinominato nel catalogo resterebbe qui a non togliere
     * niente, e la spalla dell'atleta non sarebbe più protetta da quell'esercizio.
     */
    @Test
    @DisplayName("ogni esercizio «sopra la testa» esiste nel catalogo")
    void everyOverheadIdIsInTheCatalogue() {
        assertThat(ALL.stream().map(CatalogExercise::id).toList()).containsAll(GymCatalogue.OVERHEAD);
    }

    /**
     * Il testo per il coach è sempre lo stesso per lo stesso luogo: è così che il fornitore lo tiene in cache, e che due
     * atleti senza dolori pagano il catalogo una volta sola. Una riga per esercizio, un titolo per schema.
     */
    @Test
    @DisplayName("il blocco del catalogo: una riga per esercizio, un titolo per schema, sempre lo stesso testo")
    void thePromptBlockIsStable() {
        GymCatalogue.Allowed allowed = GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, NO_PAIN, false);
        String block = allowed.promptBlock();

        assertThat(block).isEqualTo(GymCatalogue.allowed(ALL, GymPlace.FULL_GYM, NO_PAIN, false).promptBlock());
        for (CatalogExercise exercise : allowed.exercises()) {
            assertThat(block).as(exercise.id()).contains("\n" + exercise.id() + " | ");
        }
        for (Pattern pattern : Pattern.values()) {
            assertThat(block.split("\n" + pattern.name() + ":\n", -1)).as(pattern.name()).hasSizeLessThanOrEqualTo(2);
        }
        assertThat(block).contains("Barbell_Squat | Barbell back squat | barbell | main | t3 | - | quadriceps | ");
    }
}
