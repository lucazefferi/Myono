package app.myono.controller;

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

import app.myono.dto.AthleteNow;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.LiveWorkoutService;
import app.myono.service.PlannedSessionService;
import app.myono.util.RateLimiter;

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
                mock(LiveWorkoutService.class), mock(app.myono.service.TrainingPlanService.class),
                mock(app.myono.service.WorkoutSessionService.class), mock(RateLimiter.class),
                mock(app.myono.service.HealthConsentService.class));
        ExtendedModelMap model = new ExtendedModelMap();

        assertThat(controller.choose(null, null, model)).isEqualTo("training/start");
        assertThat(model).as("la cornice di ogni pagina: la barra in alto, il menu, la barra in basso")
                .doesNotContainKey("fullScreen");
        assertThat(model.get("footerHidden")).isEqualTo(true);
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
                mock(LiveWorkoutService.class), mock(app.myono.service.TrainingPlanService.class),
                mock(app.myono.service.WorkoutSessionService.class), mock(RateLimiter.class),
                mock(app.myono.service.HealthConsentService.class));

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

    /**
     * Un allenamento iniziato ieri e ancora da salvare (Luca, 15/11: «Accetta la seduta di ieri se è ancora aperta»):
     * tornando oggi dalla Home la pagina arrivava senza seduta, perche' il server guardava solo quelle di oggi, e il
     * «Motocross» si salvava «Altro sport» lasciando la sua seduta da fare. La seduta di ieri vale se e' ancora aperta -
     * non fatta, non saltata - e dello sport della pagina; quella dell'altro ieri no, e una di un altro atleta non c'e'
     * nemmeno fra quelle che il servizio da' (la proprieta' sta nella sua query, per atleta e per giorno).
     */
    @Test
    @DisplayName("la pagina dal vivo tiene la seduta di ieri se e' ancora aperta; fatta, saltata o dell'altro ieri no")
    void yesterdaysOpenSessionStillCounts() {
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
        CurrentAthlete clock = mock(CurrentAthlete.class);
        when(clock.now()).thenReturn(new AthleteNow(java.time.ZoneId.of("Europe/Rome"), TODAY,
                java.time.LocalTime.of(0, 30)));
        LocalDate yesterday = TODAY.minusDays(1);
        PlannedSessionView motocross = other(yesterday, PlannedStatus.PLANNED, "Motocross");
        PlannedSessionView done = other(yesterday, PlannedStatus.DONE, "Vela");
        PlannedSessionView skipped = other(yesterday, PlannedStatus.SKIPPED, "Padel");
        PlannedSessionView old = other(TODAY.minusDays(2), PlannedStatus.PLANNED, "Enduro");
        PlannedSessionView lateRun = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, yesterday, null,
                new BigDecimal("8.0"), null, null, null, null, PlannedStatus.PLANNED, null, null, SessionKind.EASY_RUN);
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.plannedFor(athlete, TODAY)).thenReturn(List.of());
        when(planned.plannedFor(athlete, yesterday)).thenReturn(List.of(motocross, done, skipped, lateRun));
        when(planned.plannedFor(athlete, TODAY.minusDays(2))).thenReturn(List.of(old));
        LiveWorkoutController controller = new LiveWorkoutController(current, clock, planned,
                mock(LiveWorkoutService.class), mock(app.myono.service.TrainingPlanService.class),
                mock(app.myono.service.WorkoutSessionService.class), mock(RateLimiter.class),
                mock(app.myono.service.HealthConsentService.class));

        assertThat(sessionOn(controller, "OTHER", motocross.id())).as("ieri, ancora aperta").isEqualTo(motocross);
        assertThat(sessionOn(controller, "OTHER", done.id())).as("ieri, fatta").isNull();
        assertThat(sessionOn(controller, "OTHER", skipped.id())).as("ieri, saltata").isNull();
        assertThat(sessionOn(controller, "OTHER", old.id())).as("l'altro ieri").isNull();
        assertThat(sessionOn(controller, "RUNNING", lateRun.id())).as("anche una corsa di ieri").isEqualTo(lateRun);
        assertThat(sessionOn(controller, "RUNNING", motocross.id())).as("non di un altro sport").isNull();
    }

    private static PlannedSessionView other(LocalDate day, PlannedStatus status, String name) {
        return new PlannedSessionView(UUID.randomUUID(), SportType.OTHER, day, null, null, null, null, null, null, status,
                null, null, null, null, null, name);
    }

    private static Object sessionOn(LiveWorkoutController controller, String sport, UUID seduta) {
        ExtendedModelMap model = new ExtendedModelMap();
        controller.run(sport, seduta, "home", model);
        return model.get("runSession");
    }

    /**
     * Il GPS per uno sport «Altro» (Luca, 15/11: «metti gps anche per motocross così uno sa quanti km ha fatto»): la pagina
     * dal vivo di una seduta il cui nome la lettura dice misurato in distanza non e' a tempo, e il GPS si spegne solo dai
     * consensi. Un nome non ancora letto resta a tempo e la pagina puo' richiederlo prima di START; «Altro sport» senza una
     * seduta, e uno yoga, restano a tempo e non chiedono niente al GPS.
     */
    @Test
    @DisplayName("la pagina di un «Motocross» letto in distanza accende il GPS; non letto resta a tempo e puo' richiederlo")
    void aSportReadAsDistanceGetsTheGps() {
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
        CurrentAthlete clock = mock(CurrentAthlete.class);
        when(clock.now()).thenReturn(new AthleteNow(java.time.ZoneId.of("Europe/Rome"), TODAY,
                java.time.LocalTime.of(10, 0)));
        PlannedSessionView motocross = other(TODAY, PlannedStatus.PLANNED, "Motocross");
        PlannedSessionView yoga = other(TODAY, PlannedStatus.PLANNED, "Yoga");
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.plannedFor(athlete, TODAY)).thenReturn(List.of(motocross, yoga));
        when(planned.measuredByDistance(athlete, motocross.id())).thenReturn(true);
        PlannedSessionView enduro = other(TODAY, PlannedStatus.PLANNED, "Enduro");
        when(planned.plannedFor(athlete, TODAY)).thenReturn(List.of(motocross, yoga, enduro));
        when(planned.sportNameUnread(athlete, enduro.id())).thenReturn(true);
        app.myono.service.HealthConsentService consents = mock(app.myono.service.HealthConsentService.class);
        LiveWorkoutController controller = new LiveWorkoutController(current, clock, planned,
                mock(LiveWorkoutService.class), mock(app.myono.service.TrainingPlanService.class),
                mock(app.myono.service.WorkoutSessionService.class), mock(RateLimiter.class), consents);

        ExtendedModelMap gps = new ExtendedModelMap();
        controller.run("OTHER", motocross.id(), "home", gps);
        assertThat(gps.get("byDistance")).isEqualTo(true);
        assertThat(gps.get("timeOnly")).isEqualTo(false);
        assertThat(gps.get("gpsOff")).isEqualTo(false);
        assertThat(gps.get("measurePending")).isEqualTo(false);

        ExtendedModelMap timed = new ExtendedModelMap();
        controller.run("OTHER", yoga.id(), "home", timed);
        assertThat(timed.get("byDistance")).isEqualTo(false);
        assertThat(timed.get("timeOnly")).isEqualTo(true);
        assertThat(timed.get("gpsOff")).isEqualTo(true);
        assertThat(timed.get("measurePending")).as("lo yoga e' gia' letto, non in distanza: niente da aspettare")
                .isEqualTo(false);
        ExtendedModelMap unread = new ExtendedModelMap();
        controller.run("OTHER", enduro.id(), "home", unread);
        assertThat(unread.get("timeOnly")).isEqualTo(true);
        assertThat(unread.get("measurePending")).as("la lettura puo' arrivare prima di START").isEqualTo(true);
        assertThat(unread.get("locationOff")).isEqualTo(false);
        assertThat(unread.get("longestMovingS")).as("i tetti del server, per la frase della registrazione troppo lunga")
                .isEqualTo(43_200);
        assertThat(unread.get("longestElapsedS")).isEqualTo(86_400L);

        ExtendedModelMap free = new ExtendedModelMap();
        controller.run("OTHER", null, "home", free);
        assertThat(free.get("timeOnly")).isEqualTo(true);
        assertThat(free.get("measurePending")).as("senza un nome non c'e' niente da leggere").isEqualTo(false);

        when(consents.locationOff(athlete)).thenReturn(true);
        ExtendedModelMap off = new ExtendedModelMap();
        controller.run("OTHER", motocross.id(), "home", off);
        assertThat(off.get("byDistance")).isEqualTo(true);
        assertThat(off.get("gpsOff")).as("il GPS spento dai consensi vale anche qui").isEqualTo(true);

        assertThat(off.get("locationOff")).isEqualTo(true);

        assertThat(controller.measure(motocross.id()).getBody()).containsEntry("byDistance", true).containsEntry("read", true);
        assertThat(controller.measure(yoga.id()).getBody()).containsEntry("byDistance", false).containsEntry("read", true);
        assertThat(controller.measure(enduro.id()).getBody()).containsEntry("byDistance", false).containsEntry("read", false);
    }
}
