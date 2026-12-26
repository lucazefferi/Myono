package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.AthleteNow;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.TestCalibration;
import app.myono.service.TestPlacement;
import app.myono.model.SessionKind;

/**
 * <b>Il test propone, l'atleta decide</b> (Luca, 03/11: *«comunicare sempre che propone delle modifiche e chiedere conferma a
 * utente»*; mock D). La carta in «Myono propone»: cosa ha visto il test, i passi di prima e quelli nuovi delle sedute,
 * «Applica» e «Lascia com'è»; se il test è venuto più lento, chiede di rifarlo prima di toccare niente.
 */
class TheTestProposesThePaceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 3);

    private final TestCalibration calibration = mock(TestCalibration.class);
    private final TestProposalController controller;

    TheTestProposesThePaceTest() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(20, 0)));
        controller = new TestProposalController(calibration, users, athlete);
    }

    @AfterEach
    void reset() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static TestCalibration.Proposal up() {
        return new TestCalibration.Proposal(UUID.randomUUID(), "Test dei 5 km", TODAY, SportType.RUNNING,
                TestCalibration.Verdict.UP, 258, 270, 265, false,
                List.of(new TestCalibration.Row("run.intervals", 280, 275), new TestCalibration.Row("run.easy", 365, 360)),
                null);
    }

    private static String render(TestCalibration.Proposal proposal) {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        return TheGymCardAlwaysHasFourTilesTest.process("fragments/test-proposal", "card",
                context -> context.setVariable("testProposal", proposal));
    }

    @Test
    @DisplayName("la carta: una riga sulla Home con «Vedi proposta», e nel foglio cosa dice il test, i passi e i due verbi")
    void theCardSaysWhatItProposes() {
        TestCalibration.Proposal proposal = up();
        String html = render(proposal);
        String row = html.substring(0, html.indexOf("<dialog"));
        assertThat(row).as("26/12: «una scheda che si apre apposta non appiccicato lì in home»")
                .contains("Myono propone · dal test").contains("data-sheet-open=\"proposta-test-foglio\"")
                .contains(">Vedi proposta<").doesNotContain(">Applica<").doesNotContain("4:35");
        assertThat(html).contains("<dialog class=\"checkin-dialog\" id=\"proposta-test-foglio\"");
        assertThat(html).contains("Myono propone · dal test").contains("Test dei 5 km").contains("Ripetute")
                .contains("4:40").contains("4:35").contains("Lento").contains(">Applica<").contains(">Lascia com")
                .contains("action=\"/proposte/test/" + proposal.resultId() + "/applica\"")
                .contains("action=\"/proposte/test/" + proposal.resultId() + "/lascia\"");
        assertThat(render(null)).doesNotContain("Myono propone");
    }

    @Test
    @DisplayName("più lento: propone il test al posto di una seduta dura, con il giorno e la seduta che lascia il posto")
    void slowerPutsTheTestBackInPlaceOfAHardSession() {
        TestCalibration.Proposal retest = new TestCalibration.Proposal(UUID.randomUUID(), "Test dei 5 km", TODAY,
                SportType.RUNNING, TestCalibration.Verdict.RETEST, 283, 270, 270, false, List.of(),
                new TestPlacement.Placement(LocalDate.of(2026, 11, 12), UUID.randomUUID(), SessionKind.QUALITY));
        String html = render(retest);
        assertThat(html).as("26/12: «Il test deve sempre proporre di metterlo al posto di una seduta dura, e deve dirlo»")
                .contains("al posto di una seduta dura").contains("Giovedì 12 novembre").contains("<s>Ripetute</s>")
                .contains("<strong>Test dei 5 km</strong>").contains(">Applica<").contains(">Lascia com")
                .doesNotContain("rifallo");
    }

    @Test
    @DisplayName("«Applica» e «Lascia com'è» chiamano il servizio e tornano alla home")
    void theTwoVerbs() {
        UUID result = UUID.randomUUID();
        when(calibration.apply(eq(ATHLETE), eq(result), eq(TODAY), any()))
                .thenReturn(Optional.of(TestCalibration.Verdict.UP));
        assertThat(controller.apply(result, Locale.ITALIAN, new RedirectAttributesModelMap())).isEqualTo("redirect:/dashboard");
        verify(calibration).apply(eq(ATHLETE), eq(result), eq(TODAY), any());
        assertThat(controller.keep(result, new RedirectAttributesModelMap())).isEqualTo("redirect:/dashboard");
        verify(calibration).keep(ATHLETE, result);
        when(calibration.pending(ATHLETE, TODAY)).thenReturn(Optional.of(up()));
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.card(model)).isEqualTo("fragments/test-proposal :: card");
        assertThat(model.getAttribute("testProposal")).isNotNull();
    }
}
