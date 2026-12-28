package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.OnboardingStep;

/**
 * Una disciplina si sceglie da una tessera con la sua foto, la stessa ovunque: «Nuovo piano», «Obiettivi», l'ingresso e ogni
 * modulo che sceglie lo sport. L'ingresso ne aveva una copia sua, con le regole e le foto riscritte (dal taglio 10, 27/09, al
 * 28/12), e con lei i passi, i massimali e i chilometri che il piano richiede.
 */
class TheDisciplinesAreTilesTest {

    /** Dal 28/12 l'ingresso e «Obiettivi» disegnano lo stesso frammento: la copia dell'ingresso aveva regole e foto sue. */
    @Test
    @DisplayName("l'ingresso: sei tessere con la foto, nell'ordine della prova approvata, con «Altro» in fondo")
    void theSetupDrawsTheHouseTiles() throws IOException {
        String main = LayoutPages.main(new OnboardingPages().page(OnboardingStep.SPORTS));
        List<String> order = new java.util.ArrayList<>();
        Matcher tile = Pattern.compile("<label class=\"plan-tile\" data-sport=\"([a-z]+)\">").matcher(main);
        while (tile.find()) {
            order.add(tile.group(1));
        }
        List<String> wanted = new java.util.ArrayList<>(app.myono.dto.DisciplineChoice.AT_THE_DOOR.stream()
                .map(sport -> sport.name().toLowerCase(java.util.Locale.ROOT)).toList());
        wanted.add("other");
        assertThat(order).isEqualTo(wanted);
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        for (String sport : order) {
            assertThat(css).as(sport).contains(".plan-tile[data-sport=\"" + sport + "\"] { background-image: ");
        }
    }

    @Test
    @DisplayName("l'ingresso chiede da quanto una volta sola, e niente chiede passi, massimali o chilometri")
    void theSetupAsksOnceForHowLong() {
        String main = LayoutPages.main(new OnboardingPages().page(OnboardingStep.SPORTS));
        assertThat(main).doesNotContain("data-goals-years").contains("Sto iniziando").contains("Da anni");
        Matcher typed = Pattern.compile("<input type=\"text\"[^>]*name=\"([^\"]+)\"").matcher(main);
        List<String> names = new java.util.ArrayList<>();
        while (typed.find()) {
            names.add(typed.group(1));
        }
        assertThat(names).as("il solo campo da scrivere è il nome di «Altro»").hasSize(1);
        assertThat(names.get(0)).endsWith(".sportName");
    }

    /**
     * <b>Dove si sceglie una disciplina, le tessere</b> (08/12, Luca: «devi mettere scelta della disciplina con i box con le
     * immagini come in creazione nuova scheda. ovunque dove si sceglie una disciplina»). Erano una tendina in «Registra un
     * allenamento», nel foglio «Allenamento» di una seduta e nella gara, e pastiglie con la sagoma in «Nuova seduta»: ora
     * un frammento solo, fragments/sport-tiles, e nessun modulo sceglie lo sport in un altro modo.
     */
    @Test
    @DisplayName("nessuna tendina e nessuna pastiglia sceglie lo sport: le tessere di fragments/sport-tiles, ovunque")
    void everyDisciplineChoiceIsTheTiles() throws IOException {
        Pattern ownChoice = Pattern.compile("<select\\b[^>]*\\bname=\"sport\"|<input\\b[^>]*type=\"radio\"[^>]*\\bname=\"sport\"");
        java.util.List<String> elsewhere = new java.util.ArrayList<>();
        java.util.List<String> users = new java.util.ArrayList<>();
        try (var files = Files.walk(Path.of("src/main/resources/templates"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".html")).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
                if (file.endsWith("sport-tiles.html")) continue;
                if (ownChoice.matcher(text).find()) elsewhere.add(file.toString());
                if (text.contains("fragments/sport-tiles :: tiles(")) users.add(file.getFileName().toString());
            }
        }
        assertThat(elsewhere).as("una scelta dello sport fatta a mano").isEmpty();
        assertThat(users).as("le quattro scelte").contains("manual-activity.html", "planned.html", "planned-actions.html",
                "athlete-events.html");
        assertThat(Pattern.compile(ownChoice.pattern()).matcher(
                "<select name=\"sport\" id=\"x\"> <input type=\"radio\" name=\"sport\" value=\"RUNNING\">")
                .results().count()).as("la guardia vede tutte e due le forme").isEqualTo(2);
    }
}
