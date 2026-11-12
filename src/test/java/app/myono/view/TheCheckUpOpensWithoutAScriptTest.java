package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.controller.DailyCheckInController;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.DailyCheckInService;
import app.myono.util.RateLimiter;

/**
 * Le due porte del check-up sulla home fanno qualcosa anche senza JavaScript.
 *
 * <p>Con lo script aprono il foglio dal basso, lì sulla home. Senza, un {@code <button>} che apre
 * un {@code <dialog>} non apre niente: era così anche prima del 26/09 (la carta sotto l'anello si
 * piegava e si apriva, ma il suo «Inizia il check-up» restava fermo). Adesso le porte sono
 * collegamenti veri a {@code /check-up?compila=true}, e quella pagina manda il foglio <b>già
 * aperto</b> ({@code open}, con {@code data-sheet-autoopen}): senza script è un pannello nel flusso
 * sotto la carta ({@code checkin.css}, {@code scripting: none}), con lo script {@code app.js} lo
 * riapre modale — lo stesso patto del foglio «Fissa una gara o un evento».
 *
 * <p>Resa, e attraverso il resolver delle viste: il foglio ha i {@code th:field} del modulo, che
 * senza il {@code RequestContext} di Spring non si rendono.
 */
class TheCheckUpOpensWithoutAScriptTest {

    @Test
    @DisplayName("/check-up?compila=true manda il foglio aperto, /check-up no")
    void theSheetArrivesOpenOnlyWhenAsked() throws Exception {
        assertThat(sheetOf(page(true)))
                .as("chiesto dalla home: il foglio arriva aperto, e lo script lo rifà modale")
                .contains("open=\"open\"")
                .contains("data-sheet-autoopen");
        assertThat(sheetOf(page(false)))
                .as("arrivando dal menu si legge la pagina: il foglio resta chiuso finche' non lo si chiede")
                .doesNotContain("open=\"open\"")
                .doesNotContain("data-sheet-autoopen");
    }

    /**
     * <b>E il salva, senza script, salva.</b> Il bottone arrivava dal server gia' disabilitato
     * ({@code th:disabled} finche' le cinque scelte non c'erano), e a riabilitarlo era lo script: un
     * foglio aperto senza script si compilava e non si mandava. Adesso lo disabilita soltanto
     * {@code checkin.js} (lo fa appena parte, prima che il foglio si veda), e senza script a
     * rifiutare un modulo incompleto sono i cinque {@code required} del browser e poi il server.
     */
    @Test
    @DisplayName("il salva del foglio arriva abilitato: lo spegne lo script, non il server")
    void theSaveIsNotDeadWithoutAScript() throws Exception {
        String main = page(true);
        int button = main.indexOf("data-checkin-submit");
        assertThat(button).as("il salva c'e'").isGreaterThan(-1);
        String tag = main.substring(main.lastIndexOf("<button", button), main.indexOf('>', button));
        assertThat(tag).doesNotContainPattern("(?<![-\\w])disabled(?![-\\w])");
        assertThat(main)
                .as("e le cinque scale le chiede il browser")
                .contains("required");
    }

    /**
     * <b>Un salvataggio rifiutato riapre il foglio, anche senza script.</b>
     *
     * <p>Senza script si arriva qui da una delle due porte della home, su {@code ?compila=true}, e
     * si salva. Se il server rifiuta (dodici all'ora, o valori manomessi) rimanda a {@code /check-up}
     * senza {@code compila}, con l'errore in un flash: il foglio arrivava chiuso, e l'errore - che sta
     * dentro al foglio - con lui. Con lo script lo riapriva {@code data-open-on-error}; senza, chi
     * aveva appena premuto «Salva» non vedeva né l'errore né «salvato» (verifiche del 26/09). Il
     * foglio delle gare fa già così ({@code eventError}).
     */
    @Test
    @DisplayName("un check-up rifiutato torna con il foglio aperto e l'errore dentro")
    void aRefusedSaveComesBackOpen() throws Exception {
        String main = page(false, model -> model.addAttribute("checkInErrorKey", "checkin.error.tooFast"));

        assertThat(sheetOf(main)).contains("open=\"open\"").contains("data-sheet-autoopen");
        int sheet = main.indexOf("<dialog class=\"checkin-dialog\"");
        assertThat(main.substring(sheet, main.indexOf("</dialog>", sheet)))
                .as("e l'errore sta nel foglio aperto")
                .contains("checkin-error");
    }

    /**
     * <b>«Inizia il check-up» della pagina fa qualcosa anche senza script.</b> Era un
     * {@code <button type="button">} che apriva il {@code <dialog>} solo con lo script: senza, un
     * bottone fermo (verifiche del 26/09). Adesso è un collegamento a {@code ?compila=true}, come le
     * due porte della home, e con lo script {@code checkin.js} lo ferma e apre il foglio sul posto.
     */
    @Test
    @DisplayName("«Inizia il check-up» e' un collegamento vero alla pagina con il foglio aperto")
    void theStartIsALinkWithoutAScript() throws Exception {
        String main = page(false, model -> { });
        int door = main.indexOf("checkin-open");
        assertThat(door).as("il comando della carta c'e'").isGreaterThan(-1);
        String tag = main.substring(main.lastIndexOf('<', door), main.indexOf('>', door));
        assertThat(tag)
                .startsWith("<a")
                .contains("href=\"/check-up?compila=true\"")
                .contains("data-checkin-open");
    }

    /** Il tag d'apertura del foglio, dove stanno i due attributi di cui si parla. */
    private static String sheetOf(String main) {
        int at = main.indexOf("<dialog class=\"checkin-dialog\"");
        assertThat(at).as("il foglio c'e'").isGreaterThan(-1);
        return main.substring(at, main.indexOf('>', at));
    }

    private static String page(boolean compila) throws Exception {
        return page(compila, model -> { });
    }

    /** La pagina, con quello che il flash avrebbe gia' messo nel modello prima dell'handler. */
    private static String page(boolean compila,
            java.util.function.Consumer<ExtendedModelMap> flash) throws Exception {
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "Giulia", Role.USER));
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        when(checkIns.today(athlete)).thenReturn(Optional.empty());
        when(checkIns.history(any(), anyInt())).thenReturn(null);
        DailyCheckInController controller =
                new DailyCheckInController(checkIns, users, mock(RateLimiter.class), 12, org.mockito.Mockito.mock(app.myono.service.DashboardService.class));

        ExtendedModelMap model = new ExtendedModelMap();
        flash.accept(model);
        String view = controller.page("30", compila, model, null);
        return TheHomeRendersWholeTest.renderMain(view, model);
    }
}
