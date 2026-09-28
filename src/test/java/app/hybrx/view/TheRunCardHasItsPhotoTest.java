package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DayPlan;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * La carta «In programma · oggi» di una corsa ha la sua foto, come quella delle schede palestra (Luca,
 * 29/09: <i>«la card di allenamento di corsa previsto oggi falla sulla falsariga di quella della palestra
 * allegata: immagine in bianco e nero a destra, nero che sfuma verso il colore della card»</i>; <i>«adatta le
 * informazioni alla card e l'immagine in modo che si veda che sto correndo»</i>). Solo la corsa: gli altri
 * sport non hanno una foto.
 */
class TheRunCardHasItsPhotoTest {

    private static final LocalDate OGGI = LocalDate.of(2026, 9, 29);

    private static PlannedSessionView run() {
        return new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, OGGI, null, new BigDecimal("8.0"),
                (short) 60, null, null, "Ripetute · 4×1.000 m @ 4:38", PlannedStatus.PLANNED, null, null);
    }

    private static PlannedSessionView gym() {
        return new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, OGGI, null, null, (short) 45, null,
                "Forza B", null, PlannedStatus.PLANNED, null, null);
    }

    private static String box(PlannedSessionView... sessions) {
        String strip = TemplatePages.view("fragments/week-strip :: strip", Map.of(
                "today", OGGI,
                "weekPlans", List.of(new DayPlan(OGGI, List.of(sessions))),
                "openDay", OGGI));
        return TemplatePages.element(strip, "<div class=\"next-planned week-plan");
    }

    @Test
    @DisplayName("una corsa porta week-plan-run, un altro sport no")
    void onlyARunHasThePhoto() {
        assertThat(box(run()).substring(0, box(run()).indexOf('>'))).contains("week-plan-run");
        assertThat(box(gym()).substring(0, box(gym()).indexOf('>'))).doesNotContain("week-plan-run");
        assertThat(box(gym(), run()).substring(0, box(gym(), run()).indexOf('>')))
                .as("un giorno con una corsa fra le sedute ha la foto").contains("week-plan-run");
    }

    @Test
    @DisplayName("occhiello e giorno in una testata sola, ogni pezzo previsto e' una tessera, la penna e' in tessera")
    void theInformationFitsTheCard() {
        String box = box(run());
        assertThat(box).containsPattern("(?s)<span class=\"next-planned-head\">\\s*<span class=\"next-planned-eyebrow\".*?next-planned-when");
        assertThat(box).contains("next-planned-plan is-main").contains("Ripetute");
        assertThat(box).containsPattern("<a class=\"next-planned-edit orb-x\"");
        assertThat(box).as("la scritta resta per chi legge con lo schermo").contains("sr-only");
    }

    @Test
    @DisplayName("la foto e' il file che il foglio di stile nomina, a destra, con la maschera che porta il nero nella carta")
    void thePhotoIsThereAndItFadesIntoTheCard() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        int rule = css.indexOf(".week-plan-run::before {");
        assertThat(rule).isPositive();
        String body = css.substring(rule, css.indexOf('}', rule));
        assertThat(body).contains("/img/home/corsa-oggi.webp").contains("right: 0").contains("mask-image")
                .contains("pointer-events: none").contains("z-index: -1");
        Path file = Path.of("src/main/resources/static/img/home/corsa-oggi.webp");
        assertThat(file).exists();
        assertThat(Files.size(file)).as("una foto di sfondo pesa poco").isLessThan(60_000);
    }
}
