package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import app.myono.dto.AthleteNow;
import app.myono.model.Role;
import app.myono.security.AdminAccounts;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.YearRecapService;
import app.myono.view.TemplatePages;

/** «Il tuo 2026» is opened again whenever one wants, from the menu of every page, until 15 January (27/12, Luca). */
class TheYearRecapIsReopenedFromTheMenuTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final YearRecapService recaps = mock(YearRecapService.class);
    private final AdminAccounts admins = mock(AdminAccounts.class);
    private final YearRecapAdvice advice = new YearRecapAdvice(currentUser, athlete, recaps, admins);

    @BeforeEach
    void anAdminWithAYear() {
        when(currentUser.find()).thenReturn(Optional.of(new CurrentUser(ATHLETE, "a@example.com", "Luca", Role.USER)));
        when(admins.isAdmin(ATHLETE)).thenReturn(true);
        when(recaps.enough(any(), anyInt(), any())).thenReturn(true);
        itIs(2027, 1, 15);
    }

    private void itIs(int year, int month, int day) {
        when(athlete.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(year, month, day), LocalTime.NOON));
    }

    @Test
    @DisplayName("fino al 15 gennaio ogni pagina sa che l'anno c'è, dal 16 non legge più niente")
    void untilTheFifteenth() {
        assertThat(advice.yearRecap(new MockHttpServletRequest())).isEqualTo(2026);

        itIs(2027, 1, 16);
        org.mockito.Mockito.clearInvocations(recaps);
        assertThat(advice.yearRecap(new MockHttpServletRequest())).isNull();
        verifyNoInteractions(recaps);
    }

    @Test
    @DisplayName("per ora solo un admin; mai un pezzo HTMX, chi non è entrato, chi ha pochi allenamenti")
    void nobodyElse() {
        MockHttpServletRequest piece = new MockHttpServletRequest();
        piece.addHeader("HX-Request", "true");
        assertThat(advice.yearRecap(piece)).isNull();

        when(admins.isAdmin(ATHLETE)).thenReturn(false);
        assertThat(advice.yearRecap(new MockHttpServletRequest())).isNull();
        verifyNoInteractions(recaps);

        when(admins.isAdmin(ATHLETE)).thenReturn(true);
        when(recaps.enough(any(), anyInt(), any())).thenReturn(false);
        assertThat(advice.yearRecap(new MockHttpServletRequest())).isNull();

        when(currentUser.find()).thenReturn(Optional.empty());
        assertThat(advice.yearRecap(new MockHttpServletRequest())).isNull();
    }

    @Test
    @DisplayName("nel menu la voce porta alle storie, e senza l'anno non c'è")
    void theEntryOfTheMenu() throws Exception {
        String layout = Files.readString(Path.of("src/main/resources/templates/layout.html"), StandardCharsets.UTF_8);
        int entry = layout.indexOf("<a class=\"menu-top\" th:if=\"${yearRecap != null}\"");
        assertThat(entry).isPositive();
        assertThat(TemplatePages.element(layout.substring(entry), "menu-top")).contains("@{/resoconto/anno}")
                .contains("#{yearRecap.title(${yearRecap})}");
    }
}
