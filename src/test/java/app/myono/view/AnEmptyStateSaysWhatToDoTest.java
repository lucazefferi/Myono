package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una schermata vuota dice cosa fare, e lo rende raggiungibile.
 *
 * <p>Il difetto che ha prodotto questa regola: {@code plan.empty=Nessuna scheda.} Una frase che
 * dice che non c'e' niente, finisce, e non porta da nessuna parte - sulla home, dove la carta delle
 * schede senza schede non ha nemmeno un collegamento, era un vicolo cieco con l'aria di una
 * risposta. Accanto c'era {@code dashboard.empty.body}, che nominava UNA delle tre vie d'ingresso
 * (i file .FIT) e non la portava a portata di dito. Sono le prime due schermate che incontra chi si
 * e' appena registrato; quelle scritte bene - {@code history.empty}, {@code memory.empty},
 * {@code trend.empty} - le vede solo chi si allena qui da mesi.
 *
 * <p><b>Cosa controlla davvero.</b> Il messaggio non si ferma all'assenza: o nomina un'azione (un
 * imperativo del vocabolario qui sotto), o dice come lo spazio si riempie (una seconda frase).
 * L'una O l'altra, perche' le due schermate vuote migliori di questa applicazione fanno cose
 * diverse: {@code history.empty} dice "Premi «Esegui scheda»", {@code memory.empty} dice che le
 * note "compaiono man mano che ti alleni". Un solo criterio dei due boccerebbe una delle due.
 *
 * <p><b>E' un pavimento, non una prova.</b> Nessuna scansione di testo sa se una frase e' utile;
 * sa dire se e' una negazione secca, che e' la forma in cui il difetto si presenta ogni volta.
 * Quando un imperativo nuovo non e' in elenco il test diventa rosso su una frase corretta: si
 * aggiunge la parola, che costa una riga ed e' il prezzo di un controllo che non ha opinioni.
 */
class AnEmptyStateSaysWhatToDoTest {

    private static final Path ITALIAN = Path.of("src/main/resources/messages_it.properties");
    private static final Path ENGLISH = Path.of("src/main/resources/messages.properties");

    /**
     * Le chiavi che hanno il nome di una schermata vuota ma non lo sono.
     *
     * <p>Una per una, con il motivo: un elenco di eccezioni senza motivi diventa il posto dove si
     * mette quello che non si ha voglia di sistemare.
     */
    private static final Map<String, String> NOT_AN_EMPTY_STATE = Map.of(
            // Il titolo sopra alla frase, non la frase: l'azione la nomina plan.exercise.emptyBody,
            // venti pixel piu' sotto.
            "plan.exercise.emptyTitle", "e' l'intestazione, il corpo e' emptyBody",
            // Lo stesso in «Scegli la scheda» (24/10): sotto, live.choice.empty dice come crearne una.
            "live.choice.emptyTitle", "e' l'intestazione, il corpo e' live.choice.empty",
            // E nel foglio «Registra un allenamento» (08/12): sotto, manual.card.empty e «Carica la scheda che hai fatto».
            "manual.card.emptyTitle", "e' l'intestazione, il corpo e' manual.card.empty",
            // «Scarico» di «Energia istantanea» (30/12): lo stato «empty» delle energie, con la sua guida accanto.
            "energy.now.empty", "e' il nome di uno stato, la guida e' energy.now.empty.what",
            // "File vuoto": il rifiuto di un caricamento, non una schermata senza contenuti.
            "import.upload.empty", "e' l'errore su un file caricato vuoto");

    /** Le chiavi di errore: dicono che qualcosa e' andato storto, non che non c'e' ancora niente. */
    private static final Pattern AN_ERROR = Pattern.compile("\\.error\\.");

    private static final Set<String> AZIONI_IT = Set.of(
            "premi", "tocca", "aggiungi", "crea", "creane", "importa", "collega", "carica",
            "scrivi", "chiedi", "completa", "fotografa", "segna", "segnane", "scegli", "vai",
            "apri", "inizia", "registra", "esegui", "metti");

    private static final Set<String> ACTIONS_EN = Set.of(
            "press", "tap", "add", "create", "import", "connect", "upload", "write", "ask",
            "complete", "photograph", "log", "choose", "go", "open", "start", "record", "run",
            "put", "take");

    @Test
    @DisplayName("no empty state stops at saying that there is nothing")
    void everyEmptyStateSaysWhatToDo() throws IOException {
        List<String> mute = new ArrayList<>();

        for (Path bundle : List.of(ITALIAN, ENGLISH)) {
            Set<String> verbs = bundle.equals(ITALIAN) ? AZIONI_IT : ACTIONS_EN;
            messagesIn(bundle).forEach((key, text) -> {
                if (!isEmptyState(key)) {
                    return;
                }
                if (!namesAnAction(text, verbs) && !saysHowItFills(text)) {
                    mute.add(bundle.getFileName() + " → " + key + " = " + text);
                }
            });
        }

        assertThat(mute)
                .as("una schermata vuota che si ferma all'assenza: aggiungi l'azione da fare, o"
                        + " la frase che dice come lo spazio si riempie")
                .isEmpty();
    }

    /**
     * Le schermate vuote che nominano qualcosa che non e' sullo stesso schermo.
     *
     * <p>Dire l'azione non basta quando l'azione sta due pagine piu' in la': la dashboard vuota
     * manda alle schede, all'importazione e ai collegamenti. La carta delle schede sulla home mandava a
     * crearne una, con una frase sua; dal 06/10 ha sempre la tessera che porta alla libreria, dove la
     * schermata vuota dice cosa fare e ha il comando. Il resto delle schermate vuote nomina un comando che
     * si vede da li', quindi non ha bisogno di un collegamento e non ne ha uno.
     *
     * <p>Ritagliato sull'elemento di cui si parla, non sul file: un {@code contains} su tutta la
     * pagina della dashboard troverebbe {@code @{/import}} nel menu e sarebbe verde il giorno in
     * cui il collegamento sparisce da qui.
     */
    @Test
    @DisplayName("the empty states whose way out is elsewhere carry it as a link")
    void thewayOutIsReachable() throws IOException {
        String emptyDashboard = region(
                Path.of("src/main/resources/templates/dashboard/index.html"),
                "<section[^>]*\\bdashboard-empty\\b.*?</section>");

        assertThat(emptyDashboard)
                .as("la dashboard vuota porta alle tre vie d'ingresso invece di nominarne una")
                .contains("@{/allenamento}", "@{/import}", "@{/connections}");

        String planDoors = region(
                Path.of("src/main/resources/templates/fragments/plan-card.html"),
                "<div class=\"next-commands plan-doors\">.*?</div>");

        assertThat(planDoors)
                .as("la palestra di oggi porta sempre a «Scegli la scheda», che senza schede dice di crearne una (era la "
                        + "libreria, fino al 24/10)")
                .contains("th:href=\"@{/allenamento}\"").doesNotContain("th:if");
    }

    private static boolean isEmptyState(String key) {
        String last = key.substring(key.lastIndexOf('.') + 1);
        return last.startsWith("empty")
                && !NOT_AN_EMPTY_STATE.containsKey(key)
                && !AN_ERROR.matcher(key).find();
    }

    /** Un imperativo, con il confine intorno: {@code crea} non deve accendersi su {@code creare}. */
    private static boolean namesAnAction(String text, Set<String> verbs) {
        for (String verb : verbs) {
            if (Pattern.compile("\\b" + verb + "\\b", Pattern.CASE_INSENSITIVE).matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Una seconda frase, cioe' qualcosa dopo l'assenza.
     *
     * <p>Il separatore vuole lo spazio dopo, altrimenti {@code .FIT} e {@code 1.5} contano come
     * fine di una frase; e quello che segue deve avere della sostanza, altrimenti un punto messo
     * male basterebbe a passare.
     */
    private static boolean saysHowItFills(String text) {
        Matcher separator = Pattern.compile("[.:;]\\s").matcher(text);
        while (separator.find()) {
            if (text.substring(separator.end()).trim().length() >= 10) {
                return true;
            }
        }
        return false;
    }

    /** Il bundle, con le righe spezzate da {@code \} ricomposte. */
    private static Map<String, String> messagesIn(Path bundle) throws IOException {
        Map<String, String> messages = new LinkedHashMap<>();
        String pendingKey = null;
        StringBuilder pendingValue = new StringBuilder();

        for (String raw : Files.readAllLines(bundle, StandardCharsets.UTF_8)) {
            String line = pendingKey == null ? raw : raw.strip();
            if (pendingKey == null) {
                int equals = line.indexOf('=');
                if (equals <= 0 || line.startsWith("#")
                        || !line.substring(0, equals).matches("[\\w.]+")) {
                    continue;
                }
                pendingKey = line.substring(0, equals);
                pendingValue.setLength(0);
                line = line.substring(equals + 1);
            }
            if (line.endsWith("\\")) {
                pendingValue.append(line, 0, line.length() - 1).append(' ');
                continue;
            }
            pendingValue.append(line);
            messages.put(pendingKey, pendingValue.toString().strip());
            pendingKey = null;
        }
        return messages;
    }

    private static String region(Path page, String around) throws IOException {
        List<String> found = regions(page, around);
        assertThat(found).as("l'elemento che questo test ritaglia da " + page).hasSize(1);
        return found.get(0);
    }

    private static List<String> regions(Path page, String around) throws IOException {
        String markup = Files.readString(page, StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile(around, Pattern.DOTALL).matcher(markup);
        List<String> found = new ArrayList<>();
        while (matcher.find()) {
            found.add(matcher.group());
        }
        assertThat(found)
                .as("niente da controllare in " + page.getFileName().toString()
                        .toLowerCase(Locale.ROOT) + ": il ritaglio non trova piu' niente")
                .isNotEmpty();
        return found;
    }
}
