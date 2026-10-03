package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.OnboardingStep;
import app.hybrx.model.Sex;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.repository.UserDisciplineRepository;
import app.hybrx.repository.UserGoalRepository;
import app.hybrx.service.strava.StravaProperties;
import app.hybrx.service.strava.StravaSyncService;
import app.hybrx.view.LayoutPages;
import app.hybrx.view.OnboardingPages;

/**
 * La fine dice cosa manca davvero (taglio 10, D11 con la critica del server E15, 27/09).
 *
 * <p><b>Prima</b> il corpo era «fatto» solo con tutto il profilo completo ({@code !isIncomplete()}, che vuole anche
 * lo stile di vita e una frequenza leggibile): chi lasciava vuoto lo stile di vita - facoltativo, e segnato così -
 * arrivava alla fine e leggeva, sulla riga «Tu», «Senza peso e altezza non ci sono calorie», a peso e altezza
 * appena dati; e la barra di «Tu» restava spenta. Ora il passo dice anche se i suoi essenziali ci sono, e la fine
 * nomina lo stile di vita. {@code isSatisfied} resta com'è: guida {@code nextAfter}, cioè la strada.
 *
 * <p>Lo stesso per le misure, che sono facoltative (verifiche del taglio 10, D-6): collo e addome senza i fianchi
 * erano «lasciata per dopo» sulla barra e «Senza misure c'è il BMI» alla fine.
 */
class TheLastScreenSaysWhatIsMissingTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    @Test
    @DisplayName("il corpo con i quattro essenziali e senza stile di vita: fatto a metà, e la strada non cambia")
    void theBodyIsHalfDone() {
        UserAccountRepository users = mock(UserAccountRepository.class);
        OnboardingService onboarding = service(users);

        UserAccount account = new UserAccount(ATHLETE, "a@example.com", "hash", "Giulia", Instant.now());
        account.setBirthDate(LocalDate.of(1993, 4, 12));
        account.setWeightKg(new BigDecimal("62"));
        account.setHeightCm(new BigDecimal("168"));
        account.setSex(Sex.FEMALE);
        when(users.findById(ATHLETE)).thenReturn(Optional.of(account));

        OnboardingService.StepState body = onboarding.progress(ATHLETE, OnboardingStep.DONE).stream()
                .filter(state -> state.step() == OnboardingStep.BODY).findFirst().orElseThrow();
        assertThat(body.satisfied()).isFalse();
        assertThat(body.essentialsDone()).as("i quattro essenziali ci sono").isTrue();
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME))
                .as("la strada è quella di prima: il corpo non completo si chiede ancora")
                .isEqualTo(OnboardingStep.BODY);
    }

    /**
     * Le misure a metà (verifiche del taglio 10, D-6): collo e addome di una donna, senza i fianchi. Prima la barra
     * diceva «Misure, lasciata per dopo» e la fine «Senza misure c'è il BMI», a chi le misure le aveva scritte.
     */
    @Test
    @DisplayName("le misure con collo e addome e senza fianchi: fatte a metà, non lasciate per dopo")
    void theMeasuresAreHalfDone() {
        UserAccountRepository users = mock(UserAccountRepository.class);
        OnboardingService onboarding = service(users);

        UserAccount account = new UserAccount(ATHLETE, "a@example.com", "hash", "Nora", Instant.now());
        account.setSex(Sex.FEMALE);
        account.setNeckCm(new BigDecimal("31"));
        account.setWaistCm(new BigDecimal("72.5"));
        when(users.findById(ATHLETE)).thenReturn(Optional.of(account));

        OnboardingService.StepState shape = onboarding.progress(ATHLETE, OnboardingStep.DONE).stream()
                .filter(state -> state.step() == OnboardingStep.SHAPE).findFirst().orElseThrow();
        assertThat(shape.satisfied()).as("la stima vuole anche i fianchi").isFalse();
        assertThat(shape.partly()).as("ma due misure ci sono").isTrue();
        assertThat(shape.skipped()).isFalse();

        account.setNeckCm(null);
        account.setWaistCm(null);
        OnboardingService.StepState none = onboarding.progress(ATHLETE, OnboardingStep.DONE).stream()
                .filter(state -> state.step() == OnboardingStep.SHAPE).findFirst().orElseThrow();
        assertThat(none.partly()).as("nessuna misura: lasciate per dopo").isFalse();
        assertThat(none.skipped()).isTrue();
    }

    private static OnboardingService service(UserAccountRepository users) {
        UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
        when(disciplines.findFor(any())).thenReturn(List.of());
        UserGoalRepository goals = mock(UserGoalRepository.class);
        when(goals.findFor(any())).thenReturn(List.of());
        MemoryService memory = mock(MemoryService.class);
        when(memory.listAll(any())).thenReturn(List.of());
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.weekAhead(any())).thenReturn(app.hybrx.dto.OpenSessions.none());
        PlanProposalService proposals = mock(PlanProposalService.class);
        when(proposals.current(any())).thenReturn(Optional.empty());
        return new OnboardingService(users, disciplines, goals,
                mock(TrainingHistoryService.class), mock(TrainingPlanService.class), mock(ProfilePhotoService.class),
                mock(StravaSyncService.class), new StravaProperties(null, null, null, null, null), proposals,
                planned, memory);
    }

    @Test
    @DisplayName("la fine nomina lo stile di vita, non il peso; e la barra di «Tu» è accesa")
    void theLastScreenNamesTheLifestyle() {
        OnboardingPages pages = new OnboardingPages();
        pages.essentialsOnly.add(OnboardingStep.BODY);

        String done = LayoutPages.main(pages.page(OnboardingStep.DONE));
        assertThat(done).doesNotContain("Senza peso e altezza").contains("stile di vita");

        String sports = pages.page(OnboardingStep.SPORTS);
        String bars = sports.substring(sports.indexOf("class=\"onboarding-progress\""));
        assertThat(bars.substring(0, bars.indexOf("</ol>"))).containsPattern("<li class=\"is-done\"");
    }

    @Test
    @DisplayName("la fine dice cosa manca delle misure a chi ne ha scritte alcune, non «Senza misure»")
    void theLastScreenNamesTheMissingMeasures() {
        OnboardingPages pages = new OnboardingPages();
        pages.essentialsOnly.add(OnboardingStep.SHAPE);

        String done = LayoutPages.main(pages.page(OnboardingStep.DONE));
        assertThat(done).doesNotContain("Senza misure").contains("Ne hai scritte alcune");
    }
}
