package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogWorkout;
import app.myono.model.GymPlace;
import app.myono.model.SportType;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.service.ScheduleTemplates.Pick;

/**
 * «Me lo scrive Myono» in «Nuovo WOD» e «Nuovo circuito» (25/11, Luca: «Abbiamo messo apposta nuovi esercizi per creare
 * WOD e Hyrox e CrossFit, perché è ancora così?», poi «Sì, fallo»): Java sceglie dal catalogo degli allenamenti, per la
 * scelta dell'atleta, il suo livello e dove si allena, e «Un altro» li fa girare tutti.
 */
class AWorkoutPickedFromTheCatalogueTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ExerciseCatalog EXERCISES = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final WorkoutCatalog WORKOUTS = new WorkoutCatalog(app.myono.TestJson.mapper(), EXERCISES);

    private static ScheduleTemplates templates(GymPlace place) {
        UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
        when(disciplines.findFor(ATHLETE)).thenReturn(List.of());
        UserAccount account = mock(UserAccount.class);
        when(account.getTrainingPlace()).thenReturn(place);
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        when(accounts.findById(ATHLETE)).thenReturn(Optional.of(account));
        org.springframework.context.support.ReloadableResourceBundleMessageSource messages =
                new org.springframework.context.support.ReloadableResourceBundleMessageSource();
        messages.setBasename("file:src/main/resources/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return new ScheduleTemplates(disciplines, messages, WORKOUTS, new WorkoutBlocks(EXERCISES, messages), accounts);
    }

    @Test
    @DisplayName("le scelte sono quelle che il catalogo ha per lo sport: la simulazione solo per l'Hyrox, niente per la corsa")
    void theChoicesComeFromTheCatalogue() {
        ScheduleTemplates templates = templates(null);
        assertThat(templates.picksFor(ATHLETE, SportType.HYROX)).containsExactly(Pick.values());
        assertThat(templates.picksFor(ATHLETE, SportType.CROSSFIT)).isNotEmpty().doesNotContain(Pick.SIMULATION);
        assertThat(templates.picksFor(ATHLETE, SportType.RUNNING)).as("la carta resta «A breve»").isEmpty();
        assertThat(Pick.of("simulation")).contains(Pick.SIMULATION);
        assertThat(Pick.of("niente")).isEmpty();
        assertThat(Pick.of(null)).isEmpty();
    }

    @Test
    @DisplayName("la scelta dà un allenamento di quel tipo, scritto come la scheda, e «Un altro» li gira tutti")
    void anotherOneGoesRoundThemAll() {
        ScheduleTemplates templates = templates(null);
        ScheduleTemplates.Picked first = templates.pickFor(ATHLETE, SportType.HYROX, Pick.SIMULATION, null).orElseThrow();
        assertThat(first.workout().format()).isEqualTo(CatalogWorkout.Format.SIMULATION);
        app.myono.dto.PlanBlocksForm form = templates.writtenFor(ATHLETE, SportType.HYROX, first.workout(), Locale.ITALIAN);
        assertThat(form.getName()).isEqualTo(first.workout().nameIt());
        assertThat(form.getSport()).isEqualTo(SportType.HYROX.id());
        assertThat(form.getBlocks()).isNotEmpty();
        assertThat(first.another()).isTrue();

        List<String> seen = new java.util.ArrayList<>(List.of(first.workout().id()));
        String after = first.workout().id();
        for (int i = 0; i < 5; i++) {
            ScheduleTemplates.Picked next = templates.pickFor(ATHLETE, SportType.HYROX, Pick.SIMULATION, after).orElseThrow();
            seen.add(next.workout().id());
            after = next.workout().id();
        }
        long simulations = WORKOUTS.all().stream().filter(one -> one.sports().contains(SportType.HYROX)
                && one.format() == CatalogWorkout.Format.SIMULATION).count();
        assertThat(seen.stream().distinct().count()).as("tutte, e poi da capo").isEqualTo(simulations);
        assertThat(seen.get((int) simulations)).isEqualTo(first.workout().id());

        assertThat(templates.pickFor(ATHLETE, SportType.HYROX, Pick.RACE_PACE, null).orElseThrow()
                .workout().format()).as("ritmo gara non è la simulazione").isNotEqualTo(CatalogWorkout.Format.SIMULATION);
    }

    /**
     * La pagina costruisce la chiave di ogni scelta dallo sport ({@code plan.catalogPick.HYROX.race_pace}): una scelta che il
     * catalogo apre a uno sport nuovo senza la sua frase sarebbe una pastiglia «??…??» (revisione del 25/11). E la frase
     * senza argomenti ha l'apostrofo singolo: Spring la rende com'è scritta.
     */
    @Test
    @DisplayName("ogni scelta che il catalogo dà ha la sua frase nelle due lingue, e gli apostrofi sono singoli")
    void everyChoiceHasItsWords() throws Exception {
        ScheduleTemplates templates = templates(null);
        for (String bundle : List.of("src/main/resources/messages_it.properties", "src/main/resources/messages.properties")) {
            java.util.Properties words = new java.util.Properties();
            try (var in = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of(bundle),
                    java.nio.charset.StandardCharsets.UTF_8)) {
                words.load(in);
            }
            for (SportType sport : SportType.values()) {
                for (Pick pick : templates.picksFor(ATHLETE, sport)) {
                    assertThat(words.getProperty("plan.catalogPick." + sport.id() + "." + pick.id()))
                            .as(bundle + " " + sport + " " + pick).isNotBlank();
                }
            }
            assertThat(words.getProperty("plan.catalogPick.none")).as(bundle).doesNotContain("''");
        }
    }

    @Test
    @DisplayName("chi si allena a casa con i manubri riceve solo quello che a casa si fa")
    void whereTheAthleteTrains() {
        ScheduleTemplates templates = templates(GymPlace.HOME_DUMBBELLS);
        for (SportType sport : List.of(SportType.HYROX, SportType.CROSSFIT)) {
            for (Pick pick : templates.picksFor(ATHLETE, sport)) {
                String after = null;
                for (int i = 0; i < 4; i++) {
                    CatalogWorkout one = templates.pickFor(ATHLETE, sport, pick, after).orElseThrow()
                            .workout();
                    assertThat(WORKOUTS.placeOf(one).ordinal()).as(one.id())
                            .isGreaterThanOrEqualTo(GymPlace.HOME_DUMBBELLS.ordinal());
                    after = one.id();
                }
            }
        }
        assertThat(templates.picksFor(ATHLETE, SportType.HYROX)).as("la simulazione chiede la palestra")
                .doesNotContain(Pick.SIMULATION);
    }
}
