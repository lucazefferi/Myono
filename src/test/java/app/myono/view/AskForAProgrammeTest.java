package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.ProgrammeAdjustment;
import app.myono.model.RaceGoal;
import app.myono.model.SessionKind;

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

    /**
     * <b>Il collegamento non è più sulla carta della settimana</b>, ed è una rimozione voluta:
     * <i>"rimuovi «prepara una gara» da lì"</i>.
     *
     * <p>Era entrato con una ragione che regge ancora — <i>"cosa faccio questa settimana"</i> e
     * <i>"dove voglio arrivare"</i> sono due domande diverse, e la seconda non andava accanto al
     * bottone che chiede la prima. Quello che è cambiato è la carta: era una lista da leggere con due
     * inviti sopra, adesso è un editor — sette blocchi che si toccano, si trascinano e hanno ognuno
     * il proprio più — e in un posto dove si lavora una riga che porta altrove è l'unica cosa che non
     * si sta facendo.
     *
     * <p>La prova resta, girata: quello che va tenuto fermo è che la destinazione <b>non sparisca</b>
     * insieme alla riga. Il cassetto è l'unica porta rimasta, e una voce raggiungibile da un punto
     * solo che nessuno sorveglia è una voce che il prossimo commit può togliere senza accorgersene —
     * è già successo a {@code /import}, due volte.
     */
    @Test
    @DisplayName("la riga è sparita dalla settimana, e la destinazione no")
    void theLinkLeftTheWeekCardButNotTheApplication() throws IOException {
        String agenda = read(AGENDA);

        assertThat(agenda)
                .as("la carta della settimana è un editor: niente collegamenti altrove là dentro")
                .doesNotContain("agenda-programme-link")
                .doesNotContain("#{programme.link}");
        assertThat(read(Path.of("src/main/resources/static/css/app.css")))
                .as("e nemmeno la regola che la disegnava, che senza di lei è codice morto")
                .doesNotContain(".agenda-programme-link");

        String layout = read(LAYOUT);
        assertThat(layout)
                .as("il cassetto è l'unica porta rimasta, e la nomina per intero")
                .contains("#{programme.link}")
                .contains("@{/programma}");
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
