package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import app.myono.dto.AthleteNow;
import app.myono.model.PhoneRead;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteTouches;
import app.myono.service.HealthConsentService;
import app.myono.service.HealthSleepService;
import app.myono.service.HealthStepsService;
import app.myono.service.HealthWorkoutService;
import tools.jackson.databind.JsonNode;

/**
 * I passi e il sonno del telefono sono un tocco (01/12): il mattino del 01/12 il consiglio in testa della Home si è riscritto
 * quattro volte fra le 9:52 e le 9:59, una per il check-up e tre per il sonno, i passi e il battito arrivati uno alla volta.
 * Con un tocco a ogni caricamento la Home aspetta {@link AthleteTouches#QUIET} dall'ultimo, e riscrive una volta sola. Il
 * contesto della lettura e gli allenamenti no: aprire l'app non ritarda niente, e un allenamento non aspetta il suo
 * caricamento. Che la Home aspetti solo con un consiglio di oggi da mostrare lo prova {@code TheAdviceWaitsForTheAthleteTest}.
 */
class APhoneSyncIsATouchTest {

    private final UUID athlete = UUID.randomUUID();
    private final AthleteTouches touches = new AthleteTouches();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "Athlete", Role.USER));
        CurrentAthlete now = mock(CurrentAthlete.class);
        when(now.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.now(ZoneId.of("Europe/Rome")),
                LocalTime.of(9, 52)));
        HealthConsentService consent = mock(HealthConsentService.class);
        when(consent.readable(athlete)).thenReturn(List.of(PhoneRead.values()));
        HealthWorkoutService workouts = mock(HealthWorkoutService.class);
        org.mockito.Mockito.when(workouts.save(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(new HealthWorkoutService.Saved(1, java.util.Map.of()));
        mvc = MockMvcBuilders.standaloneSetup(new HealthSyncController(currentUser, now, mock(HealthStepsService.class),
                workouts, mock(HealthSleepService.class), consent, true,
                mock(app.myono.service.DashboardService.class), touches, mock(app.myono.service.HealthSeriesService.class),
                mock(app.myono.service.HealthHeartService.class)))
                .setValidator(new LocalValidatorFactoryBean() {
                    {
                        afterPropertiesSet();
                    }
                })
                .build();
    }

    @Test
    @DisplayName("i passi e il sonno arrivati dal telefono fanno aspettare il consiglio; il contesto e gli allenamenti no")
    void stepsAndSleepAreATouch() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String ticket = ticket(session);
        assertThat(touches.stillTouching(athlete, Instant.now())).as("aprire la lettura non è un tocco").isZero();

        String today = LocalDate.now(ZoneId.of("Europe/Rome")).toString();
        Instant start = Instant.now().minus(Duration.ofHours(2));
        mvc.perform(post("/api/health/workouts").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"ticket":"%s","consent":true,"provider":"HEALTHKIT","workouts":[{"externalId":"w-1",
                         "startTime":"%s","endTime":"%s","sportType":"RUNNING"}]}
                        """.formatted(ticket, start, start.plus(Duration.ofMinutes(40)))))
                .andExpect(status().isOk());
        assertThat(touches.stillTouching(athlete, Instant.now())).as("un allenamento non aspetta il suo caricamento").isZero();

        mvc.perform(post("/api/health/sleep").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"ticket":"%s","consent":true,"provider":"HEALTHKIT","nights":[{"date":"%s","minutes":420}]}
                        """.formatted(ticket, today)))
                .andExpect(status().isOk());
        assertThat(touches.stillTouching(athlete, Instant.now())).as("il sonno è un tocco")
                .isGreaterThan(Duration.ofMinutes(4));

        touches.settled(athlete);
        mvc.perform(post("/api/health/steps").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"ticket":"%s","consent":true,"provider":"HEALTHKIT","days":[{"date":"%s","steps":4200}]}
                        """.formatted(ticket, today)))
                .andExpect(status().isOk());
        assertThat(touches.stillTouching(athlete, Instant.now())).as("e i passi").isGreaterThan(Duration.ofMinutes(4));

        // Solo il primo arrivo del giorno (revisione del 01/12): con la Home aperta il telefono rilegge ogni cinque minuti, e
        // ogni lettura che facesse ripartire l'attesa la terrebbe accesa per sempre.
        touches.settled(athlete);
        mvc.perform(post("/api/health/steps").session(session).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"ticket":"%s","consent":true,"provider":"HEALTHKIT","days":[{"date":"%s","steps":5300}]}
                        """.formatted(ticket, today)))
                .andExpect(status().isOk());
        assertThat(touches.stillTouching(athlete, Instant.now())).as("i passi che salgono dopo non fanno aspettare").isZero();
    }

    /** Il biglietto della lettura, come lo chiede la pagina. */
    private String ticket(MockHttpSession session) throws Exception {
        String body = mvc.perform(post("/api/health/context").session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode read = app.myono.TestJson.mapper().readTree(body);
        return read.get("ticket").asString();
    }
}
