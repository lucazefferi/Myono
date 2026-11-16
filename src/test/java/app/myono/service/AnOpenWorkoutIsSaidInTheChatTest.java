package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.AthleteNow;
import app.myono.model.AppSection;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.model.WorkoutSession;
import app.myono.repository.OpenLiveRecordingRepository;
import app.myono.repository.OpenLiveRecordingRepository.Open;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.service.CoachNudges.Kind;
import app.myono.service.CoachNudges.OpenWorkout;
import app.myono.util.IdGenerator;

/**
 * Un allenamento rimasto aperto dopo la mezzanotte si dice in chat (Luca, 15/11: <i>«si deve mandare un messaggio anche in
 * chat dicendo: hai ancora questo allenamento aperto, se passata la mezzanotte. E col comando che rimanda a
 * quell'allenamento aperto, così l'utente può chiuderlo e modificarlo e inserire i dati giusti»</i>).
 *
 * <p>La palestra aperta il server la conosce. La registrazione dal vivo no: sta nella memoria del telefono fino a «Salva
 * allenamento». Quindi la pagina dice al server che e' partita, con il minimo - mai una misura -, e il server lo dimentica
 * al salvataggio, a «Elimina», o dopo le 48 ore oltre le quali nessuno la salvera' piu'. Il messaggio e' di Java, una volta
 * per allenamento, con il bottone che lo riapre.
 */
class AnOpenWorkoutIsSaidInTheChatTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate SUNDAY = LocalDate.of(2026, 11, 15);

    private static CoachNudges.Facts factsWith(LocalTime at, OpenWorkout... open) {
        return new CoachNudges.Facts(new AthleteNow(ROME, SUNDAY, at), null, null, null, List.of(), null, null,
                List.of(), List.of(), 0, false, List.of(), null, List.of()).withOpenWorkouts(List.of(open));
    }

    @Test
    @DisplayName("un allenamento cominciato ieri e ancora aperto: un messaggio, una volta per allenamento, con il bottone che lo apre")
    void anOpenWorkoutFromYesterdayIsSaid() {
        UUID gym = UUID.randomUUID();
        UUID live = UUID.randomUUID();
        List<CoachNudges.Nudge> due = CoachNudges.due(factsWith(LocalTime.of(0, 10),
                new OpenWorkout(gym.toString(), "Push day", SUNDAY.minusDays(1), false),
                new OpenWorkout(live.toString(), "Motocross", SUNDAY.minusDays(1), true)));

        assertThat(due).extracting(CoachNudges.Nudge::kind).containsExactly(Kind.OPEN_WORKOUT, Kind.OPEN_WORKOUT);
        assertThat(due.get(0).subject()).as("la seduta: una volta per allenamento").isEqualTo(gym.toString());
        assertThat(due.get(0).key()).isEqualTo("nudge.openWorkout");
        assertThat(due.get(0).args()).containsExactly("Push day", SUNDAY.minusDays(1));
        assertThat(due.get(0).links()).as("la seduta di palestra aperta").containsExactly(AppSection.OPEN_WORKOUT);
        assertThat(due.get(1).subject()).isEqualTo(live.toString());
        assertThat(due.get(1).key()).as("una frase sola per i due (Luca, 15/11: più semplice, e uguale)")
                .isEqualTo("nudge.openWorkout");
        assertThat(due.get(1).links()).as("la pagina dal vivo, che riapre la sua registrazione")
                .containsExactly(AppSection.OPEN_LIVE);
    }

    @Test
    @DisplayName("uno cominciato oggi no: è quello che l'atleta sta facendo, anche alle undici di sera")
    void oneStartedTodayIsNotSaid() {
        assertThat(CoachNudges.due(factsWith(LocalTime.of(23, 30),
                new OpenWorkout(UUID.randomUUID().toString(), "Push day", SUNDAY, false),
                new OpenWorkout(UUID.randomUUID().toString(), "Corsa", SUNDAY, true)))).isEmpty();
        assertThat(CoachNudges.due(factsWith(LocalTime.of(9, 0)))).as("niente di aperto, niente da dire").isEmpty();
    }

    @Test
    @DisplayName("le frasi ci sono nelle due lingue, con il nome e il giorno, e il bottone porta a un indirizzo fisso")
    void theSentencesAndTheButton() {
        ReloadableResourceBundleMessageSource bundle = new ReloadableResourceBundleMessageSource();
        bundle.setBasename("classpath:messages");
        bundle.setDefaultEncoding("UTF-8");
        bundle.setFallbackToSystemLocale(false);
        Object[] args = {"Push day", "sabato 14"};

        // Luca, guardando le catture dei due messaggi: «Hai ancora un'attività in corso. Clicca il collegamento per
        // chiuderla ecc» - più semplice, e la stessa frase per la palestra e per la registrazione.
        assertThat(bundle.getMessage("nudge.openWorkout", args, Locale.ITALIAN))
                .isEqualTo("Hai ancora un'attività in corso: «Push day», iniziata sabato 14. Tocca il collegamento per"
                        + " chiuderla e, se serve, correggere i dati.");
        assertThat(bundle.getMessage("nudge.openWorkout", args, Locale.ENGLISH))
                .isEqualTo("You still have an activity in progress: «Push day», started on sabato 14. Tap the link to close"
                        + " it and, if needed, correct the figures.");
        assertThat(bundle.getMessage("nudge.openWorkout.live", args, "manca", Locale.ITALIAN)).as("una frase sola")
                .isEqualTo("manca");
        assertThat(bundle.getMessage(AppSection.OPEN_WORKOUT.labelKey(), null, Locale.ITALIAN)).isEqualTo("Apri l'attività");
        assertThat(AppSection.OPEN_LIVE.labelKey()).isEqualTo(AppSection.OPEN_WORKOUT.labelKey());
        assertThat(AppSection.OPEN_WORKOUT.path()).isEqualTo("/allenamento/aperto");
        assertThat(AppSection.OPEN_LIVE.path()).as("la pagina dal vivo, che torna alla Home: sport e seduta li rimette la copia")
                .isEqualTo("/allenamento/corsa?da=home");
    }

    // ---------- cosa c'è di aperto ----------

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> providing(T bean) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(bean);
        return provider;
    }

    private static CoachNudges nudges(PlannedSessionRepository planned, WorkoutSessionRepository gym,
            OpenLiveRecordingRepository live) {
        ReloadableResourceBundleMessageSource bundle = new ReloadableResourceBundleMessageSource();
        bundle.setBasename("classpath:messages");
        bundle.setDefaultEncoding("UTF-8");
        bundle.setFallbackToSystemLocale(false);
        CoachNudges nudges = new CoachNudges(mock(app.myono.repository.CoachNudgeRepository.class), mock(ChatService.class),
                mock(AthleteClock.class), mock(PainFollowUp.class), mock(RacesWaitingForAResult.class),
                mock(HealthSleepService.class), mock(DailyCheckInService.class),
                mock(app.myono.repository.NutritionEntryRepository.class), planned, bundle,
                mock(app.myono.repository.UserAccountRepository.class), mock(ChatTurnContexts.class));
        nudges.setOpenWorkouts(providing(gym), providing(live));
        return nudges;
    }

    @Test
    @DisplayName("aperti: la palestra senza fine con il nome della scheda, e la registrazione dal vivo con il nome scritto della sua seduta")
    void whatIsOpen() {
        PlannedSessionRepository planned = mock(PlannedSessionRepository.class);
        WorkoutSessionRepository gym = mock(WorkoutSessionRepository.class);
        OpenLiveRecordingRepository live = mock(OpenLiveRecordingRepository.class);
        AthleteNow now = new AthleteNow(ROME, SUNDAY, LocalTime.of(0, 10));
        // Tre ore prima di «adesso» dell'atleta, le 21:10 di sabato: un momento solo, quello della prova, e non l'orologio
        // vero accanto a una data fissa (src/test/CLAUDE.md).
        Instant lastNight = now.moment().toInstant().minusSeconds(3 * 3600);
        WorkoutSession push = new WorkoutSession(UUID.randomUUID(), ATHLETE, null, "Push day");
        when(gym.findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(eq(ATHLETE), any())).thenReturn(List.of(push));
        UUID key = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        when(live.of(ATHLETE)).thenReturn(Optional.of(new Open(key, "OTHER", session, lastNight)));
        PlannedSession motocross = new PlannedSession(ATHLETE);
        motocross.describe(SportType.OTHER, SUNDAY.minusDays(1), null, null, (short) 90, null, null);
        motocross.nameTheSport("Motocross");
        when(planned.findByIdAndUserId(session, ATHLETE)).thenReturn(Optional.of(motocross));

        List<OpenWorkout> open = nudges(planned, gym, live).openWorkouts(ATHLETE, now, Locale.ITALIAN);

        assertThat(open).hasSize(2);
        assertThat(open.get(0)).isEqualTo(new OpenWorkout(push.getId().toString(), "Push day",
                push.getStartedAt().atZone(ROME).toLocalDate(), false));
        assertThat(open.get(1)).isEqualTo(new OpenWorkout(key.toString(), "Motocross",
                lastNight.atZone(ROME).toLocalDate(), true));

        // Senza una seduta, o con quella di un altro atleta (cercata per atleta: non si trova), lo sport.
        when(planned.findByIdAndUserId(session, ATHLETE)).thenReturn(Optional.empty());
        assertThat(nudges(planned, gym, live).openWorkouts(ATHLETE, now, Locale.ITALIAN).get(1).name())
                .isEqualTo("Altro sport");
        when(live.of(ATHLETE)).thenReturn(Optional.of(new Open(key, "TRAIL", null, lastNight)));
        assertThat(nudges(planned, gym, live).openWorkouts(ATHLETE, now, Locale.ITALIAN).get(1).name()).isEqualTo("Trail");
    }

    @Test
    @DisplayName("una registrazione dal vivo segnata da più di 48 ore non è più aperta: si toglie, e non si dice")
    void anOldRecordingIsForgotten() {
        WorkoutSessionRepository gym = mock(WorkoutSessionRepository.class);
        when(gym.findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(eq(ATHLETE), any())).thenReturn(List.of());
        OpenLiveRecordingRepository live = mock(OpenLiveRecordingRepository.class);
        UUID key = UUID.randomUUID();
        AthleteNow now = new AthleteNow(ROME, SUNDAY, LocalTime.of(9, 0));
        when(live.of(ATHLETE)).thenReturn(Optional.of(new Open(key, "RUNNING", null,
                now.moment().toInstant().minus(CoachNudges.LIVE_OPEN_FOR).minusSeconds(60))));

        assertThat(nudges(mock(PlannedSessionRepository.class), gym, live).openWorkouts(ATHLETE, now, Locale.ITALIAN))
                .isEmpty();
        verify(live).forget(ATHLETE, key);

        // Un minuto dentro le 48 ore: c'è ancora, e non si toglie.
        UUID recent = UUID.randomUUID();
        when(live.of(ATHLETE)).thenReturn(Optional.of(new Open(recent, "RUNNING", null,
                now.moment().toInstant().minus(CoachNudges.LIVE_OPEN_FOR).plusSeconds(60))));
        assertThat(nudges(mock(PlannedSessionRepository.class), gym, live).openWorkouts(ATHLETE, now, Locale.ITALIAN))
                .hasSize(1);
        verify(live, never()).forget(ATHLETE, recent);
    }

    // ---------- il server sa che una registrazione e' aperta ----------

    private static LiveWorkoutService live(OpenLiveRecordingRepository open) {
        return live(open, mock(WorkoutSessionRepository.class));
    }

    private static LiveWorkoutService live(OpenLiveRecordingRepository open, WorkoutSessionRepository sessions) {
        LiveWorkoutService live = new LiveWorkoutService(sessions,
                mock(app.myono.repository.TrainingPlanRepository.class), mock(InAppWorkoutHistory.class), new IdGenerator(),
                new TransactionTemplate(mock(PlatformTransactionManager.class)), mock(org.springframework.context.MessageSource.class));
        live.setOpenRecordings(open);
        return live;
    }

    @Test
    @DisplayName("la pagina dice che una registrazione è aperta: sport dal vivo e un inizio credibile, o non si scrive niente")
    void thePageSaysARecordingIsOpen() {
        OpenLiveRecordingRepository open = mock(OpenLiveRecordingRepository.class);
        LiveWorkoutService service = live(open);
        Instant now = Instant.parse("2026-11-15T10:00:00Z");
        UUID key = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        long started = now.minusSeconds(1800).toEpochMilli();

        assertThat(service.noteOpen(ATHLETE, key, "OTHER", started, null, session, now)).isTrue();
        verify(open).note(ATHLETE, new Open(key, "OTHER", session, now.minusSeconds(1800)));

        assertThat(service.noteOpen(ATHLETE, key, "STRENGTH", started, null, null, now)).as("la palestra non si registra dal vivo")
                .isFalse();
        assertThat(service.noteOpen(ATHLETE, key, "'; DROP TABLE", started, null, null, now)).isFalse();
        assertThat(service.noteOpen(ATHLETE, key, "RUNNING", now.minusSeconds(49 * 3600).toEpochMilli(), null, null, now))
                .as("più vecchia di quanto vive la copia").isFalse();
        assertThat(service.noteOpen(ATHLETE, key, "RUNNING", now.plusSeconds(600).toEpochMilli(), null, null, now))
                .as("nel futuro").isFalse();
        assertThat(service.noteOpen(ATHLETE, null, "RUNNING", started, null, null, now)).isFalse();
        verify(open, org.mockito.Mockito.times(1)).note(any(), any());

        service.forgetOpen(ATHLETE, key);
        verify(open).forget(ATHLETE, key);
        assertThat(live(null).noteOpen(ATHLETE, key, "RUNNING", started, null, null, now)).as("senza la tabella, niente").isFalse();
        verify(open, never()).forget(eq(ATHLETE), eq(session));
    }

    /**
     * Il promemoria fantasma (revisione, 15/11): «Salva allenamento» riesce ma la risposta non arriva al telefono - la rete
     * che cade in quell'istante -, la copia resta, e la pagina riaperta ridice al server che la registrazione e' aperta.
     * Il server l'aveva appena tolta al salvataggio, e la rimetteva: il giorno dopo, «hai ancora una registrazione aperta»
     * per un allenamento gia' nello storico. Una chiave gia' salvata non si segna.
     */
    @Test
    @DisplayName("una registrazione già salvata non torna aperta, anche se una pagina lo ridice")
    void aSavedRecordingIsNotOpenAgain() {
        OpenLiveRecordingRepository open = mock(OpenLiveRecordingRepository.class);
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        Instant now = Instant.parse("2026-11-15T10:00:00Z");
        UUID saved = UUID.randomUUID();
        UUID fresh = UUID.randomUUID();
        WorkoutSession stored = new WorkoutSession(UUID.randomUUID(), ATHLETE, null, "Corsa", SportType.RUNNING);
        when(sessions.findByUserIdAndClientKey(ATHLETE, saved)).thenReturn(Optional.of(stored));
        when(sessions.findByUserIdAndClientKey(ATHLETE, fresh)).thenReturn(Optional.empty());
        LiveWorkoutService service = live(open, sessions);
        long started = now.minusSeconds(1800).toEpochMilli();

        assertThat(service.noteOpen(ATHLETE, saved, "RUNNING", started, null, null, now)).isFalse();
        verify(open, never()).note(any(), any());
        assertThat(service.noteOpen(ATHLETE, fresh, "RUNNING", started, null, null, now)).isTrue();
    }

    /**
     * L'inizio arriva con l'orologio del telefono, e si riporta su quello del server come fa il salvataggio (il telefono
     * manda il suo «adesso»): un telefono avanti di tre ore diceva un inizio nel futuro, e il promemoria non si scriveva
     * mai; uno indietro spostava il giorno dell'allenamento. Oltre un giorno di differenza non e' un orologio sbagliato.
     */
    @Test
    @DisplayName("l'inizio si riporta sull'orologio del server, con l'«adesso» del telefono")
    void theStartIsMovedOntoTheServersClock() {
        OpenLiveRecordingRepository open = mock(OpenLiveRecordingRepository.class);
        LiveWorkoutService service = live(open);
        Instant now = Instant.parse("2026-11-15T10:00:00Z");
        UUID key = UUID.randomUUID();
        Instant phoneNow = now.plusSeconds(3 * 3600);

        assertThat(service.noteOpen(ATHLETE, key, "RUNNING", phoneNow.minusSeconds(600).toEpochMilli(),
                phoneNow.toEpochMilli(), null, now)).as("partita dieci minuti fa, su un telefono avanti di tre ore").isTrue();
        verify(open).note(ATHLETE, new Open(key, "RUNNING", null, now.minusSeconds(600)));
        assertThat(service.noteOpen(ATHLETE, UUID.randomUUID(), "RUNNING", phoneNow.minusSeconds(600).toEpochMilli(),
                now.plusSeconds(30 * 3600L).toEpochMilli(), null, now)).as("un «adesso» a più di un giorno: inventato")
                .isFalse();
    }
}
