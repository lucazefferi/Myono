package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import app.myono.controller.CurrentAthlete;
import app.myono.controller.PhoneHistoryController;
import app.myono.repository.HealthConsentRepository;
import app.myono.service.AthleteClock;
import app.myono.service.AthleteTouches;
import app.myono.service.DailyEnergyService;
import app.myono.service.DashboardService;
import app.myono.service.HealthSleepService;
import app.myono.service.HealthStepsService;
import app.myono.service.PhoneHistoryService;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** The night written by hand (02/01) is checked by the server, goes on the night of today, and the ring starts again from it. */
class ANightByHandIsCheckedTest {

    private static final LocalDate TONIGHT = AthleteClock.dayOfEatingAt(BodyPages.NOW.moment());

    private final HealthSleepService sleep = mock(HealthSleepService.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new PhoneHistoryController(mock(PhoneHistoryService.class),
            mock(HealthStepsService.class), sleep, mock(DailyEnergyService.class), BodyPages.signedIn(), athlete, dashboard,
            mock(AthleteTouches.class), mock(HealthConsentRepository.class))).build();

    private MvcResult send(String hours, String minutes) throws Exception {
        when(athlete.now()).thenReturn(BodyPages.NOW);
        MvcResult sent = mvc.perform(post("/salute/sonno/a-mano").param("ore", hours).param("minuti", minutes)).andReturn();
        assertThat(sent.getResponse().getRedirectedUrl()).isEqualTo("/salute/sonno");
        return sent;
    }

    @Test
    @DisplayName("four hours and a quarter: 255 minutes on tonight, and the Home recounts; an empty box is zero")
    void aNight() throws Exception {
        when(sleep.writeByHand(any(), any(), anyInt(), any(), any())).thenReturn(true);

        assertThat(send("4", "15").getFlashMap().get("sleepErrorKey")).isNull();
        verify(sleep).writeByHand(eq(BodyPages.ATHLETE), eq(TONIGHT), eq(255), any(), any());
        verify(dashboard).invalidate(BodyPages.ATHLETE);
        send("7", "");
        verify(sleep).writeByHand(eq(BodyPages.ATHLETE), eq(TONIGHT), eq(420), any(), any());
    }

    @Test
    @DisplayName("nothing, twenty hours and a minute, sixty minutes, letters: a sentence, and nothing is written")
    void notANight() throws Exception {
        for (String[] typed : new String[][] {{"", ""}, {"0", "0"}, {"20", "1"}, {"7", "60"}, {"-4", "0"}, {"sette", ""}, {"999", ""}}) {
            assertThat(send(typed[0], typed[1]).getFlashMap().get("sleepErrorKey")).as(String.join(":", typed))
                    .isEqualTo("phone.history.sleep.hand.error");
        }
        verify(sleep, never()).writeByHand(any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("without the consent it says so; and the way back to the phone's reading recounts the Home too")
    void theConsentAndTheWayBack() throws Exception {
        assertThat(send("4", "15").getFlashMap().get("sleepErrorKey"))
                .isEqualTo("phone.history.sleep.hand.consent");
        verify(dashboard, never()).invalidate(any());

        mvc.perform(post("/salute/sonno/dal-telefono"));
        verify(sleep).forgetByHand(BodyPages.ATHLETE, TONIGHT);
        verify(dashboard).invalidate(BodyPages.ATHLETE);
    }
}
