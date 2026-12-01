package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.AthleteNow;
import app.myono.dto.DailyCheckInView;
import app.myono.model.AppSection;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.model.UserAccount;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.NutritionEntryRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.UserAccountRepository;

/**
 * <b>Il buongiorno della chat lo scrive Java</b> (01/12, Davide: <i>«il buongiorno scritto da Java e la buonanotte alle 8»</i>;
 * DECISIONI 2026-12-01 (14)): il saluto con il nome e un'emoji, quello che oggi è in programma con il cibo che lo sostiene, o
 * un giorno senza sedute, la gara o il test dei prossimi quattordici giorni con i giorni che mancano, e l'invito al check-up
 * finché non è fatto; con i bottoni che servono. Le frasi variano con un seme dell'atleta e del giorno, e lo stesso giorno
 * lo stesso atleta legge lo stesso buongiorno.
 */
class TheGoodMorningIsJavaTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);
    private static final AthleteNow EIGHT = new AthleteNow(ZoneId.of("Europe/Rome"), MONDAY, LocalTime.of(8, 0));

    private static CoachNudges.MorningFacts facts(String name, String planned, boolean session, CoachNudges.Upcoming next,
            boolean checkedIn) {
        return new CoachNudges.MorningFacts(ATHLETE, MONDAY, name, planned, session, ": il tuo obiettivo", next, checkedIn);
    }

    @Test
    @DisplayName("un giorno con la corsa e senza check-up: il programma, il cibo e l'invito, con i loro tre bottoni")
    void aTrainingDay() {
        CoachNudges.Morning morning = CoachNudges.morning(facts("Davide", "un allenamento di corsa", true, null, false));

        assertThat(morning.lines().get(0).key()).startsWith("nudge.morning.hello.").doesNotContain("noName");
        assertThat(morning.lines().get(0).args()).containsExactly("Davide");
        assertThat(morning.lines()).filteredOn(java.util.Objects::nonNull).extracting(CoachNudges.Line::key)
                .anyMatch(key -> key.startsWith("nudge.morning.today."))
                .contains("nudge.morning.fuel")
                .anyMatch(key -> key.startsWith("nudge.morning.checkUp."));
        assertThat(morning.links()).containsExactly(AppSection.TODAY, AppSection.DIET, AppSection.CHECK_UP);
    }

    @Test
    @DisplayName("un giorno senza sedute, con il check-up fatto: il riposo, e nessun invito né bottone")
    void aRestDay() {
        CoachNudges.Morning morning = CoachNudges.morning(facts(null, null, false, null, true));

        assertThat(morning.lines().get(0).key()).startsWith("nudge.morning.hello.noName.");
        assertThat(morning.lines()).filteredOn(java.util.Objects::nonNull).extracting(CoachNudges.Line::key)
                .anyMatch(key -> key.startsWith("nudge.morning.rest."))
                .noneMatch(key -> key.startsWith("nudge.morning.checkUp."));
        assertThat(morning.links()).isEmpty();
    }

    @Test
    @DisplayName("la gara o il test dei prossimi giorni, con i giorni che mancano")
    void whatIsComing() {
        assertThat(CoachNudges.morning(facts("Davide", null, false, new CoachNudges.Upcoming(true, "Milano Marathon",
                null, 5), true)).lines()).contains(new CoachNudges.Line("nudge.morning.race", List.of("Milano Marathon", 5L)));
        assertThat(CoachNudges.morning(facts("Davide", null, false, new CoachNudges.Upcoming(false, null,
                SportType.STRENGTH, 1), true)).lines()).contains(new CoachNudges.Line("nudge.morning.test.strength",
                List.of(1L)));
    }

    @Test
    @DisplayName("lo stesso atleta lo stesso giorno legge lo stesso buongiorno; le frasi cambiano nei giorni")
    void theSameMorningTwice() {
        CoachNudges.MorningFacts today = facts("Davide", "un allenamento di corsa", true, null, false);
        assertThat(CoachNudges.morning(today)).isEqualTo(CoachNudges.morning(today));
        java.util.Set<String> hellos = new java.util.HashSet<>();
        for (int day = 0; day < 30; day++) {
            hellos.add(CoachNudges.morning(new CoachNudges.MorningFacts(ATHLETE, MONDAY.plusDays(day), "Davide", null,
                    false, "", null, true)).lines().get(0).key());
        }
        assertThat(hellos).as("in un mese, più di un saluto").hasSizeGreaterThan(1);
    }

    /** Il testo intero, scritto con i pacchetti veri, dalle letture vere del servizio: nessuna parentesi, nessun doppio apostrofo. */
    @Test
    @DisplayName("scritto nelle due lingue: il nome, la corsa di oggi, la gara fra cinque giorni, il check-up; paragrafi staccati")
    void theWholeText() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, MONDAY, null, null, null, null, "Lento · 10 km");
        when(sessions.between(ATHLETE, MONDAY, MONDAY)).thenReturn(List.of(run));
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        when(accounts.findById(ATHLETE)).thenReturn(Optional.of(new UserAccount(ATHLETE, "d@x.it", "h", "Davide", null)));
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        when(checkIns.today(ATHLETE)).thenReturn(Optional.empty());
        AthleteEventRepository events = mock(AthleteEventRepository.class);
        when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(ATHLETE, MONDAY, MONDAY)).thenReturn(List.of());
        when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(ATHLETE, MONDAY.plusDays(1), MONDAY.plusDays(14)))
                .thenReturn(List.of(new AthleteEvent(ATHLETE, MONDAY.plusDays(5), EventKind.RACE, "Milano Marathon", null,
                        SportType.RUNNING)));
        CoachNudges nudges = new CoachNudges(mock(CoachNudgeRepository.class), mock(ChatService.class),
                mock(AthleteClock.class), mock(PainFollowUp.class), mock(RacesWaitingForAResult.class),
                mock(HealthSleepService.class), checkIns, mock(NutritionEntryRepository.class), sessions, words(), accounts,
                mock(ChatTurnContexts.class));
        nudges.setEvents(provider(events));

        CoachNudges.SaidByJava italian = nudges.goodMorning(ATHLETE, EIGHT, Locale.ITALIAN);
        assertThat(italian.text()).contains("Davide").contains("un allenamento di corsa")
                .contains("Alla gara Milano Marathon mancano 5 giorni.").contains("check-up")
                .contains("\n\n").doesNotContain("{").doesNotContain("''");
        assertThat(italian.links()).containsExactly(AppSection.TODAY, AppSection.DIET, AppSection.CHECK_UP);

        when(checkIns.today(ATHLETE)).thenReturn(Optional.of(mock(DailyCheckInView.class)));
        CoachNudges.SaidByJava english = nudges.goodMorning(ATHLETE, EIGHT, Locale.ENGLISH);
        assertThat(english.text()).contains("Davide").contains("a running session")
                .contains("5 days to go to the race Milano Marathon.").doesNotContain("check-up").doesNotContain("{");
        assertThat(english.links()).doesNotContain(AppSection.CHECK_UP);
    }

    private static <T> org.springframework.beans.factory.ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<T> provider = mock(org.springframework.beans.factory.ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    private static ResourceBundleMessageSource words() {
        ResourceBundleMessageSource words = new ResourceBundleMessageSource();
        words.setBasename("messages");
        words.setDefaultEncoding("UTF-8");
        words.setFallbackToSystemLocale(false);
        return words;
    }
}
