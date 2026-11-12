package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il coach dice cosa propone e la causa a parole, mai la regola che c'è dietro.
 *
 * <p>Luca, 02/11: <i>«Il coach non deve più spiegare il perché tecnico delle sue proposte (perché dolore 3/5 ci si allena
 * col 20% in meno ecc) all'utente non interessano i tecnicismi e soprattutto li considero segreti industriali. Non vogliamo
 * che i competitor vedano le nostre logiche e gli algoritmi dietro le decisioni che prende il coach.»</i> Le superfici sono
 * quelle che ha scelto lui: le proposte del coach (la palestra, la chat, la home, il mattino, la settimana riorganizzata e
 * gli avvisi di una mossa a mano) e la «?» della condizione. La pagina «Organizza», le crescite dei piani di schede e le
 * note delle sedute di un programma restano come sono, per sua scelta, e qui non ci sono. Dal 03/11 ci sono la settimana di
 * scarico con le schede dell'atleta, che il tracker applica da sé: nella nota della seduta e in cima al tracker, a parole.
 *
 * <p>Le frasi del modello le tiene la sua regola ({@code SecureCoachPrompt.HOW_HYBRX_DECIDES},
 * {@code EveryCoachKeepsTheHealthBoundaryTest}); queste sono le frasi che scrive Java.
 */
class TheCoachKeepsItsRulesTest {

    private static final Path ITALIAN = Path.of("src/main/resources/messages_it.properties");
    private static final Path ENGLISH = Path.of("src/main/resources/messages.properties");

    /** Le chiavi delle superfici scelte, per prefisso. */
    private static final List<String> SURFACES = List.of("pain.", "morning.", "home.doms", "home.pain",
            "condition.reason.", "explain.readiness", "chat.action.summary.rule", "adapted.why.", "planned.broken.",
            "session.lighter", "planCards.note.deload");

    /**
     * Le chiavi del perché, dove nemmeno il numero che l'atleta ha detto ci sta: accanto a una proposta, «4 su 10» diceva la
     * fascia che l'aveva decisa («una zona che ti fa male (ginocchio, 4 su 10)», «DOMS 4 su 5», «dolore 6 su 10 · −20%»).
     */
    private static final Pattern A_REASON = Pattern.compile("\\.(cause|why|reason|sub|badge)\\.|^home\\.doms$"
            + "|^pain\\.doms\\.head$|^explain\\.readiness|^chat\\.action\\.summary\\.rule"
            + "|^pain\\.gym\\.(advice|adviceLess|noWeight|eased|easedAll|useLess|skip|kept|keptAll|restored)$");

    /**
     * Il numero dell'atleta sulla sua scala, dove lo si chiede o glielo si ripete: «{1}/10», «{0} su 10», «da 1 a 10». È
     * suo come la condizione sulla home, non una regola.
     */
    private static final Pattern THEIR_OWN = Pattern.compile(
            "\\{\\d+\\}\\s*(?:/|su |out of )(?:10|100)\\b|(?:da|from) 1 (?:a|to) 10|^(?:su|out of) 10$");

    /**
     * Una finestra di una regola scritta in lettere: «nei primi tre giorni», «dei prossimi due giorni», «da otto
     * settimane», «for eight weeks». Non «mai due giorni duri di fila» né «two days running»: lì il numero è la regola che
     * «Organizza» dice con le stesse parole, e che resta.
     */
    private static final Pattern A_WINDOW = Pattern.compile("(?i)\\b(?:primi|ultimi|prossimi|first|last|next|per|da|for)"
            + "\\s+(?:the\\s+)?(?:due|tre|quattro|cinque|sei|sette|otto|nove|dieci|two|three|four|five|six|seven|eight"
            + "|nine|ten)\\s+(?:settimane|weeks|giorni|days|ore|hours)\\b");

    @Test
    @DisplayName("nelle frasi del coach niente percentuali, soglie, fasce, punti, finestre, né «Perché:» con la regola")
    void noSentenceStatesARule() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path bundle : List.of(ITALIAN, ENGLISH)) {
            Properties messages = load(bundle);
            for (String key : messages.stringPropertyNames()) {
                if (SURFACES.stream().anyMatch(key::startsWith)) {
                    String broken = whatBreaks(key, messages.getProperty(key));
                    if (broken != null) {
                        found.add(bundle.getFileName() + " " + key + ": " + broken);
                    }
                }
            }
        }
        assertThat(found).as("la proposta e la causa a parole, la regola resta dentro (Luca, 02/11)").isEmpty();
    }

    /**
     * Una guardia fatta di un pattern prova anche il pattern ({@code src/test/CLAUDE.md}): le frasi di prima del 02/11,
     * una per forma, devono essere viste; quelle di adesso, e il numero dell'atleta dove lo si chiede, devono passare.
     */
    @Test
    @DisplayName("la guardia vede ogni forma della regola, e lascia passare la causa a parole")
    void theGuardSeesEveryShape() {
        Map<String, String> before = Map.of(
                "pain.why.moderate", "con un dolore da 3 a 5 su 10 ci si allena, con il 20% in meno.",
                "pain.gym.cause.pain", "una zona che ti fa male ({0}, {1} su 10)",
                "pain.gym.advice", "Myono consiglia {0} kg invece di {1}. Perché: questo esercizio carica {2}, e {3}",
                "pain.gym.kept", "Hai tenuto {0} kg. Se durante una serie il dolore sale sopra 5, fermati.",
                "condition.reason.SLEEP_UNDER_7", "sonno sotto le 7 ore (−5)",
                "morning.badge.ease", "−20%",
                "chat.action.summary.ruleApartLearned", "corsa e palestra in giorni diversi, come fai da otto settimane",
                "pain.choice.pick", "Tocca «Toglile» per togliere le sedute dei primi tre giorni.",
                "home.doms", "Nel check-up di {0} hai segnato DOMS {2} su 5 ({1}). Per 48 ore il 20% in meno.",
                "pain.summary.row", "{0}, {1}: {2}. Why: {3}");
        before.forEach((key, value) -> assertThat(whatBreaks(key, value)).as(key + " = " + value).isNotNull());

        Map<String, String> now = Map.of(
                "pain.gym.advice", "Myono consiglia {0} kg invece di {1}: {2}.",
                "pain.gym.cause.tiredYesterday", "le zone che hai allenato ieri ({0}: {1}) sono ancora stanche",
                "pain.rate.ask", "{0}: quanto fa male adesso, da 1 a 10?",
                "pain.summary.head", "Dolore {1}/10, {0}. Nei prossimi giorni queste sedute caricano la zona:",
                "morning.looked.condition.value", "{0} su 100",
                "chat.action.summary.ruleHardDays", "mai due giorni duri di fila",
                "home.doms", "{2,choice,1#una seduta in arrivo li carica|1<{2} sedute in arrivo li caricano}.");
        now.forEach((key, value) -> assertThat(whatBreaks(key, value)).as(key + " = " + value).isNull());
    }

    /** Cosa dice la regola in questa frase, o null. */
    private static String whatBreaks(String key, String value) {
        if (value.contains("%")) {
            return "una percentuale";
        }
        if (value.contains("Perché:") || value.contains("Why:")) {
            return "il perché tecnico dopo «Perché:»";
        }
        if (value.contains("−")) {
            return "punti tolti";
        }
        if (A_WINDOW.matcher(value).find()) {
            return "la finestra di una regola";
        }
        String text = A_REASON.matcher(key).find() ? value : THEIR_OWN.matcher(value).replaceAll("");
        if (words(text).matches("(?s).*[0-9].*")) {
            return "un numero che non è la proposta né dell'atleta: una soglia, una fascia, una finestra";
        }
        return null;
    }

    /**
     * La frase senza i segnaposto: «{0}», «{1,number}», e di una scelta il selettore («1#», «1<») ma non le sue parole,
     * che sono frasi da guardare come le altre.
     */
    private static String words(String value) {
        return value.replaceAll("(,choice,|\\|)\\d+(?:\\.\\d+)?[#<]", "$1")
                .replaceAll("\\{\\d+,choice,", "")
                .replaceAll("\\{\\d+(?:,[^{}]*)?\\}", "")
                .replace("}", "");
    }

    private static Properties load(Path bundle) throws IOException {
        Properties properties = new Properties();
        try (Reader in = new InputStreamReader(Files.newInputStream(bundle), StandardCharsets.UTF_8)) {
            properties.load(in);
        }
        return properties;
    }
}
