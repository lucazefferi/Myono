package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.model.AppSection;
import app.myono.model.SupportedLanguage;
import app.myono.model.UserAccount;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.CoachNudgeRepository.WorkoutDone;
import app.myono.repository.UserAccountRepository;

/**
 * <b>Cinque minuti dopo un allenamento, un messaggio di Java in chat</b> (01/12, Davide: <i>«complimenti per il tuo
 * allenamento, oppure bravo Davide, seduta conclusa [...] il terzo allenamento della settimana [...] è entrata la seduta di
 * corsa da salute [...] guarda com'è andata la tua seduta»</i>). Il numero nella settimana dell'atleta a parole, la frase per
 * dove è entrato, il bottone a un indirizzo fisso, una volta per allenamento, nessun modello.
 */
class WorkoutCheersTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    /** Mercoledì 2 dicembre 2026 alle 18:30 di Roma: la settimana comincia lunedì 30 novembre. */
    private static final Instant WEDNESDAY_EVENING = LocalDateTime.of(2026, 12, 2, 18, 30).atZone(ROME).toInstant();

    private CoachNudgeRepository claims;
    private ChatService chat;
    private WorkoutCheers cheers;

    @BeforeEach
    void setUp() {
        claims = mock(CoachNudgeRepository.class);
        chat = mock(ChatService.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        when(accounts.findById(ATHLETE)).thenReturn(Optional.of(new UserAccount(ATHLETE, "d@x.it", "h", "Davide", null)));
        cheers = new WorkoutCheers(claims, chat, clock, language, accounts, words(), true);
    }

    private static WorkoutDone done(String sport, String source) {
        return new WorkoutDone(UUID.randomUUID(), ATHLETE, sport, source, WEDNESDAY_EVENING);
    }

    @Test
    @DisplayName("una seduta di palestra chiusa in app, la terza della settimana: il nome, «il terzo», il bottone")
    void aGymSessionInTheApp() {
        WorkoutDone gym = done("STRENGTH", "IN_APP");
        when(claims.claim(ATHLETE, "WORKOUT_DONE", gym.activityId().toString())).thenReturn(true);
        Instant monday = LocalDateTime.of(2026, 11, 30, 0, 0).atZone(ROME).toInstant();
        when(claims.workoutsStartedBetween(ATHLETE, monday, WEDNESDAY_EVENING)).thenReturn(3);

        assertThat(cheers.cheer(gym)).isTrue();

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(chat).fromTheCoach(eq(ATHLETE), text.capture(), eq(List.of(AppSection.LAST_WORKOUT)), eq(null));
        assertThat(text.getValue()).contains("Davide").contains("il terzo allenamento della settimana")
                .doesNotContain("{").doesNotContain("''").doesNotContain("3°");
    }

    @Test
    @DisplayName("una corsa arrivata da Salute ha la sua frase, che dice da dove è entrata")
    void aRunFromHealth() {
        assertThat(WorkoutCheers.phrase(done("RUNNING", "HEALTHKIT"), "Davide", 2).key())
                .startsWith("nudge.workoutDone.health.");
        assertThat(WorkoutCheers.phrase(done("RUNNING", "IN_APP"), "Davide", 2).key()).startsWith("nudge.workoutDone.app.");
        assertThat(WorkoutCheers.phrase(done("RUNNING", "FIT_UPLOAD"), "Davide", 2).key())
                .startsWith("nudge.workoutDone.other.");
        String said = cheers.say(WorkoutCheers.phrase(done("RUNNING", "HEALTHKIT"), "Davide", 2), Locale.ITALIAN);
        assertThat(said).contains("Salute").contains("di corsa").contains("il secondo allenamento");
    }

    /** Ogni frase, in ogni lingua, con e senza nome, con lo sport e senza: niente parentesi, niente apostrofi doppi. */
    @Test
    @DisplayName("ogni frase si scrive per intero nelle due lingue, l'ottavo con l'apostrofo e oltre il quattordicesimo con la cifra")
    void everyPhraseReads() {
        for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            for (String source : List.of("IN_APP", "HEALTHKIT", "HEALTH_CONNECT", "FIT_UPLOAD")) {
                for (String sport : List.of("RUNNING", "OTHER")) {
                    for (int n = 1; n <= WorkoutCheers.ORDINALS + 1; n++) {
                        for (String name : new String[] {"Davide", null}) {
                            String said = cheers.say(WorkoutCheers.phrase(done(sport, source), name, n), locale);
                            assertThat(said).as("%s %s %s %d %s", locale, source, sport, n, name)
                                    .doesNotContain("{").doesNotContain("''").doesNotContain("nudge.")
                                    .doesNotContain("  ").doesNotContain(" ,").doesNotContain(" !");
                        }
                    }
                }
            }
        }
        assertThat(cheers.say(WorkoutCheers.phrase(done("RUNNING", "IN_APP"), "Davide", 8), Locale.ITALIAN))
                .contains("l'ottavo");
        assertThat(cheers.say(WorkoutCheers.phrase(done("RUNNING", "IN_APP"), "Davide", 15), Locale.ITALIAN))
                .contains("15 allenamenti");
    }

    @Test
    @DisplayName("un allenamento già preso non si riscrive, e uno che non si scrive lascia il motivo")
    void onceAndRetried() {
        WorkoutDone run = done("RUNNING", "IN_APP");
        when(claims.claim(ATHLETE, "WORKOUT_DONE", run.activityId().toString())).thenReturn(false);
        assertThat(cheers.cheer(run)).isFalse();
        verify(chat, never()).fromTheCoach(any(), anyString(), any(), any());

        when(claims.claim(ATHLETE, "WORKOUT_DONE", run.activityId().toString())).thenReturn(true);
        doThrow(new IllegalStateException("x")).when(chat).fromTheCoach(any(), anyString(), any(), any());
        try {
            cheers.cheer(run);
        } catch (IllegalStateException expected) {
            // il giro lo prende e passa al prossimo
        }
        verify(claims).release(ATHLETE, "WORKOUT_DONE", run.activityId().toString());
    }

    /** Una query per tutti gli atleti, con le finestre: entrati fra sei ore e cinque minuti fa, cominciati nelle 24 ore. */
    @Test
    @DisplayName("il giro chiede una volta, con le finestre di cinque minuti, sei ore e un giorno; spento non chiede niente")
    void theRound() {
        when(claims.workoutsWithoutTheirMessage(anyString(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(List.of());
        Instant before = Instant.now();
        cheers.cheerDue();
        ArgumentCaptor<Instant> after = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> until = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> started = ArgumentCaptor.forClass(Instant.class);
        verify(claims).workoutsWithoutTheirMessage(eq("WORKOUT_DONE"), after.capture(), until.capture(), started.capture(),
                eq(WorkoutCheers.A_ROUND));
        assertThat(Duration.between(after.getValue(), until.getValue())).isEqualTo(Duration.ofHours(6).minusMinutes(5));
        assertThat(until.getValue()).isBetween(before.minus(Duration.ofMinutes(5)).minusSeconds(1), Instant.now());
        assertThat(Duration.between(started.getValue(), until.getValue())).isEqualTo(Duration.ofHours(24).minusMinutes(5));

        CoachNudgeRepository quiet = mock(CoachNudgeRepository.class);
        new WorkoutCheers(quiet, chat, mock(AthleteClock.class), mock(AthleteLanguage.class),
                mock(UserAccountRepository.class), words(), false).cheerDue();
        verify(quiet, never()).workoutsWithoutTheirMessage(anyString(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyInt());
    }

    private static ResourceBundleMessageSource words() {
        ResourceBundleMessageSource words = new ResourceBundleMessageSource();
        words.setBasename("messages");
        words.setDefaultEncoding("UTF-8");
        words.setFallbackToSystemLocale(false);
        return words;
    }
}
