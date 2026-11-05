package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.ResultPrompt;
import app.hybrx.model.AppSection;
import app.hybrx.model.EventKind;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
import app.hybrx.repository.CoachNudgeRepository;
import app.hybrx.repository.NutritionEntryRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.service.CoachNudges.Kind;

/**
 * I messaggi che il coach scrive da solo in chat, con le parole di Java (05/11, Luca: «L'importante è che siano messaggi
 * sempre gestiti da Java, quindi che non costano calcolo»): la proposta di un dolore o dei DOMS che aspetta in «Hybrx
 * propone», il risultato di un test, una notte corta con il sonnellino e il letto presto se domani ci si allena, il cibo
 * del mattino di un giorno di seduta, il pasto non registrato entro le 13. Ogni motivo una volta, e mai il modello.
 */
class TheCoachWritesFirstTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate THURSDAY = LocalDate.of(2026, 11, 5);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private static CoachNudges.Facts quiet(LocalTime at) {
        return new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, at), null, null, null, List.of(), null, null,
                List.of(), List.of(), 0, false, false, null);
    }

    private static List<Kind> kinds(CoachNudges.Facts facts) {
        return CoachNudges.due(facts).stream().map(CoachNudges.Nudge::kind).toList();
    }

    @Test
    @DisplayName("una giornata senza niente: nessun messaggio")
    void nothingToSay() {
        assertThat(CoachNudges.due(quiet(LocalTime.of(14, 0)))).isEmpty();
    }

    @Test
    @DisplayName("il dolore e i DOMS rimandano a «Hybrx propone», il test al risultato")
    void theProposalsAndTheTest() {
        ResultPrompt test = new ResultPrompt(UUID.randomUUID(), "Test dei 5 km", THURSDAY.minusDays(1), 1, EventKind.TEST,
                SportType.RUNNING);
        ResultPrompt race = new ResultPrompt(UUID.randomUUID(), "10k", THURSDAY.minusDays(1), 1, EventKind.RACE,
                SportType.RUNNING);
        CoachNudges.Facts facts = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(8, 0)),
                "Ginocchio destro, 6 su 10: da quando l'hai segnato hai aggiunto 2 sedute.", "KNEE:RIGHT", "I DOMS…",
                List.of(test, race), null, null, List.of(), List.of(), 0, false, false, null);

        List<CoachNudges.Nudge> due = CoachNudges.due(facts);

        assertThat(due).extracting(CoachNudges.Nudge::kind)
                .containsExactly(Kind.PAIN_PROPOSAL, Kind.DOMS_PROPOSAL, Kind.TEST_RESULT);
        assertThat(due.get(0).links()).containsExactly(AppSection.PROPOSALS);
        assertThat(due.get(0).subject()).isEqualTo("2026-11-05:KNEE:RIGHT");
        assertThat(due.get(2).subject()).as("una volta per test, non per giorno").isEqualTo(test.eventId().toString());
        assertThat(due.get(2).links()).containsExactly(AppSection.RESULTS);
    }

    @Test
    @DisplayName("la notte corta: il sonnellino, e se domani c'è una seduta il letto presto")
    void aShortNight() {
        CoachNudges.Facts shortOne = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(7, 0)), null,
                null, null, List.of(), 5 * 60 + 10, null, List.of(), List.of("Ripetute"), 0, false, false, null);
        CoachNudges.Nudge night = CoachNudges.due(shortOne).get(0);
        assertThat(night.kind()).isEqualTo(Kind.SHORT_NIGHT);
        assertThat(night.key()).isEqualTo("nudge.night.short.tomorrow");
        assertThat(night.args()).containsExactly(5, 10, "Ripetute");

        CoachNudges.Facts poor = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(7, 0)), null, null,
                null, List.of(), 7 * 60, 2, List.of(), List.of(), 0, false, false, null);
        assertThat(CoachNudges.due(poor)).extracting(CoachNudges.Nudge::key).containsExactly("nudge.night.poor");

        CoachNudges.Facts enough = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(7, 0)), null,
                null, null, List.of(), 7 * 60, 4, List.of(), List.of(), 0, false, false, null);
        assertThat(CoachNudges.due(enough)).isEmpty();
    }

    @Test
    @DisplayName("il cibo del mattino in un giorno di seduta, e il pasto dopo le 13 solo per chi li registra")
    void theFood() {
        CoachNudges.Facts night = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(3, 0)), null, null,
                null, List.of(), null, null, List.of("Ripetute"), List.of(), 0, true, false, null);
        assertThat(kinds(night)).as("non di notte").isEmpty();

        CoachNudges.Facts morning = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(7, 30)), null,
                null, null, List.of(), null, null, List.of("Ripetute"), List.of(), 0, true, false, null);
        assertThat(kinds(morning)).containsExactly(Kind.FUEL_FOR_TODAY);

        CoachNudges.Facts lunch = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(13, 5)), null,
                null, null, List.of(), null, null, List.of(), List.of(), 0, true, false, null);
        assertThat(kinds(lunch)).containsExactly(Kind.NO_MEAL_YET);

        CoachNudges.Facts eaten = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(13, 5)), null,
                null, null, List.of(), null, null, List.of(), List.of(), 1, true, false, null);
        assertThat(kinds(eaten)).isEmpty();

        CoachNudges.Facts neverLogs = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(13, 5)), null,
                null, null, List.of(), null, null, List.of(), List.of(), 0, false, false, null);
        assertThat(kinds(neverLogs)).as("chi non registra i pasti non riceve il promemoria").isEmpty();

        CoachNudges.Facts evening = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(22, 0)), null,
                null, null, List.of(), null, null, List.of(), List.of(), 0, true, false, null);
        assertThat(kinds(evening)).as("la giornata è finita").isEmpty();
    }

    @Test
    @DisplayName("l'annuncio di Luca: una volta, con il nome dell'account, solo agli account di prima e fino a fine mese")
    void theAnnouncement() {
        CoachNudges.Facts luca = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(23, 0)), null, null,
                null, List.of(), null, null, List.of(), List.of(), 0, false, true, "Luca");
        CoachNudges.Nudge hello = CoachNudges.due(luca).get(0);
        assertThat(hello.kind()).isEqualTo(Kind.ANNOUNCEMENT);
        assertThat(hello.subject()).as("una volta per atleta, non per giorno").isEqualTo(CoachNudges.ANNOUNCEMENT_SUBJECT);
        assertThat(hello.key()).isEqualTo("nudge.announcement");
        assertThat(hello.args()).containsExactly("Luca");

        CoachNudges.Facts noName = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(23, 0)), null, null,
                null, List.of(), null, null, List.of(), List.of(), 0, false, true, "  ");
        assertThat(CoachNudges.due(noName)).extracting(CoachNudges.Nudge::key).containsExactly("nudge.announcement.noName");

        ResourceBundleMessageSource words = new ResourceBundleMessageSource();
        words.setBasename("messages");
        words.setDefaultEncoding("UTF-8");
        words.setFallbackToSystemLocale(false);
        assertThat(words.getMessage("nudge.announcement", new Object[] {"Luca"}, Locale.ITALIAN)).isEqualTo("Ciao Luca, da "
                + "oggi potrò scriverti messaggi in chat per aiutarti a organizzare i tuoi allenamenti e ricordarti le azioni "
                + "più importanti! Se hai qualsiasi dubbio chiedimi pure quello che vuoi e sarò felice di approfondire con te "
                + "come ti potrò aiutare ancora meglio d'ora in poi! :)");

        assertThat(CoachNudges.announces(java.time.Instant.parse("2026-11-05T21:00:00Z"), THURSDAY)).isTrue();
        assertThat(CoachNudges.announces(java.time.Instant.parse("2026-11-06T09:00:00Z"), THURSDAY.plusDays(1)))
                .as("un account nato dopo l'annuncio non lo riceve").isFalse();
        assertThat(CoachNudges.announces(java.time.Instant.parse("2026-10-01T09:00:00Z"), LocalDate.of(2026, 12, 1)))
                .as("a dicembre non si scrive più: il segno se ne va dopo trenta giorni, e l'annuncio tornerebbe")
                .isFalse();
    }

    @Test
    @DisplayName("scritti in chat con le frasi di Java, una volta per motivo: la seconda apertura non scrive niente")
    void onceAndInJava() {
        CoachNudgeRepository claims = mock(CoachNudgeRepository.class);
        ChatService chat = mock(ChatService.class);
        AthleteClock clock = mock(AthleteClock.class);
        PainFollowUp pains = mock(PainFollowUp.class);
        RacesWaitingForAResult results = mock(RacesWaitingForAResult.class);
        HealthSleepService sleep = mock(HealthSleepService.class);
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        NutritionEntryRepository meals = mock(NutritionEntryRepository.class);
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        ResourceBundleMessageSource words = new ResourceBundleMessageSource();
        words.setBasename("messages");
        words.setDefaultEncoding("UTF-8");
        words.setFallbackToSystemLocale(false);

        AthleteNow now = new AthleteNow(ROME, THURSDAY, LocalTime.of(8, 0));
        when(clock.now(ATHLETE)).thenReturn(now);
        when(clock.dayOfEating(ROME)).thenReturn(THURSDAY);
        when(pains.addedFor(eq(ATHLETE), any(), eq(now), any())).thenReturn(Optional.empty());
        when(pains.domsLine(eq(ATHLETE), eq(now), any())).thenReturn(Optional.empty());
        when(sleep.nightForTheCondition(ATHLETE, THURSDAY)).thenReturn(Optional.empty());
        when(checkIns.today(ATHLETE)).thenReturn(Optional.empty());
        PlannedSession intervals = new PlannedSession(ATHLETE);
        intervals.describe(SportType.RUNNING, THURSDAY, null, null, null, null, "Ripetute · 6 × 800 m");
        when(sessions.between(ATHLETE, THURSDAY, THURSDAY.plusDays(1))).thenReturn(List.of(intervals));
        when(claims.claim(ATHLETE, "FUEL_FOR_TODAY", "2026-11-05")).thenReturn(true, false);
        app.hybrx.repository.UserAccountRepository accounts = mock(app.hybrx.repository.UserAccountRepository.class);
        CoachNudges nudges = new CoachNudges(claims, chat, clock, pains, results, sleep, checkIns, meals, sessions,
                words, accounts);

        assertThat(nudges.catchUp(ATHLETE, Locale.ITALIAN)).isEqualTo(1);
        assertThat(nudges.catchUp(ATHLETE, Locale.ITALIAN)).isZero();

        verify(chat, times(1)).fromTheCoach(eq(ATHLETE), eq("Oggi hai in programma Ripetute. Ricordati di assumere i "
                + "macronutrienti e le calorie sufficienti a supportare il tuo allenamento."), eq(List.of(AppSection.DIET)));
        verify(chat, never()).fromTheCoach(eq(ATHLETE), anyString(), eq(List.of(AppSection.PROPOSALS)));
    }
}
