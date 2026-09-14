package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.RaceGoal;
import app.hybrx.model.SessionKind;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il collegamento al programma, e le parole che la pagina compone a runtime.
 *
 * <p><b>Chiesto così:</b> <i>"Aggiungi collegamenti qua nominati «chiedi un programma di
 * allenamento»"</i> — con un cerchio arancione sopra la carta «la tua settimana».
 *
 * <p>Quasi tutte le etichette di quella pagina si costruiscono a runtime — {@code 'programme.kind.'
 * + kind.messageSuffix()} e le sue sorelle — quindi {@code MessageKeyTest}, che legge i template, non
 * le vede. Una chiave che manca non fa fallire il rendering: stampa la chiave, che è il difetto più
 * difficile da notare perché sembra una parola.
 */
class AskForAProgrammeTest {

    private static final Path AGENDA =
            Path.of("src/main/resources/templates/training/planned.html");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path PAGE =
            Path.of("src/main/resources/templates/training/programme.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    @Test
    @DisplayName("il collegamento è dove l'atleta l'ha cerchiato: sulla carta della settimana")
    void theLinkIsWhereItWasAskedFor() throws IOException {
        String agenda = read(AGENDA);

        int card = agenda.indexOf("agenda-week-card");
        assertThat(card).as("la carta «la tua settimana»").isGreaterThan(0);

        int link = agenda.indexOf("@{/programma}", card);
        assertThat(link).as("e il collegamento dentro").isGreaterThan(card);
        assertThat(link)
                .as("sopra le sette righe della settimana, non sotto: e' la prima cosa che si legge"
                        + " quando ci si chiede cosa mettere in quella settimana")
                .isLessThan(agenda.indexOf("<ul class=\"agenda-week\"", card));
        assertThat(agenda).contains("#{programme.link}");
    }

    @Test
    @DisplayName("e anche nel menu, perché una destinazione raggiungibile da un punto solo si trova per caso")
    void theMenuReachesItToo() throws IOException {
        assertThat(read(LAYOUT)).contains("@{/programma}");
    }

    @Test
    @DisplayName("ogni tipo di seduta, ogni gara e ogni correzione hanno la loro parola, nei due bundle")
    void everyRuntimeKeyResolves() {
        for (Locale locale : List.of(Locale.ENGLISH, Locale.ITALIAN)) {
            ResourceBundle bundle = ResourceBundle.getBundle("messages", locale);
            for (SessionKind kind : SessionKind.values()) {
                assertKey(bundle, "programme.kind." + kind.messageSuffix(), locale);
            }
            for (RaceGoal goal : RaceGoal.values()) {
                assertKey(bundle, "programme.goal." + goal.messageSuffix(), locale);
            }
            for (ProgrammeAdjustment adjustment : ProgrammeAdjustment.values()) {
                if (adjustment == ProgrammeAdjustment.NOTE_ONLY) {
                    continue;  // non è un bottone: è il modulo spedito con la sola nota
                }
                assertKey(bundle, "programme.adjust." + adjustment.messageSuffix(), locale);
            }
            assertKey(bundle, "programme.link", locale);
        }
    }

    private static void assertKey(ResourceBundle bundle, String key, Locale locale) {
        try {
            assertThat(bundle.getString(key)).as(key + " in " + locale).isNotBlank();
        } catch (MissingResourceException missing) {
            throw new AssertionError("manca " + key + " in " + locale, missing);
        }
    }

    /**
     * Due chiavi della pagina contano qualcosa, e un argomento che conta raggiunge 1 sullo schermo di
     * qualcuno: la settimana della gara ha una settimana da vivere, e una settimana da tre sedute
     * arriva a una quando l'atleta dice che può un giorno di meno. "1 sedute" e "mancano 1 settimane"
     * sono già arrivati in produzione da altre parti di questa applicazione.
     */
    @Test
    @DisplayName("le due chiavi che contano usano choice e reggono l'uno")
    void thecountedKeysSurviveOne() {
        for (Locale locale : List.of(Locale.ENGLISH, Locale.ITALIAN)) {
            ResourceBundle bundle = ResourceBundle.getBundle("messages", locale);
            for (String key : List.of("programme.week.sessions", "programme.week.togo")) {
                String pattern = bundle.getString(key);
                assertThat(pattern).as(key + " in " + locale).contains(",choice,");
                for (int n : new int[] {1, 2, 9}) {
                    String rendered = new java.text.MessageFormat(pattern, locale)
                            .format(new Object[] {n});
                    assertThat(rendered).as(key + " con " + n + " in " + locale).isNotBlank();
                }
            }
        }
    }

    /**
     * La condizione non può stare sul tag che include: {@code th:replace} vale 100 e {@code th:if}
     * 300, quindi sullo stesso tag il frammento si disegna sempre e non fallisce niente. Qui non ci
     * sono inclusioni condizionate, e questo test serve a tenerlo vero mentre la pagina cresce.
     */
    @Test
    @DisplayName("nessuna inclusione porta una condizione sul proprio tag")
    void noConditionSitsOnAnIncludingTag() throws IOException {
        String page = read(PAGE);
        java.util.regex.Matcher tags = java.util.regex.Pattern
                .compile("<[^>]*th:(replace|insert)[^>]*>").matcher(page);
        while (tags.find()) {
            assertThat(tags.group())
                    .as("th:if accanto a th:replace: il frammento comparirebbe sempre")
                    .doesNotContain("th:if");
        }
    }
}
