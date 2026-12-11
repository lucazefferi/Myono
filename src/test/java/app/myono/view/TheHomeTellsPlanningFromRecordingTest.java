package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.controller.ManualActivityController;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ManualActivityService;
import app.myono.service.ManualEffort;

/**
 * <b>Sulla home «Aggiungi attività» programma, e «Registra un allenamento» registra quello che è già fatto</b> (06/10).
 *
 * <p>Luca, con lo screenshot della home: <i>«aggiungi attività ti permette di inserire un'attività che nessuno ha
 * tracciato, però essendo nella home page sotto al calendario mi confondo [...] l'utente immagino che vedendola creda che
 * serva per inserire un'attività da fare [...] mi aspetto che al clic di aggiungi attività mi si apra lo stesso foglio
 * [...] come quando sono nel calendario e clicco il più nel giorno [...] e magari spostare quella aggiungi attività in
 * un'altra parte»</i>; sul mock, <i>«Vai procedi»</i>.
 *
 * <p>Quindi la tessera sotto la settimana porta al foglio «Nuova seduta» (dal 09/10 sull'agenda, {@code /planned?nuova}), che salvando
 * torna alla home ({@code da=dashboard}); l'inserimento a mano si chiama «Registra un allenamento» e sta in «Attività
 * recenti», sotto quello che è già stato fatto - anche per chi non ha ancora niente, dove la sezione c'è per lui.
 */
class TheHomeTellsPlanningFromRecordingTest {

    private static String home() throws Exception {
        return new HomePages().render(Map.of());
    }

    /**
     * Dal 03/11 la tessera sotto la settimana è «Crea un piano», con il più (Luca, con la cattura e la tessera cerchiata: *«Questo
     * bottone diventa crea un piano»*, *«Sempre con il più così»*, *«se interagito porta alla creazione dei piani»*). «Che attività
     * aggiungi?» resta, e si apre dalla barra delle azioni.
     */
    @Test
    @DisplayName("sotto la settimana «Crea un piano», col più, porta a «Nuovo piano»; «Che attività aggiungi?» resta nella barra")
    void addingUnderTheWeekAsksFirst() throws Exception {
        String page = home();
        String plan = TemplatePages.element(page, "id=\"sezione-programma\"");
        String commands = TemplatePages.element(plan, "class=\"next-commands\"");

        assertThat(commands).contains("href=\"/piani/nuovo\"").contains(">Crea un piano<")
                .contains("<span class=\"manual-entry-plus\" aria-hidden=\"true\">+</span>")
                .doesNotContain(">Aggiungi attività<").doesNotContain("data-sheet-open=\"add-activity\"");
        assertThat(page).as("il foglio della scelta resta nella home: lo apre la barra delle azioni")
                .contains("id=\"add-activity\"");
        assertThat(plan).as("il foglio dell'allenamento fatto non sta più sotto la settimana")
                .doesNotContain("id=\"manual-sheet\"");
    }

    /**
     * Luca, 03/11, scegliendo fra i mock la piccola scheda: *«il bottone [...] aggiungi attività, mettilo lì su quella scheda prima
     * dell'ultima attività eseguita»*, *«Il più colorato uguale al più che ti ho mandato prima, e [...] toccando più ti porta alla
     * sezione dove puoi aggiungere un'attività»*, e nel testo *«avvia, registra o programma un'attività»*. Su due righe volute, e
     * non andate a capo dove capita (*«Si due righe non mi piace, piuttosto ingrandisci il font e porta programma un'attività nella
     * seconda riga»*): la seconda è una riga sua.
     */
    @Test
    @DisplayName("in «Attività recenti», nella riga del titolo, il più apre «Che attività aggiungi?»")
    void addingSitsAboveTheLastSession() throws Exception {
        String recent = TemplatePages.element(home(), "id=\"sezione-allenamenti\"");
        String tile = TemplatePages.element(recent, "class=\"next-commands next-commands-one recent-add\"");
        assertThat(tile).contains("data-sheet-open=\"add-activity\"")
                .contains("href=\"/dashboard?aggiungi=#aggiungi-attivita\"")
                .contains("<span class=\"manual-entry-plus\" aria-hidden=\"true\">+</span>")
                .contains("<span class=\"manual-entry-what\">Avvia o registra un allenamento</span>");
        assertThat(TemplatePages.element(recent, "class=\"recent-head\"")).as("nella riga del titolo, dal 11/12")
                .contains("sezione-allenamenti-titolo").contains("recent-add");
    }

    @Test
    @DisplayName("«Registra un allenamento» non è più un bottone in «Attività recenti»: il suo foglio resta, uno solo (22/11)")
    void recordingSitsUnderWhatWasDone() throws Exception {
        String page = home();

        assertThat(page).as("il banco non ha storico: la sezione c'è lo stesso, per il comando")
                .contains("id=\"sezione-allenamenti-titolo\"");
        String recent = TemplatePages.element(page, "id=\"sezione-allenamenti\"");
        assertThat(recent).as("Davide, 22/11: «Elimina il bottone di sotto registra un allenamento, perché è ridondante»")
                .doesNotContain("manual-entry-done");
        assertThat(recent).contains("id=\"manual-sheet\"");
        assertThat(page.indexOf("id=\"manual-sheet\"")).as("un foglio solo")
                .isEqualTo(page.lastIndexOf("id=\"manual-sheet\""));
        String sheet = TemplatePages.element(recent, "id=\"manual-sheet\"");
        assertThat(sheet).contains(">Già fatto<").contains(">Registra un allenamento</h2>");
    }

    /**
     * <b>Salvato dalla home, si atterra sul riquadro</b>: il comando sta in «Attività recenti», e il ritorno del
     * controller nomina quella sezione. I due lati: l'ancora del redirect, per HTTP, e l'id della home resa con il flash
     * che il controller ha messo, con dentro il riquadro del passo e delle calorie. Prima si tornava in cima alla home.
     */
    @Test
    @DisplayName("salvato dalla home, il ritorno nomina la sezione che ha il riquadro con passo e calorie")
    void aSaveFromTheHomeLandsOnItsBox() throws Exception {
        UUID athlete = UUID.randomUUID();
        ManualActivityService manual = mock(ManualActivityService.class);
        when(manual.recordFromTheSheet(eq(athlete), any())).thenReturn(new ManualActivityService.Recorded(null,
                new ManualEffort.Effort(new BigDecimal("351"), 368, 42.0), null));
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ManualActivityController(manual, current, mock(app.myono.controller.CurrentAthlete.class),
                mock(app.myono.service.TrainingPlanService.class), mock(app.myono.service.WorkoutSessionService.class))).build();

        MvcResult saved = mvc.perform(post("/activities/manual").param("sport", "WALKING")
                .param("distanceKm", "5").param("durationMin", "30")).andReturn();
        String target = saved.getResponse().getRedirectedUrl();
        assertThat(target).startsWith("/dashboard#");

        String home = new HomePages().render(saved.getFlashMap());
        String section = TemplatePages.element(home, "id=\"" + target.substring("/dashboard#".length()) + "\"");
        assertThat(TemplatePages.element(section, "class=\"manual-entry-body\"")).contains("368 kcal");
    }
}
