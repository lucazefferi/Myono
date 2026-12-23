package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.MemoryEntry;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.RecoveryFigure;
import app.myono.model.BodyArea;
import app.myono.model.MemorySource;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.service.MuscleRecovery;

/**
 * The home in Vetro (22/12, the approved «Misto»: «Va bene implementa»), drawn by the real controller: today, the dial, the
 * check-up and the silhouette in one card, and the last three observations. Bento keeps its own top and never pays the reads.
 */
class TheVetroHomeTest {

    private static final Map<String, Object> VETRO = Map.of("style", "galassia");

    private final HomePages pages = new HomePages();
    private final MuscleRecovery recovery = mock(MuscleRecovery.class);

    private static MemoryEntry habit(String words, int daysAgo) {
        Instant born = Instant.now().minus(Duration.ofDays(daysAgo));
        return new MemoryEntry(UUID.randomUUID(), words, MemorySource.INSIGHT, born, born, null, null);
    }

    @BeforeEach
    void anAthleteWhoTrainedTheirLegs() {
        pages.controller.setRecovery(recovery);
        when(recovery.of(eq(BodyPages.ATHLETE), anyBoolean(), any(), any(), any(), any())).thenReturn(new RecoveryFigure(false, List.of(
                new RecoveryFigure.Load(Muscle.QUADRICEPS, .9, Instant.parse("2026-09-28T05:00:00Z"), false),
                new RecoveryFigure.Load(Muscle.GLUTES, .7, null, true)), List.of(
                new RecoveryFigure.Sore(BodyArea.SHOULDER, BodyArea.Side.RIGHT, 3, false),
                new RecoveryFigure.Sore(BodyArea.ANKLE_FOOT, BodyArea.Side.LEFT, 0, true))));
        when(pages.memory.listAll(BodyPages.ATHLETE)).thenReturn(List.of(habit("Dormi meglio se ti alleni la mattina", 1),
                habit("Il ginocchio dà fastidio dopo 12 km", 2), habit("Recuperi prima se mangi subito", 3), habit("Quarta", 4)));
    }

    private void trainsTodayAt(LocalTime time) {
        when(pages.planned.shownBetween(eq(BodyPages.ATHLETE), any(), any())).thenReturn(List.of(new PlannedSessionView(
                UUID.randomUUID(), SportType.STRENGTH, BodyPages.NOW.today(), time, null, (short) 50, UUID.randomUUID(), "Parte alta",
                null, PlannedStatus.PLANNED, null, null)));
    }

    /** Drawn from the phone, so this bench has none: the order is read in the template. */
    @Test
    @DisplayName("sotto la carta passi, sonno e battito, in quest'ordine")
    void theThreeTiles() throws Exception {
        String hero = Files.readString(Path.of("src/main/resources/templates/fragments/vetro-hero.html"), StandardCharsets.UTF_8);
        String tiles = hero.substring(hero.indexOf("class=\"vetro-tiles\""));
        List<String> order = java.util.regex.Pattern.compile("readiness-hero :: (\\w+)").matcher(tiles).results()
                .map(tile -> tile.group(1)).toList();
        assertThat(order).containsExactly("stepsTile", "sleepTile", "heartTile");
    }

    @Test
    @DisplayName("la prima carta tiene oggi, il quadrante, il check-up e la sagoma")
    void oneCardWithEverything() throws Exception {
        trainsTodayAt(LocalTime.of(18, 30));
        String home = pages.render(VETRO);
        String hero = TemplatePages.element(home, "class=\"vetro-hero");

        assertThat(TemplatePages.element(hero, "class=\"vetro-today\"")).contains("oggi · 18:30").contains("Parte alta")
                .contains("50 min");
        assertThat(hero).contains("class=\"vetro-dial\"").contains("dot-field").contains("class=\"checkin-state\"")
                .contains("recovery-figures");
        assertThat(home).as("la testata di Bento non c'è").doesNotContain("class=\"readiness\"");
        assertThat(home).as("nessuna chiave senza testo").doesNotContain("??").endsWith("</main>");
    }

    @Test
    @DisplayName("la sagoma: il carico, i DOMS a puntini, la zona infortunata e i due segni, davanti e dietro")
    void theSilhouette() throws Exception {
        String recoveryCard = TemplatePages.element(pages.render(VETRO), "class=\"recovery\"");

        assertThat(recoveryCard).contains("/img/corpo/maschio-fronte-piatta.png").contains("/img/corpo/maschio-retro-piatta.png");
        assertThat(recoveryCard).contains("fill-opacity=\"0.93\"").contains("url(#recoveryDots)");
        assertThat(recoveryCard.split("class=\"recovery-pain\"", -1)).as("la spalla si vede da tutte e due le parti").hasSize(3);
        assertThat(recoveryCard).contains("class=\"recovery-injury\"").contains("url(#recoveryHatch)");
    }

    @Test
    @DisplayName("l'elenco si apre dal bottone e toccando la sagoma, e dice i gruppi con la loro ora, i DOMS e dove fa male")
    void theListOfTheMuscles() throws Exception {
        String recoveryCard = TemplatePages.element(pages.render(VETRO), "class=\"recovery\"");

        assertThat(TemplatePages.element(recoveryCard, "class=\"recovery-figures\"")).contains("data-recovery-open")
                .contains("data-tappable");
        assertThat(TemplatePages.element(recoveryCard, "class=\"recovery-list\"")).startsWith("<details")
                .contains("Gambe ancora cariche").contains("pronti lun 7:00").contains("DOMS oggi").contains("Spalla dx · dolore 3")
                .contains("Caviglia o piede sx");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).contains("[data-recovery-open]").contains(".recovery-list");
    }

    @Test
    @DisplayName("le ultime tre osservazioni con il giorno, e quante altre ce ne sono")
    void theLastThreeObservations() throws Exception {
        String notes = TemplatePages.element(pages.render(VETRO), "id=\"memory\"");

        assertThat(notes).startsWith("<a").contains("href=\"/memory\"");
        assertThat(notes.split("<li>", -1)).hasSize(4);
        assertThat(notes).contains("Dormi meglio se ti alleni la mattina").contains("altre 1").doesNotContain("Quarta");
    }

    @Test
    @DisplayName("un giorno di riposo lo dice, e chi non ha niente da mostrare non ha una sagoma vuota")
    void aRestDay() throws Exception {
        assertThat(TemplatePages.element(pages.render(VETRO), "class=\"vetro-today\"")).contains("Riposo");

        pages.controller.setRecovery(null);
        assertThat(pages.render(VETRO)).contains("has-no-figure").doesNotContain("recovery-figures");
    }

    @Test
    @DisplayName("Bento resta com'è: la sua testata, una nota sola, e nessuna lettura per la sagoma")
    void bentoIsAsItWas() throws Exception {
        String home = pages.render(Map.of("style", "bento"));

        assertThat(home).contains("class=\"readiness\"").doesNotContain("vetro-hero").doesNotContain("recovery-figures");
        assertThat(TemplatePages.element(home, "id=\"memory\"")).doesNotContain("memory-rows");
        verify(recovery, never()).of(any(), anyBoolean(), any(), any(), any(), any());
    }
}
