package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Uscire dalla configurazione, e tornare indietro dentro di essa.
 *
 * <p><i>"Il tasto esci dalla configurazione mi porta su una pagina di errore, inoltre devo poter
 * fare anche indietro nei vari step della configurazione."</i>
 *
 * <p>La pagina di errore era una NullPointerException, ed e' il tipo di difetto che si legge come
 * corretto: {@code EXITS.contains(to)} con {@code EXITS} costruita da {@code List.of}. Le collezioni
 * immutabili del JDK non rispondono false a {@code contains(null)} - lanciano. E il bottone non
 * manda nessun {@code to}, perche' non ha un posto preferito dove andare: quindi non falliva ogni
 * tanto, falliva sempre.
 */
class OnboardingExitTest {

    @Test
    @DisplayName("senza destinazione si esce sulla dashboard, non in una pagina di errore")
    void noDestinationMeansTheDashboard() {
        assertThat(OnboardingController.exitTo(null)).isEqualTo("/dashboard");
    }

    @Test
    @DisplayName("le uscite dichiarate sono rispettate, e /planned non lo è più")
    void thedeclaredExitsAreHonoured() {
        assertThat(OnboardingController.exitTo("/dashboard")).isEqualTo("/dashboard");
        // «La tua prima settimana» portava a /planned: e' andata il 09/10 con la settimana proposta (L7), e con lei
        // l'uscita.
        assertThat(OnboardingController.exitTo("/planned")).isEqualTo("/dashboard");
        // «Nel tuo profilo» chiude anche lei dal taglio 10 (T10-D21): era un collegamento, e lasciava la
        // configurazione aperta.
        assertThat(OnboardingController.exitTo("/profile")).isEqualTo("/profile");
        assertThat(OnboardingController.exitTo("/goals")).isEqualTo("/goals");
    }

    /**
     * E tutto il resto torna alla dashboard.
     *
     * <p>Un percorso che arriva da una richiesta e finisce in un redirect e' un open redirect finche'
     * qualcuno non lo confronta con un elenco chiuso: {@code //evil.example} e' un URL relativo al
     * protocollo che quasi tutti i browser seguono fuori dal sito.
     */
    @Test
    @DisplayName("qualunque altra destinazione non viene seguita")
    void anythingElseIsRefused() {
        assertThat(OnboardingController.exitTo("//evil.example")).isEqualTo("/dashboard");
        assertThat(OnboardingController.exitTo("https://evil.example")).isEqualTo("/dashboard");
        assertThat(OnboardingController.exitTo("/profile/edit")).isEqualTo("/dashboard");
        assertThat(OnboardingController.exitTo("/profile?x")).isEqualTo("/dashboard");
        assertThat(OnboardingController.exitTo("")).isEqualTo("/dashboard");
    }

    /**
     * Indietro c'e', ed e' un collegamento: non cambia niente, riapre un passo gia' attraversato.
     *
     * <p>Salta soltanto i passi che a questo atleta non vengono chiesti - chi non dichiara la
     * palestra non deve ritrovarsi le schede tornando indietro - e non salta quelli gia' risposti,
     * che sono esattamente quelli che si torna a vedere.
     */
    @Test
    @DisplayName("ogni passo che fa una domanda offre l'indietro, tranne il primo")
    void everyStepButTheFirstCanGoBack() throws IOException {
        String shell = Files.readString(
                Path.of("src/main/resources/templates/fragments/onboarding-shell.html"),
                StandardCharsets.UTF_8);
        String service = Files.readString(
                Path.of("src/main/java/app/hybrx/service/OnboardingService.java"),
                StandardCharsets.UTF_8);

        assertThat(shell)
                .contains("th:if=\"${previousStepId != null}\"")
                .contains("th:href=\"@{'/welcome/' + ${previousStepId}}\"")
                .contains("th:text=\"#{onboarding.back}\"");
        assertThat(service)
                .contains("public Optional<OnboardingStep> previousBefore(UUID userId, OnboardingStep current)")
                .as("indietro non salta un passo perche' e' gia' risposto: e' quello che si vuole rivedere")
                .contains("if (all[i].asksSomething() && appliesTo(userId, all[i])) {");
    }
}
