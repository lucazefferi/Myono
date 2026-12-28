package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.MemoryEntry;
import app.myono.model.AthleteGoal;
import app.myono.model.CycleStatus;
import app.myono.model.MemorySource;
import app.myono.model.OnboardingStep;
import app.myono.model.PlanGuide;
import app.myono.model.Sex;
import app.myono.model.SportType;
import app.myono.model.UserAccount;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The guided setup: four screens after the first login, then the Home (28/12; they were eight, with the phone's consents,
 * the training plan and a last page). Davide, after the testers' screenshots: «L'onboarding di adesso togli il piano di
 * allenamento. Il piano di allenamento lo lasciamo solo in app».
 *
 * <p>What has to be true:
 * <ul>
 *   <li><b>what is answered is read, never stored</b>: the athlete can fill the profile or the disciplines elsewhere;
 *   <li><b>the setup reopens on the screen the athlete got to</b>, not on the first question without an answer;
 *   <li><b>the walk is a line</b>: forward and back never skip a screen, answered or not;
 *   <li><b>two questions are required</b> and nothing opens before them, however the athlete gets there;
 *   <li><b>closing it leaves the first Home with the guide to the first plan</b>, unless a plan is already there.
 * </ul>
 */
class OnboardingTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V40__onboarding.sql");

    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
    private final UserGoalRepository goals = mock(UserGoalRepository.class);
    private final MemoryService memory = mock(MemoryService.class);
    private final MacroCycleRepository macroCycles = mock(MacroCycleRepository.class);
    private final Welcome welcome = mock(Welcome.class);
    private final OnboardingService onboarding =
            new OnboardingService(users, disciplines, goals, memory, macroCycles, welcome);
    private UserAccount account;

    @BeforeEach
    void anAccountJustOpened() {
        account = new UserAccount(ATHLETE, "athlete@example.com", "hash", "Giulia", Instant.now());
        when(users.findById(ATHLETE)).thenReturn(Optional.of(account));
        when(disciplines.findFor(any())).thenReturn(List.of());
        when(goals.findFor(any())).thenReturn(List.of());
        when(memory.listAll(any())).thenReturn(List.of());
    }

    private void theBodyIsKnown() {
        account.setBirthDate(LocalDate.of(1990, 4, 2));
        account.setWeightKg(new BigDecimal("78"));
        account.setHeightCm(new BigDecimal("182"));
        account.setSex(Sex.FEMALE);
    }

    private void theyTrain(SportType... sports) {
        when(disciplines.findFor(ATHLETE)).thenReturn(Arrays.stream(sports)
                .map(sport -> new AthleteDiscipline(sport, null, 3)).toList());
    }

    @Test
    @DisplayName("quattro schermate in fila: avanti e indietro non ne saltano nessuna, e del piano non chiede niente")
    void fourScreensInALine() {
        assertThat(Arrays.stream(OnboardingStep.values()).map(OnboardingStep::id))
                .containsExactly("body", "sports", "goals", "notes");
        for (int i = 0; i < 4; i++) {
            OnboardingStep step = OnboardingStep.values()[i];
            assertThat(step.previous()).isEqualTo(i == 0 ? Optional.empty() : Optional.of(OnboardingStep.values()[i - 1]));
            assertThat(step.next()).isEqualTo(i == 3 ? Optional.empty() : Optional.of(OnboardingStep.values()[i + 1]));
        }
        assertThat(OnboardingStep.fromId("plan")).as("una schermata di prima del 28/12").isEmpty();
        assertThat(OnboardingStep.fromId("sync")).isEmpty();
        assertThat(OnboardingStep.fromId(null)).isEmpty();
    }

    @Test
    @DisplayName("un account appena aperto comincia dalla prima; quello che è già risposto altrove conta")
    void itStartsWhereTheAnswersStop() {
        assertThat(onboarding.resumeAt(ATHLETE)).isEqualTo(OnboardingStep.BODY);
        theBodyIsKnown();
        assertThat(onboarding.resumeAt(ATHLETE)).as("il corpo scritto dal profilo").isEqualTo(OnboardingStep.SPORTS);
        theyTrain(SportType.RUNNING);
        assertThat(onboarding.resumeAt(ATHLETE)).isEqualTo(OnboardingStep.GOALS);
        when(goals.findFor(ATHLETE)).thenReturn(List.of(AthleteGoal.WEIGHT_LOSS));
        assertThat(onboarding.resumeAt(ATHLETE)).isEqualTo(OnboardingStep.NOTES);
        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.SELF_REPORT)));
        assertThat(onboarding.resumeAt(ATHLETE)).as("tutto risposto: l'ultima, che chiude").isEqualTo(OnboardingStep.NOTES);
    }

    /** A tester, 28/12: «sarebbe buono se mi riporta all'ultima schermata che avevi lasciato». */
    @Test
    @DisplayName("si riapre sulla schermata a cui si era arrivati, anche se è già risposta; mai oltre una obbligatoria vuota")
    void itReopensWhereTheyLeft() {
        theBodyIsKnown();
        theyTrain(SportType.RUNNING);
        onboarding.moveTo(ATHLETE, OnboardingStep.NOTES);
        assertThat(onboarding.resumeAt(ATHLETE)).as("saltati gli obiettivi, si riapre sulle note")
                .isEqualTo(OnboardingStep.NOTES);
        onboarding.moveTo(ATHLETE, OnboardingStep.SPORTS);
        assertThat(onboarding.resumeAt(ATHLETE)).as("già risposta").isEqualTo(OnboardingStep.SPORTS);
        onboarding.moveTo(ATHLETE, OnboardingStep.NOTES);
        theyTrain();
        assertThat(onboarding.resumeAt(ATHLETE)).as("le discipline tolte nel frattempo").isEqualTo(OnboardingStep.SPORTS);
    }

    @Test
    @DisplayName("un indirizzo scritto a mano torna alla prima obbligatoria senza risposta, e una domanda non ferma sé stessa")
    void theRequiredQuestionsGateTheRest() {
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.NOTES)).isEqualTo(OnboardingStep.BODY);
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.BODY)).isNull();
        theBodyIsKnown();
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.SPORTS)).isNull();
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.GOALS)).isEqualTo(OnboardingStep.SPORTS);
        theyTrain(SportType.STRENGTH);
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.NOTES)).as("gli obiettivi si saltano").isNull();
    }

    /** The lifestyle is optional on the page, so the gate cannot stand on it: nobody could open it. */
    @Test
    @DisplayName("la porta sta sui quattro essenziali, non sullo stile di vita")
    void theGateStandsOnTheEssentials() {
        theBodyIsKnown();
        assertThat(account.getLifestyle()).as("mai detto").isNull();
        assertThat(onboarding.hasEssentials(ATHLETE)).isTrue();
        account.setHeightCm(null);
        assertThat(onboarding.hasEssentials(ATHLETE)).isFalse();
    }

    @Test
    @DisplayName("le barre: fatta, saltata, questa; una che viene dopo non è saltata")
    void theBarsSayWhatWasLeftBehind() {
        theBodyIsKnown();
        theyTrain(SportType.RUNNING);
        List<OnboardingService.StepState> bars = onboarding.progress(ATHLETE, OnboardingStep.NOTES);
        assertThat(bars).hasSize(4);
        assertThat(bars.get(0).answered()).isTrue();
        assertThat(bars.get(0).skipped()).isFalse();
        assertThat(bars.get(2).skipped()).as("gli obiettivi, passati senza risposta").isTrue();
        assertThat(bars.get(3).current()).isTrue();
        assertThat(bars.get(3).skipped()).as("quella davanti non è saltata").isFalse();
        assertThat(onboarding.progress(ATHLETE, OnboardingStep.SPORTS).get(2).skipped()).isFalse();
    }

    @Test
    @DisplayName("non si chiude con una obbligatoria aperta, e chiuderlo due volte non sposta la data")
    void itClosesOnceTheRequiredQuestionsAreAnswered() {
        assertThat(onboarding.close(ATHLETE)).isFalse();
        theBodyIsKnown();
        assertThat(onboarding.close(ATHLETE)).isFalse();
        assertThat(onboarding.isOpen(ATHLETE)).isTrue();
        verify(welcome, never()).done(any());
        theyTrain(SportType.RUNNING);
        assertThat(onboarding.close(ATHLETE)).isTrue();
        assertThat(onboarding.isOpen(ATHLETE)).isFalse();
        Instant done = account.getOnboardingDoneAt();
        assertThat(onboarding.close(ATHLETE)).isTrue();
        assertThat(account.getOnboardingDoneAt()).isEqualTo(done);
        verify(welcome, times(1)).done(ATHLETE);
    }

    @Test
    @DisplayName("chiuso, la prima Home chiede i consensi e poi porta al piano; chi ha già un piano non vede la guida")
    void theFirstHomeGuidesToThePlan() {
        theBodyIsKnown();
        theyTrain(SportType.RUNNING);
        onboarding.moveTo(ATHLETE, OnboardingStep.NOTES);
        onboarding.close(ATHLETE);
        assertThat(account.getPlanGuide()).isEqualTo(PlanGuide.FIRST);
        assertThat(account.homeAsk()).isEqualTo(UserAccount.HomeAsk.PHONE_CHOICE);
        account.choosePhoneReads(Instant.now());
        assertThat(account.homeAsk()).isEqualTo(UserAccount.HomeAsk.PLAN_GUIDE);

        UserAccount planned = new UserAccount(ATHLETE, "b@example.com", "hash", "Marta", Instant.now());
        planned.finishOnboarding(true);
        planned.choosePhoneReads(Instant.now());
        assertThat(planned.getPlanGuide()).isEqualTo(PlanGuide.DONE);
        assertThat(planned.homeAsk()).isNotEqualTo(UserAccount.HomeAsk.PLAN_GUIDE);
        verify(macroCycles).countByUserIdAndStatus(ATHLETE, CycleStatus.ACTIVE);
    }

    /**
     * Something the athlete said about themselves answers the notes: read from their words, not the habits nor the profile,
     * which are the application's.
     */
    @Test
    @DisplayName("le note sono risposte da quello che ha detto l'atleta, non dalle abitudini")
    void theNotesAreTheAthletesWords() {
        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.PROFILE), note(MemorySource.INSIGHT)));
        assertThat(onboarding.isAnswered(ATHLETE, OnboardingStep.NOTES)).isFalse();
        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.SELF_REPORT)));
        assertThat(onboarding.isAnswered(ATHLETE, OnboardingStep.NOTES)).isTrue();
        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.CHAT_NOTE)));
        assertThat(onboarding.isAnswered(ATHLETE, OnboardingStep.NOTES)).as("una nota di prima vale ancora").isTrue();
    }

    private static MemoryEntry note(MemorySource source) {
        Instant noted = Instant.now();
        return new MemoryEntry(UUID.randomUUID(), "Spalla destra", source, noted, noted, null);
    }

    @ParameterizedTest
    @DisplayName("ogni schermata ha il suo nome e la sua domanda nelle due lingue")
    @EnumSource(OnboardingStep.class)
    void everyScreenIsTranslated(OnboardingStep step) throws IOException {
        for (String bundle : new String[] {"/messages.properties", "/messages_it.properties"}) {
            assertThat(bundle(bundle)).as("%s in %s", step, bundle)
                    .containsKey("onboarding." + step.id() + ".tab")
                    .containsKey("onboarding." + step.id() + ".title")
                    .containsKey("onboarding." + step.id() + ".heading");
        }
    }

    /** The accounts of before the setup existed were never sent through it (V40). */
    @Test
    @DisplayName("la migrazione ha chiuso l'ingresso a chi c'era già")
    void existingAccountsAreLeftAlone() throws IOException {
        assertThat(Files.readString(MIGRATION, StandardCharsets.UTF_8))
                .contains("UPDATE users SET onboarding_done_at = now() WHERE onboarding_done_at IS NULL");
    }

    /**
     * Every sign-in lands on the dashboard, or on the setup while it is open, never on a saved request: the sessions die at
     * every release, and what was saved was often a fragment or a form post - a bare card, or a 405 (S-192).
     */
    @Test
    @DisplayName("l'accesso porta alla dashboard, o all'ingresso ancora aperto, mai a una richiesta salvata")
    void everySignInLandsOnTheDashboard() throws IOException {
        String handler = Files.readString(Path.of("src/main/java/app/myono/security/"
                + "LanguageAwareAuthenticationSuccessHandler.java"), StandardCharsets.UTF_8);
        assertThat(handler).contains("setDefaultTargetUrl(\"/dashboard\")").contains("setAlwaysUseDefaultTargetUrl(true)")
                .contains("onboarding.isOpen(principal.userId())").doesNotContain("requestCache.getRequest(");
    }

    private static Properties bundle(String resource) throws IOException {
        Properties properties = new Properties();
        try (InputStream stream = OnboardingTest.class.getResourceAsStream(resource)) {
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
