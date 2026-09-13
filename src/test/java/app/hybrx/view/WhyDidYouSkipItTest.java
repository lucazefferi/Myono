package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.SkipReason;

/**
 * Il box che chiede perché una seduta non è stata fatta.
 *
 * <p><b>Chiesto così:</b> <i>"quando si rileva la non esecuzione di un'attività pianificata, il
 * giorno dopo deve apparire un box che chiede perché hai saltato quell'allenamento"</i>, con cinque
 * voci e una domanda diversa dietro ognuna.
 *
 * <p><b>E il motivo per cui serve</b> sta nella frase accanto: <i>"un allenamento saltato va
 * considerato per ciò che è, saltato, ma non necessariamente deve essere recuperato — sennò, se
 * salto tutti gli allenamenti, domenica mi direbbe di fare tre sedute di palestra, sei km di
 * camminata e venti di corsa per chiudere la settimana?"</i> Senza il motivo, l'unica cosa che si
 * può fare di un buco è sottrarlo dal bersaglio.
 */
class WhyDidYouSkipItTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/skip-box.html");
    private static final Path DASHBOARD =
            Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/PlannedSessionService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Le cinque voci ci sono tutte, e ognuna arriva al server come la sua categoria. */
    @Test
    @DisplayName("ci sono cinque risposte, una per motivo")
    void allFiveReasonsAreOffered() throws IOException {
        String fragment = read(FRAGMENT);

        // La copia c'e' per tutte e cinque, in tutte e due le lingue. Cercarla nel template
        // funzionerebbe solo per le due scritte a mano: le altre tre costruiscono la chiave
        // dall'enum, ed e' proprio la cosa che le rende aggiungibili senza toccare il template.
        for (String bundle : new String[] {"/messages.properties", "/messages_it.properties"}) {
            java.util.Properties copy = new java.util.Properties();
            try (var in = WhyDidYouSkipItTest.class.getResourceAsStream(bundle)) {
                copy.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
            }
            for (SkipReason why : SkipReason.values()) {
                assertThat(copy.getProperty("skipbox.why." + why.messageSuffix()))
                        .as("%s: il testo della voce %s", bundle, why)
                        .isNotNull().isNotBlank();
                if (why.asksWhy()) {
                    assertThat(copy.getProperty("skipbox.ask." + why.messageSuffix()))
                            .as("%s: e la domanda che segue %s", bundle, why)
                            .isNotNull().isNotBlank();
                }
            }
        }
        assertThat(fragment)
                .as("le due voci senza <details> passano la categoria in un campo nascosto")
                .contains("name=\"why\" value=\"UNEXPECTED\"")
                .contains("name=\"why\" value=\"MOVED\"");
        assertThat(fragment)
                .as("e le tre che chiedono di scrivere la passano dall'enum, così aggiungerne una"
                        + " quarta non richiede di toccare il template")
                .contains("th:each=\"why : ${T(app.hybrx.model.SkipReason).values()}\"")
                .contains("th:if=\"${why.asksWhy()}\"");
    }

    /**
     * Spostare non è saltare, ed è l'unico ramo che lascia la seduta aperta.
     *
     * <p>Contarla come mancata direbbe che è andata perduta una seduta che l'atleta ha semplicemente
     * rimandato — il contrario di quello che ha appena dichiarato scegliendo quella voce.
     */
    @Test
    @DisplayName("\"la faccio un altro giorno\" sposta la seduta invece di chiuderla")
    void movingIsNotSkipping() throws IOException {
        String service = read(SERVICE);

        int moved = service.indexOf("if (why == SkipReason.MOVED) {");
        assertThat(moved).as("il ramo esiste").isGreaterThan(-1);

        String branch = service.substring(moved, service.indexOf("session.skip(why);", moved));
        assertThat(branch)
                .as("sposta")
                .contains("session.moveTo(moveTo)");
        assertThat(branch)
                .as("e non chiude: una seduta rimandata non è una seduta saltata")
                .doesNotContain("session.skip(");

        // E il vincolo in migrazione dice la stessa cosa, così il database non può contenere una
        // riga che si contraddice: "saltata perché spostata" non è un motivo di salto.
        assertThat(read(Path.of(
                "src/main/resources/db/migration/V76__why_the_session_was_skipped.sql")))
                .contains("CHECK (skip_reason IS NULL")
                .doesNotContain("'MOVED'");
    }

    /** Quello che l'atleta scrive diventa una sua nota, non un'etichetta sulla riga. */
    @Test
    @DisplayName("il testo libero finisce nelle note dell'atleta")
    void thefreeTextBecomesANote() throws IOException {
        String service = read(SERVICE);

        assertThat(service)
                .contains("memory.remember(userId,")
                .as("come un racconto dell'atleta su di sé, che è quello che è — così invecchia e"
                        + " viene rimesso in discussione come le altre note")
                .contains("MemorySource.SELF_REPORT");
        assertThat(service)
                .as("con la disciplina e il giorno dentro, o fra un mese sarebbe una frase senza"
                        + " appiglio")
                .contains("\" previsto il \"");
    }

    /**
     * La scheda compare solo quando c'è qualcosa da chiedere, e la condizione sta nel posto giusto.
     *
     * <p>{@code th:replace} ha precedenza 100 e {@code th:if} 300: sulla stessa etichetta
     * l'inclusione avviene comunque e la condizione non decide niente. È la trappola che in questo
     * progetto ha morso cinque volte.
     */
    @Test
    @DisplayName("la condizione sta dentro il frammento, non sul tag che lo include")
    void theConditionIsWhereItCanDecide() throws IOException {
        assertThat(read(FRAGMENT))
                .as("su un th:block dentro il frammento, dove nessun th:replace le passa davanti")
                .contains("<th:block th:fragment=\"skipBox\" th:if=\"${skipAsk != null}\">");
        assertThat(read(DASHBOARD))
                .as("e la pagina lo include e basta")
                .contains("<div th:replace=\"~{fragments/skip-box :: skipBox}\"></div>");
    }

    /** Una domanda alla volta: tre schede aperte insieme sono un modulo, e un modulo si chiude. */
    @Test
    @DisplayName("si chiede di una seduta sola, la più vecchia")
    void oneQuestionAtATime() throws IOException {
        assertThat(read(Path.of("src/main/java/app/hybrx/controller/DashboardController.java")))
                .contains("planned.missed(user.id()).stream().findFirst().orElse(null)");
    }
}
