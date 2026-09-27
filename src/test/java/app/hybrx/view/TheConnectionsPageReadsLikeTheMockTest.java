package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.HealthSleepView;
import app.hybrx.dto.HealthStepsView;

/**
 * {@code /connections} si legge come la schermata 25 del mock, con la salute in cima (taglio 9, 27/09; T9-D8).
 *
 * <p><b>Prima</b>: una carta con un paragrafo al posto del titolo, e sotto la carta del telefono due tabelle
 * disegnate dallo script dopo due richieste a ogni apertura - data, sorgente, passi, fuso; risveglio,
 * sorgente, dormito, fuso -, lunghe tre schermate a 360, e senza script vuote. <b>Ora</b> la testata della
 * casa; il telefono in cima e Strava sotto (T9-D8: era Strava sopra, E12); quello che il telefono ha letto
 * scritto dal server (due caselle, due righe, il foglio «I dati letti» aperto anche da {@code ?dati}); la via a mano come
 * riga; in fondo la riga rossa e la riga su di chi sono i dati.
 */
class TheConnectionsPageReadsLikeTheMockTest {

    private static final HealthStepsView STEPS = new HealthStepsView("HEALTH_CONNECT", LocalDate.of(2026, 9, 26),
            "Europe/Rome", 6200);
    private static final HealthStepsView TRAVEL = new HealthStepsView("HEALTHKIT", LocalDate.of(2026, 9, 25),
            "America/New_York", 11430);
    private static final HealthSleepView NIGHT = new HealthSleepView("HEALTH_CONNECT", LocalDate.of(2026, 9, 26),
            "Europe/Rome", 380);

    /**
     * La salute in cima, Strava sotto (T9-D8, Luca, 27/09: <i>«In connection metti salute in cima»</i>). Superava
     * l'ordine di prima (E12, Strava sopra al telefono), e solo l'ordine: Strava tiene la sua carta di sempre.
     * Quello che il telefono ha letto sta con il telefono, sopra Strava; la via a mano dopo.
     */
    @Test
    @DisplayName("la testata della casa, il telefono in cima e Strava sotto, la via a mano come riga")
    void theHealthOnTop() {
        var server = new AccountPages.Connections(true);

        String page = AccountPages.connections(server.get(Map.of()));

        assertThat(TemplatePages.element(page, "class=\"page-top\"")).contains("<h1 class=\"page-title\">Sincronizzazioni</h1>")
                .contains("Da dove arrivano i tuoi allenamenti.");
        int phone = page.indexOf("id=\"salute\"");
        int read = page.indexOf("data-health-read");
        int strava = page.indexOf("id=\"strava-card\"");
        assertThat(phone).as("la carta del telefono").isPositive();
        assertThat(strava).as("il telefono in cima, Strava sotto (T9-D8)").isGreaterThan(phone);
        assertThat(strava).as("e quello che il telefono ha letto sta con il telefono").isGreaterThan(read);
        assertThat(page.indexOf("href=\"/import\"")).as("la via a mano dopo Strava").isGreaterThan(strava);
        assertThat(page).contains("Carica file .FIT a mano")
                .doesNotContain("sync-line").doesNotContain("<table");

        String off = AccountPages.connections(new AccountPages.Connections(false).get(Map.of()));
        assertThat(off).as("a pilota spento resta Strava").contains("id=\"strava-card\"")
                .doesNotContain("id=\"salute\"");
    }

    @Test
    @DisplayName("quello che il telefono ha letto lo scrive il server: i passi, il sonno, e il foglio dei dati")
    void whatWasReadIsWrittenByTheServer() {
        var server = new AccountPages.Connections(true);
        when(server.steps.recent(AccountPages.ATHLETE)).thenReturn(List.of(STEPS, TRAVEL));
        when(server.sleep.recent(AccountPages.ATHLETE)).thenReturn(List.of(NIGHT));
        when(server.sleep.yearAverage(AccountPages.ATHLETE))
                .thenReturn(java.util.Optional.of(new app.hybrx.dto.SleepAverage(432, 200)));

        String page = AccountPages.connections(server.get(Map.of()));
        String read = TemplatePages.element(page, "data-health-read");

        assertThat(read).contains("6.200").contains("ultimo giorno letto: 26/09")
                .contains("7h 12m").contains("media a notte, su 200 notti")
                .contains("href=\"/connections?dati=true#dati\"").contains("href=\"/sessions\"");
        String sheet = TemplatePages.element(read, "id=\"dati\"");
        assertThat(sheet).as("chiuso finché non lo si chiede").doesNotContainPattern("<dialog[^>]*\\sopen[\\s=>]");
        // Il foglio dice quante letture mostra: erano 14 righe su 21 giorni letti, accanto a una casella «su 21
        // notti», e non lo diceva (verifiche del taglio 9, 27/09).
        assertThat(sheet).contains("Le ultime 2 letture, dalla più recente").contains("ultima lettura.");
        assertThat(sheet).contains("11.430").contains("Apple Health").contains("6h 20m")
                .as("il fuso nella riga solo quando non è quello dell'atleta").contains("America/New_York")
                .doesNotContain("Europe/Rome");
    }

    @Test
    @DisplayName("?dati apre «I dati letti» dal server, con la X che torna alla pagina")
    void theServerOpensTheReadSheet() {
        var server = new AccountPages.Connections(true);
        when(server.steps.recent(AccountPages.ATHLETE)).thenReturn(List.of(STEPS));

        String sheet = TemplatePages.element(
                AccountPages.connections(server.get(Map.of(), "dati", "true")), "id=\"dati\"");

        assertThat(sheet).containsPattern("<dialog[^>]*\\sopen[\\s=>]")
                .contains("data-sheet-autoopen-drop=\"dati\"")
                .contains("href=\"/connections\"");
    }

    @Test
    @DisplayName("niente letto, niente caselle; e a pilota spento non si legge niente")
    void nothingReadNothingShown() {
        var server = new AccountPages.Connections(true);
        String page = AccountPages.connections(server.get(Map.of()));
        assertThat(TemplatePages.element(page, "data-health-read")).doesNotContain("tile").doesNotContain("id=\"dati\"");

        var off = new AccountPages.Connections(false);
        String quiet = AccountPages.connections(off.get(Map.of()));
        assertThat(quiet).doesNotContain("data-health-read").doesNotContain("health-privacy-line");
        verifyNoInteractions(off.steps);
        verify(off.sleep, never()).recent(AccountPages.ATHLETE);
    }

    /**
     * Dopo una lettura lo script chiede il blocco di nuovo e lo scambia: la strada che chiede è quella che il
     * controller serve, e il blocco che torna è lo stesso della pagina. A pilota spento non c'è.
     */
    @Test
    @DisplayName("lo script chiede il blocco a una strada che risponde, e riceve lo stesso frammento")
    void theScriptAsksARouteThatAnswers() throws Exception {
        String script = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/static/js/health-sync.js"));
        assertThat(script).contains("root.fetch('/connections/phone-fragment'")
                .contains("querySelector('[data-health-read]')")
                .as("e all'apertura non chiede niente: le tabelle dello script non ci sono più")
                .doesNotContain("api('steps', 'GET')").doesNotContain("api('sleep', 'GET')");

        var server = new AccountPages.Connections(true);
        when(server.steps.recent(AccountPages.ATHLETE)).thenReturn(List.of(STEPS));
        var answer = server.fetch("/connections/phone-fragment");
        assertThat(answer.getModelAndView().getViewName()).isEqualTo("fragments/health-read :: read");
        assertThat(answer.getModelAndView().getModel()).containsKey("healthSteps");

        var off = new AccountPages.Connections(false);
        assertThat(off.fetch("/connections/phone-fragment").getResolvedException())
                .isInstanceOf(app.hybrx.exception.NotFoundException.class);
    }

    @Test
    @DisplayName("in fondo la riga rossa, e sotto di chi sono i dati")
    void theDangerRowAndTheShield() {
        var server = new AccountPages.Connections(true);
        when(server.phoneImports.somethingToErase(AccountPages.ATHLETE)).thenReturn(true);

        String page = AccountPages.connections(server.get(Map.of()));

        String row = TemplatePages.element(page, "record-tile body-row is-danger");
        assertThat(row).contains("Elimina i dati importati").contains("Passi, notti e allenamenti");
        assertThat(page.indexOf("health-privacy-line")).isGreaterThan(page.indexOf("is-danger"));
        assertThat(TemplatePages.element(page, "class=\"health-privacy-line\""))
                .contains("href=\"/privacy-policy\"").contains("Come li usiamo");
    }
}
