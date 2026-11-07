package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.repository.WelcomeRepository;
import app.hybrx.service.Welcome;

/**
 * <b>La carta di benvenuto</b> (07/11, mock approvato da Luca): «Da dove cominci?», «Crea il primo piano» e «Fai il
 * check-up», «Lo faccio dopo» a tutti e «L'ho già fatto» solo a chi era iscritto prima. Ogni tocco la spegne e porta dove
 * dice; la spengono anche un piano creato e un check-up fatto.
 */
class TheWelcomeCardTest {

    private static String home(Optional<Boolean> pending) throws Exception {
        WelcomeRepository welcomes = mock(WelcomeRepository.class);
        when(welcomes.pending(any())).thenReturn(pending);
        HomePages home = new HomePages();
        home.controller.setWelcome(new Welcome(welcomes));
        return home.render(Map.of());
    }

    @Test
    @DisplayName("a chi si iscrive da oggi: i due comandi e «Lo faccio dopo», senza «L'ho già fatto»")
    void aNewMember() throws Exception {
        String card = TemplatePages.element(home(Optional.of(false)), "id=\"benvenuto\"");
        assertThat(card).contains("Da dove cominci?").contains("action=\"/benvenuto\"")
                .containsPattern("name=\"vai\" value=\"piano\"[^>]*>Crea il primo piano<")
                .containsPattern("name=\"vai\" value=\"checkup\"[^>]*>Fai il check-up<")
                .containsPattern("name=\"vai\" value=\"dopo\"[^>]*>Lo faccio dopo<")
                .doesNotContain("value=\"fatto\"");
        assertThat(card.indexOf("value=\"piano\"")).as("i due comandi prima").isLessThan(card.indexOf("value=\"dopo\""));
    }

    @Test
    @DisplayName("a chi era iscritto prima: anche «L'ho già fatto»")
    void anOldMember() throws Exception {
        String card = TemplatePages.element(home(Optional.of(true)), "id=\"benvenuto\"");
        assertThat(card).containsPattern("name=\"vai\" value=\"fatto\"[^>]*>L&#39;ho già fatto<");
    }

    @Test
    @DisplayName("sparita: niente carta")
    void gone() throws Exception {
        assertThat(home(Optional.empty())).doesNotContain("id=\"benvenuto\"");
    }

    @Test
    @DisplayName("ogni comando la spegne e porta dove dice; «L'ho già fatto» di un account nuovo vale «Lo faccio dopo»")
    void everyTapTurnsItOff() {
        WelcomeRepository welcomes = mock(WelcomeRepository.class);
        Welcome welcome = new Welcome(welcomes);
        java.util.UUID athlete = java.util.UUID.randomUUID();
        when(welcomes.pending(athlete)).thenReturn(Optional.of(false));

        assertThat(welcome.tapped(athlete, Welcome.Go.PLAN)).isEqualTo("/piani/nuovo");
        assertThat(welcome.tapped(athlete, Welcome.Go.CHECK_UP)).isEqualTo("/check-up?compila=true");
        assertThat(welcome.tapped(athlete, Welcome.Go.DONE_ALREADY)).isEqualTo("/dashboard");
        org.mockito.Mockito.verify(welcomes, org.mockito.Mockito.times(3)).done(athlete);
        assertThat(Welcome.Go.of("altro")).isEmpty();
    }
}
