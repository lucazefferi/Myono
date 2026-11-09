package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.AthleteNow;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.StrengthTestLoads;

/**
 * I carichi nuovi dal test di forza nella seduta in corso (03/11, mock E): la carta con gli esercizi, il carico di prima e
 * quello nuovo, «Applica» e «Lascia com'è», che tornano alla seduta; esercizi e ripetute restano.
 */
class AStrengthTestOffersTheLoadsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 4);

    @AfterEach
    void reset() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("la carta: «Carichi nuovi per Spinta», panca 60 → 67,5 kg, «Applica» e «Lascia com'è»")
    void theCard() {
        UUID session = UUID.randomUUID();
        StrengthTestLoads.Proposal proposal = new StrengthTestLoads.Proposal(session, UUID.randomUUID(), UUID.randomUUID(),
                "Spinta", List.of(new StrengthTestLoads.Row(UUID.randomUUID(), "Panca piana", "4×6", new BigDecimal("60"),
                        new BigDecimal("67.5"))));
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        String html = TheGymCardAlwaysHasFourTilesTest.process("fragments/test-loads", "card",
                context -> context.setVariable("testLoads", proposal));
        assertThat(html).contains("Myono propone · dal test di forza").contains("Carichi nuovi per Spinta")
                .contains("Panca piana · 4×6").contains("60 kg").contains("67,5 kg").contains(">Applica<")
                .contains("action=\"/sessions/" + session + "/carichi-test/applica\"")
                .contains("action=\"/sessions/" + session + "/carichi-test/lascia\"");
    }

    @Test
    @DisplayName("«Applica» e «Lascia com'è» chiamano il servizio e tornano alla seduta")
    void theTwoVerbs() {
        StrengthTestLoads loads = mock(StrengthTestLoads.class);
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(18, 0)));
        StrengthTestLoadsController controller = new StrengthTestLoadsController(loads, users, athlete);
        UUID session = UUID.randomUUID();

        assertThat(controller.apply(session, new RedirectAttributesModelMap())).isEqualTo("redirect:/sessions/" + session);
        verify(loads).apply(eq(ATHLETE), eq(session), eq(TODAY));
        assertThat(controller.keep(session, new RedirectAttributesModelMap())).isEqualTo("redirect:/sessions/" + session);
        verify(loads).keep(eq(ATHLETE), eq(session), eq(TODAY));
    }
}
