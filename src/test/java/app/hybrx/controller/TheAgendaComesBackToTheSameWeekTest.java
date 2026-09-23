package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Dopo un gesto sull'agenda si torna alla settimana e al mese che si stavano guardando.
 *
 * <p><b>Scan S-063.</b> Eliminare, saltare o spostare riportava sempre a «questa settimana», con lo
 * scroll di prima: su una settimana sfogliata tre in avanti sembrava che il gesto non fosse servito.
 */
class TheAgendaComesBackToTheSameWeekTest {

    @AfterEach
    void forget() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static MockHttpServletRequest aRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    @Test
    @DisplayName("tre settimane avanti e un mese avanti: si torna lì")
    void itComesBackWhereItWas() {
        MockHttpServletRequest request = aRequest();
        request.getSession().setAttribute("hybrx.agenda.week", 3);
        request.getSession().setAttribute("hybrx.agenda.month", 1);

        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned?settimana=3&mese=1");
    }

    @Test
    @DisplayName("sulla settimana e sul mese di oggi l'indirizzo resta quello semplice")
    void todayIsThePlainAddress() {
        aRequest();

        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned");
    }
}
