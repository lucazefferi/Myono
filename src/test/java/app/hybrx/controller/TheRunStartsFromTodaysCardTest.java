package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.Role;
import app.hybrx.model.SportType;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.LiveWorkoutService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.util.RateLimiter;

/**
 * «Inizia» nella carta di oggi della home (lotto 1b dei moduli in esecuzione, 10/10): apre la corsa dal vivo con il
 * bersaglio della seduta. Su quale seduta lo decide una regola sola ({@link LiveWorkoutController#liveStartsOf}): per
 * ogni sport della corsa la prima ancora da fare di oggi, quella che la corsa salvata chiude
 * ({@code PlannedSessionService.openSessionClosedBy}, nello stesso ordine), se e' una corsa libera - senza scheda, non di
 * qualita' (aspetta il lotto 2, Luca) ne' una gara. «Inizia» su un'altra apriva una corsa che ne chiudeva una diversa.
 */
class TheRunStartsFromTodaysCardTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);

    private static PlannedSessionView session(SportType sport, SessionKind kind, UUID plan, PlannedStatus status) {
        return new PlannedSessionView(UUID.randomUUID(), sport, TODAY, null, new BigDecimal("8.0"), null, plan,
                plan == null ? null : "Ripetute", null, status, null, null, kind);
    }

    private static PlannedSessionView easy(SportType sport) {
        return session(sport, SessionKind.EASY_RUN, null, PlannedStatus.PLANNED);
    }

    @Test
    @DisplayName("una corsa libera di oggi ha «Inizia», con lo sport, la seduta e il ritorno alla home")
    void aFreeRunStarts() {
        PlannedSessionView run = easy(SportType.RUNNING);

        assertThat(LiveWorkoutController.liveStartsOf(List.of(run)))
                .containsExactly(java.util.Map.entry(run.id(),
                        "/allenamento/corsa?sport=RUNNING&seduta=" + run.id() + "&da=home"));
    }

    @Test
    @DisplayName("niente «Inizia» su una scheda, una seduta di qualita', una gara, una fatta o la palestra")
    void notEverySessionStarts() {
        for (PlannedSessionView other : List.of(session(SportType.RUNNING, SessionKind.EASY_RUN, UUID.randomUUID(),
                PlannedStatus.PLANNED), session(SportType.RUNNING, SessionKind.QUALITY, null, PlannedStatus.PLANNED),
                session(SportType.RUNNING, SessionKind.RACE, null, PlannedStatus.PLANNED),
                session(SportType.RUNNING, SessionKind.EASY_RUN, null, PlannedStatus.DONE),
                session(SportType.STRENGTH, null, null, PlannedStatus.PLANNED))) {
            assertThat(LiveWorkoutController.liveStartsOf(List.of(other))).as(other.toString()).isEmpty();
        }
    }

    /**
     * «Inizia l'attivita'» (Luca, 11/10): una seduta di oggi senza scheda che non e' una corsa apre la scelta delle schede
     * del suo sport, «scegli scheda per palestra» - dal 23/10 «Scegli la scheda» aperta su quello sport. La scheda la
     * esegue il modulo della carta, non questa mappa; la qualita' e la gara aspettano il lotto 2.
     */
    @Test
    @DisplayName("una seduta di oggi senza scheda apre «Scegli la scheda» sul suo sport; con la scheda, una gara o fatta no")
    void aSessionWithoutAPlanOpensItsLibrary() {
        PlannedSessionView gym = session(SportType.STRENGTH, null, null, PlannedStatus.PLANNED);
        PlannedSessionView swim = session(SportType.SWIMMING, null, null, PlannedStatus.PLANNED);
        PlannedSessionView run = easy(SportType.RUNNING);

        assertThat(LiveWorkoutController.startsOf(List.of(gym, swim, run))).containsExactlyInAnyOrderEntriesOf(
                java.util.Map.of(gym.id(), "/allenamento?sport=STRENGTH", swim.id(), "/allenamento?sport=SWIMMING",
                        run.id(), "/allenamento/corsa?sport=RUNNING&seduta=" + run.id() + "&da=home"));
        for (PlannedSessionView other : List.of(session(SportType.STRENGTH, null, UUID.randomUUID(), PlannedStatus.PLANNED),
                session(SportType.HYROX, SessionKind.RACE, null, PlannedStatus.PLANNED),
                session(SportType.STRENGTH, null, null, PlannedStatus.DONE),
                session(SportType.RUNNING, SessionKind.QUALITY, null, PlannedStatus.PLANNED))) {
            assertThat(LiveWorkoutController.startsOf(List.of(other))).as(other.toString()).isEmpty();
        }
    }

    /**
     * INIZIA di «Scegli la scheda» (23/10): una scheda la esegue «Esegui» - inoltrata, non ricopiata -; l'attivita' libera e'
     * la corsa dal vivo di quella disciplina, con la seduta di oggi (la pagina della corsa la tiene solo se e' quella che la
     * corsa chiude). «Che disciplina fai?» non c'e' piu': la disciplina e' gia' scelta. Niente di scelto, uno sport che non si
     * corre o un valore che una pagina vera non manda tornano alla scelta.
     */
    @Test
    @DisplayName("INIZIA: una scheda passa da «Esegui», l'attivita' libera va alla corsa con la seduta, il resto torna alla scelta")
    void startTakesTheChoice() {
        LiveWorkoutController controller = new LiveWorkoutController(mock(CurrentUserProvider.class),
                mock(CurrentAthlete.class), mock(PlannedSessionService.class), mock(LiveWorkoutService.class),
                mock(app.hybrx.service.TrainingPlanService.class), mock(app.hybrx.service.WorkoutSessionService.class),
                mock(RateLimiter.class), mock(app.hybrx.service.HealthConsentService.class));
        UUID plan = UUID.randomUUID();
        UUID today = UUID.randomUUID();

        assertThat(controller.start(plan.toString(), today, null)).isEqualTo("forward:/plans/" + plan + "/execute");
        assertThat(controller.start("gps:WALKING", today, null))
                .isEqualTo("redirect:/allenamento/corsa?sport=WALKING&seduta=" + today);
        assertThat(controller.start("gps:CYCLING", null, null)).isEqualTo("redirect:/allenamento/corsa?sport=CYCLING");
        for (String refused : new String[] {null, "gps:STRENGTH", "gps:", "gps:RUNNING&x=1", "palestra",
                "https://evil.example"}) {
            assertThat(controller.start(refused, today, null)).as(String.valueOf(refused)).isEqualTo("redirect:/allenamento");
        }
    }

    /**
     * Luca, 24/10: <i>«Il footer non si deve vedere»</i> e <i>«deve esserci l'header con il logo e il menù»</i>. La scelta
     * ha la cornice di ogni pagina (non e' piu' a schermo intero) e nasconde il pie' di pagina.
     */
    @Test
    @DisplayName("«Scegli la scheda» ha la barra in alto e il menu, e niente pie' di pagina")
    void theChoiceHasTheChromeButNoFooter() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(UUID.randomUUID(), "a@b.c", "A", Role.USER));
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(new AthleteNow(java.time.ZoneId.of("Europe/Rome"), LocalDate.of(2026, 10, 24),
                java.time.LocalTime.of(9, 0)));
        LiveWorkoutController controller = new LiveWorkoutController(current, athlete, mock(PlannedSessionService.class),
                mock(LiveWorkoutService.class), mock(app.hybrx.service.TrainingPlanService.class),
                mock(app.hybrx.service.WorkoutSessionService.class), mock(RateLimiter.class),
                mock(app.hybrx.service.HealthConsentService.class));
        ExtendedModelMap model = new ExtendedModelMap();

        assertThat(controller.choose(null, model)).isEqualTo("training/start");
        assertThat(model).as("la cornice di ogni pagina: la barra in alto, il menu, la barra in basso")
                .doesNotContainKey("fullScreen");
        assertThat(model.get("footerHidden")).isEqualTo(true);
    }

    /** Luca, 24/10: «Metterei modifica di fianco il bottone start». */
    @Test
    @DisplayName("«Modifica» accanto a INIZIA apre la scheda scelta; l'attivita' libera, o un valore storto, torna alla scelta")
    void editOpensTheChosenPlan() {
        LiveWorkoutController controller = new LiveWorkoutController(mock(CurrentUserProvider.class),
                mock(CurrentAthlete.class), mock(PlannedSessionService.class), mock(LiveWorkoutService.class),
                mock(app.hybrx.service.TrainingPlanService.class), mock(app.hybrx.service.WorkoutSessionService.class),
                mock(RateLimiter.class), mock(app.hybrx.service.HealthConsentService.class));
        UUID plan = UUID.randomUUID();

        assertThat(controller.start(plan.toString(), null, "modifica")).isEqualTo("redirect:/plans/" + plan);
        for (String refused : new String[] {"gps:RUNNING", "palestra", "https://evil.example"}) {
            assertThat(controller.start(refused, null, "modifica")).as(refused).isEqualTo("redirect:/allenamento");
        }
    }

    @Test
    @DisplayName("due corse oggi: «Inizia» solo sulla prima ancora da fare, quella che la corsa salvata chiude")
    void onlyTheFirstOpenRunStarts() {
        PlannedSessionView morning = easy(SportType.RUNNING);
        PlannedSessionView evening = easy(SportType.RUNNING);
        assertThat(LiveWorkoutController.liveStartsOf(List.of(morning, evening))).containsOnlyKeys(morning.id());

        PlannedSessionView done = session(SportType.RUNNING, SessionKind.EASY_RUN, null, PlannedStatus.DONE);
        assertThat(LiveWorkoutController.liveStartsOf(List.of(done, evening))).containsOnlyKeys(evening.id());

        PlannedSessionView quality = session(SportType.RUNNING, SessionKind.QUALITY, null, PlannedStatus.PLANNED);
        assertThat(LiveWorkoutController.liveStartsOf(List.of(quality, evening)))
                .as("la corsa salvata chiuderebbe le ripetute: niente «Inizia» sulla corsa della sera").isEmpty();

        PlannedSessionView ride = easy(SportType.CYCLING);
        assertThat(LiveWorkoutController.liveStartsOf(List.of(morning, ride))).containsOnlyKeys(morning.id(), ride.id());

        PlannedSessionView walk = session(SportType.WALKING, null, null, PlannedStatus.PLANNED);
        PlannedSessionView hike = session(SportType.HIKING, null, null, PlannedStatus.PLANNED);
        assertThat(LiveWorkoutController.liveStartsOf(List.of(walk, hike))).as("camminata e trekking dal vivo (11/10)")
                .containsEntry(walk.id(), "/allenamento/corsa?sport=WALKING&seduta=" + walk.id() + "&da=home")
                .containsKey(hike.id());
    }

    /**
     * La pagina della corsa tiene la seduta solo se e' quella che la corsa chiude, e torna da dove si e' partiti con un
     * valore chiuso: {@code da=home} e' la home, qualunque altra cosa - anche un indirizzo - la scelta.
     */
    @Test
    @DisplayName("la corsa da «Inizia»: il bersaglio della prima corsa di oggi, e la X che torna alla home")
    void theRunPageKeepsTheRightSessionAndWayBack() {
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
        CurrentAthlete clock = mock(CurrentAthlete.class);
        when(clock.now()).thenReturn(new AthleteNow(java.time.ZoneId.of("Europe/Rome"), TODAY,
                java.time.LocalTime.of(9, 0)));
        PlannedSessionService planned = mock(PlannedSessionService.class);
        PlannedSessionView morning = easy(SportType.RUNNING);
        PlannedSessionView evening = easy(SportType.RUNNING);
        when(planned.plannedFor(any(), any())).thenReturn(List.of(morning, evening));
        LiveWorkoutController controller = new LiveWorkoutController(current, clock, planned,
                mock(LiveWorkoutService.class), mock(app.hybrx.service.TrainingPlanService.class),
                mock(app.hybrx.service.WorkoutSessionService.class), mock(RateLimiter.class),
                mock(app.hybrx.service.HealthConsentService.class));

        ExtendedModelMap fromHome = new ExtendedModelMap();
        controller.run("RUNNING", morning.id(), "home", fromHome);
        assertThat(fromHome.get("runSession")).isEqualTo(morning);
        assertThat(fromHome.get("leaveUrl")).isEqualTo("/dashboard");

        ExtendedModelMap second = new ExtendedModelMap();
        controller.run("RUNNING", evening.id(), "https://elsewhere.example", second);
        assertThat(second.get("runSession")).as("la corsa chiuderebbe quella del mattino").isNull();
        assertThat(second.get("leaveUrl")).as("mai un indirizzo dal parametro: torna a «Scegli la scheda»")
                .isEqualTo("/allenamento");
    }
}
