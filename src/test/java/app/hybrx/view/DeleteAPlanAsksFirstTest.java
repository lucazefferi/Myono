package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.ResourceBundle;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il comando che elimina un piano, la domanda che fa prima, e dove sta scritto l'elenco.
 *
 * <p><b>Chiesto così:</b> <i>"Devo poter eliminare un piano di allenamento e conseguentemente tutti
 * gli allenamenti programmati in quel piano devono sparire ovunque"</i> — e, subito dopo,
 * <i>"se uno schiaccia elimina mostra alert «eliminando questo piano di allenamento eliminerai tutti
 * gli allenamenti correlati, sei sicuro?» e bottoni «no, tienilo» e «sì, eliminalo»"</i>.
 *
 * <p>Tre cose si possono perdere senza che niente diventi rosso, e sono queste tre.
 */
class DeleteAPlanAsksFirstTest {

    private static final Path PAGE =
            Path.of("src/main/resources/templates/training/programme.html");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    private static String source(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("ogni piano dell'elenco porta il suo comando, e il comando porta il suo piano")
    void everyPlanCarriesItsOwnDeleteCommand() throws IOException {
        String page = read(PAGE);

        assertThat(page).contains("th:each=\"plan : ${plans}\"");
        assertThat(page).contains("th:action=\"@{/programma/elimina}\"");
        assertThat(page)
                .as("l'id del piano viaggia nascosto: senza, il comando cancellerebbe «un piano»"
                        + " e il server dovrebbe indovinare quale")
                .contains("name=\"piano\" th:value=\"${plan.id()}\"");
    }

    /**
     * <b>L'elenco sta fuori dal ramo del programma</b>, ed è la cosa meno ovvia di tutte.
     *
     * <p>Chi si ritrova il calendario pieno di piani sovrapposti è, quasi sempre, senza un blocco
     * aperto: i suoi piani sono tutti abbandonati. Un elenco scritto dentro il ramo del programma
     * sarebbe invisibile esattamente alla persona per cui esiste.
     *
     * <p>Dal 25/09 il secondo ramo - il modulo per chi non ha un blocco - non c'è più: il modulo è il
     * foglio «Fissa una gara o un evento», sotto il comando in cima. Resta la metà che conta:
     * l'elenco viene prima del {@code th:if} che apre il programma.
     */
    @Test
    @DisplayName("l'elenco dei piani si vede anche senza un blocco aperto")
    void theListIsOutsideBothBranches() throws IOException {
        String page = read(PAGE);

        int list = page.indexOf("id=\"piani\"");
        int programme = page.indexOf("${generatorOn and cycle != null");

        assertThat(list).as("l'elenco c'e'").isNotNegative();
        assertThat(programme).isNotNegative();
        assertThat(list).as("prima del programma").isLessThan(programme);
        assertThat(page)
                .as("e il modulo in pagina non c'e' piu': e' il foglio sotto il comando")
                .doesNotContain("${generatorOn and cycle == null}")
                .doesNotContain("/programma/apri")
                .contains("~{fragments/athlete-events :: eventSheet}");
    }

    /**
     * La conferma passa dal dialogo di casa. Non si può scrivere un {@code onclick}: la
     * Content-Security-Policy lo scarta senza dire niente, ed è già successo — le conferme prima di
     * ogni cancellazione erano sparite tutte insieme, in silenzio, per quella ragione.
     */
    @Test
    @DisplayName("il bottone chiede prima, e chiede con le parole dell'azione")
    void thePressAsksBeforeItDeletes() throws IOException {
        String page = read(PAGE);
        int button = page.indexOf("th:action=\"@{/programma/elimina}\"");
        String command = page.substring(button, page.indexOf("</form>", button));

        assertThat(command)
                .as("la domanda")
                .contains("data-confirm=#{programme.plans.confirm}")
                .as("e le due risposte, che sono state chieste con le loro parole:"
                        + " «no, tienilo» e «si, eliminalo»")
                .contains("data-confirm-yes=#{programme.plans.confirm.yes}")
                .contains("data-confirm-no=#{programme.plans.confirm.no}");
    }

    @Test
    @DisplayName("il dialogo ha i due bottoni che lo script deve poter rinominare")
    void theDialogueExposesItsTwoAnswers() throws IOException {
        String layout = read(LAYOUT);

        assertThat(layout).contains("id=\"confirm-yes\"").contains("id=\"confirm-no\"");
    }

    /**
     * <b>Il dialogo è uno per tutta l'applicazione</b>, quindi un'azione che ne rinomina i bottoni
     * deve rimetterli a posto: senza, la conferma successiva — un'altra, altrove — chiederebbe di
     * cancellare l'account offrendo «No, tienilo». È la famiglia di difetti che questo progetto
     * conosce meglio: si rende, quindi niente diventa rosso.
     *
     * <p>Si verifica la proprietà e non il testo: le due etichette si riscrivono <b>a ogni
     * apertura</b>, e il ramo che le rimette a posto è lo stesso che le assegna. Un ramo solo — «se
     * l'azione porta le sue parole, scrivile» — passerebbe questa prova se fosse scritto male, ma
     * non passa quella sul valore di partenza letto una volta sola, prima di qualunque assegnazione.
     */
    @Test
    @DisplayName("e le parole tornano quelle di prima per la conferma successiva")
    void theLabelsGoBackAfterwards() throws IOException {
        String script = source(SCRIPT);

        assertThat(script)
                .as("i valori di partenza si leggono una volta, all'avvio")
                .contains("var yesByDefault = yes && yes.textContent;")
                .contains("var noByDefault = no && no.textContent;");
        assertThat(script)
                .as("e ogni apertura riassegna tutte e due: e' il ripiego che fa da ripristino")
                .contains("button.dataset.confirmYes) || yesByDefault")
                .contains("button.dataset.confirmNo) || noByDefault");
        assertThat(script.indexOf("var yesByDefault"))
                .as("letti prima di essere sovrascritti, se no il valore di partenza"
                        + " e' gia' quello dell'azione precedente")
                .isLessThan(script.indexOf("button.dataset.confirmYes"));
    }

    /**
     * Le parole sono state dettate, e sono due bottoni: una prova che controlla solo che le chiavi
     * esistano lascerebbe passare «Annulla» e «Conferma» rimessi lì dentro dal prossimo che riordina
     * il bundle.
     */
    @Test
    @DisplayName("la domanda e le due risposte dicono quello che è stato chiesto")
    void theWordingIsTheOneAsked() {
        ResourceBundle italian = ResourceBundle.getBundle("messages", Locale.ITALIAN);

        assertThat(italian.getString("programme.plans.confirm"))
                .as("«eliminando questo piano di allenamento eliminerai tutti gli allenamenti"
                        + " correlati, sei sicuro?»")
                .contains("tutti gli allenamenti")
                .endsWith("Sei sicuro?");
        assertThat(italian.getString("programme.plans.confirm.yes")).isEqualTo("Sì, eliminalo");
        assertThat(italian.getString("programme.plans.confirm.no")).isEqualTo("No, tienilo");

        ResourceBundle english = ResourceBundle.getBundle("messages", Locale.ENGLISH);
        assertThat(english.getString("programme.plans.confirm.yes")).isNotBlank();
        assertThat(english.getString("programme.plans.confirm.no")).isNotBlank();
    }

    /**
     * I conti dell'elenco passano da {@code choice}: un piano che tiene una seduta sola arriva sullo
     * schermo di qualcuno, e «1 allenamenti in calendario» è la frase che ci si trova. La prova le
     * <b>formatta davvero</b>, perché un formato malscritto esplode al rendering e in un diff sembra
     * a posto.
     */
    @Test
    @DisplayName("i numeri dell'elenco si accordano con quello che contano")
    void theCountsAgreeWithTheirNumber() {
        ResourceBundle italian = ResourceBundle.getBundle("messages", Locale.ITALIAN);

        assertThat(format(italian, "programme.plans.upcoming", 0))
                .as("corto come gli altri: la colonna di destra della riga ha una larghezza sola, e"
                        + " «nessun allenamento» a 360 punti lasciava al nome del piano cinque lettere")
                .isEqualTo("0 allenamenti");
        assertThat(format(italian, "programme.plans.upcoming", 1)).isEqualTo("1 allenamento");
        assertThat(format(italian, "programme.plans.upcoming", 42)).isEqualTo("42 allenamenti");
        ResourceBundle english = ResourceBundle.getBundle("messages", Locale.ENGLISH);
        assertThat(new java.text.MessageFormat(english.getString("programme.plans.upcoming"),
                Locale.ENGLISH).format(new Object[] {1})).isEqualTo("1 session");
        assertThat(new java.text.MessageFormat(english.getString("programme.plans.upcoming"),
                Locale.ENGLISH).format(new Object[] {42})).isEqualTo("42 sessions");
        assertThat(format(italian, "programme.plans.done", 1)).contains("1 già fatto");
        assertThat(format(italian, "programme.plans.done", 3)).contains("3 già fatti");
        // La riga dei piani sull'agenda (dal 26/09 una riga d'elenco, e la chiave corta).
        assertThat(format(italian, "planned.plans.count", 2)).isEqualTo("2 piani si sommano");
        assertThat(format(italian, "planned.plans.count", 3)).isEqualTo("3 piani si sommano");
        assertThat(new java.text.MessageFormat(english.getString("planned.plans.count"),
                Locale.ENGLISH).format(new Object[] {2})).isEqualTo("2 plans add up");
    }

    private static String format(ResourceBundle bundle, String key, Object argument) {
        return new java.text.MessageFormat(bundle.getString(key), Locale.ITALIAN)
                .format(new Object[] {argument});
    }
}
