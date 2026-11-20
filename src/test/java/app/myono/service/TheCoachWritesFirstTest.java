package app.myono.service;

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

import app.myono.dto.AthleteNow;
import app.myono.dto.ResultPrompt;
import app.myono.model.AppSection;
import app.myono.model.EventKind;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.NutritionEntryRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.service.CoachNudges.Kind;

/**
 * I messaggi che il coach scrive da solo in chat, con le parole di Java (05/11, Luca: «L'importante è che siano messaggi
 * sempre gestiti da Java, quindi che non costano calcolo»): la proposta di un dolore o dei DOMS che aspetta in «Myono
 * propone», il risultato di un test, una notte corta con il sonnellino e il letto presto se domani ci si allena, il cibo
 * del mattino di un giorno di seduta, il pasto non registrato entro le 13. Ogni motivo una volta, e mai il modello.
 */
class TheCoachWritesFirstTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate THURSDAY = LocalDate.of(2026, 11, 5);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private static CoachNudges.Facts quiet(LocalTime at) {
        return new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, at), null, null, null, List.of(), null, null,
                List.of(), List.of(), 0, false, List.of(), null, List.of());
    }

    private static List<Kind> kinds(CoachNudges.Facts facts) {
        return CoachNudges.due(facts).stream().map(CoachNudges.Nudge::kind).toList();
    }

    @Test
    @DisplayName("«Quanto hai spinto?» in chat una volta per allenamento, con il nome, il giorno e la barra della Home")
    void theEffortInTheChat() {
        UUID run = UUID.randomUUID();
        CoachNudges.Facts facts = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(19, 0)), null, null,
                null, List.of(), null, null, List.of(), List.of(), 0, false, List.of(), null, List.of(), java.util.Map.of(),
                new EffortAsk.Card(run, "Corsa lenta", "oggi", false));

        List<CoachNudges.Nudge> due = CoachNudges.due(facts);

        assertThat(due).extracting(CoachNudges.Nudge::kind).containsExactly(Kind.EFFORT);
        assertThat(due.get(0).subject()).as("una volta per allenamento").isEqualTo(run.toString());
        assertThat(due.get(0).key()).isEqualTo("nudge.effort");
        assertThat(due.get(0).args()).containsExactly("Corsa lenta", "oggi");
        assertThat(due.get(0).links()).containsExactly(AppSection.EFFORT);
        assertThat(AppSection.EFFORT.path()).as("la carta ha quell'id").isEqualTo("/dashboard#sforzo");
        assertThat(words().getMessage("nudge.effort", new Object[] {"Corsa lenta", "oggi"}, Locale.ITALIAN))
                .isEqualTo("Com'è andato «Corsa lenta» oggi? Dimmi quanto hai spinto: un tocco sulla barra, e la condizione"
                        + " lo conta.");
    }

    @Test
    @DisplayName("una giornata senza niente: nessun messaggio")
    void nothingToSay() {
        assertThat(CoachNudges.due(quiet(LocalTime.of(14, 0)))).isEmpty();
    }

    @Test
    @DisplayName("il dolore e i DOMS rimandano a «Myono propone», il test al risultato")
    void theProposalsAndTheTest() {
        ResultPrompt test = new ResultPrompt(UUID.randomUUID(), "Test dei 5 km", THURSDAY.minusDays(1), 1, EventKind.TEST,
                SportType.RUNNING);
        ResultPrompt race = new ResultPrompt(UUID.randomUUID(), "10k", THURSDAY.minusDays(1), 1, EventKind.RACE,
                SportType.RUNNING);
        CoachNudges.Facts facts = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(8, 0)),
                "Ginocchio destro, 6 su 10: da quando l'hai segnato hai aggiunto 2 sedute.", "KNEE:RIGHT", "I DOMS…",
                List.of(test, race), null, null, List.of(), List.of(), 0, false, List.of(), null, List.of());

        List<CoachNudges.Nudge> due = CoachNudges.due(facts);

        assertThat(due).extracting(CoachNudges.Nudge::kind)
                .containsExactly(Kind.PAIN_PROPOSAL, Kind.DOMS_PROPOSAL, Kind.TEST_RESULT);
        assertThat(due.get(0).links()).containsExactly(AppSection.PROPOSALS);
        assertThat(due.get(0).subject()).isEqualTo("2026-11-05:KNEE:RIGHT");
        assertThat(due.get(2).subject()).as("una volta per test, non per giorno").isEqualTo(test.eventId().toString());
        assertThat(due.get(2).links()).as("il bottone è quello del test, non la pagina delle gare").isEmpty();
        assertThat(due.get(2).result()).as("il foglio del risultato di quel test").isEqualTo(test.eventId());
    }

    @Test
    @DisplayName("la notte corta: il sonnellino, e se domani c'è una seduta il letto presto")
    void aShortNight() {
        CoachNudges.Facts shortOne = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(7, 0)), null,
                null, null, List.of(), 5 * 60 + 10, null, List.of(), List.of("Ripetute"), 0, false, List.of(), null, List.of());
        CoachNudges.Nudge night = CoachNudges.due(shortOne).get(0);
        assertThat(night.kind()).isEqualTo(Kind.SHORT_NIGHT);
        assertThat(night.key()).isEqualTo("nudge.night.short.tomorrow");
        assertThat(night.args()).containsExactly(5, 10, "Ripetute");

        CoachNudges.Facts poor = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(7, 0)), null, null,
                null, List.of(), 7 * 60, 2, List.of(), List.of(), 0, false, List.of(), null, List.of());
        assertThat(CoachNudges.due(poor)).extracting(CoachNudges.Nudge::key).containsExactly("nudge.night.poor");

        CoachNudges.Facts enough = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(7, 0)), null,
                null, null, List.of(), 7 * 60, 4, List.of(), List.of(), 0, false, List.of(), null, List.of());
        assertThat(CoachNudges.due(enough)).isEmpty();

        // Di notte no (20/11): a mezzanotte e un quarto «oggi un sonnellino» parlerebbe di un giorno appena cominciato.
        CoachNudges.Facts atNight = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(0, 15)), null, null,
                null, List.of(), 5 * 60, 2, List.of(), List.of("Ripetute"), 0, false, List.of(), null, List.of());
        assertThat(CoachNudges.due(atNight)).as("la notte corta aspetta il mattino").isEmpty();
    }

    @Test
    @DisplayName("il cibo del mattino in un giorno di seduta, e il pasto dopo le 13 solo per chi li registra")
    void theFood() {
        CoachNudges.Facts night = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(3, 0)), null, null,
                null, List.of(), null, null, List.of("Ripetute"), List.of(), 0, true, List.of(), null, List.of());
        assertThat(kinds(night)).as("non di notte").isEmpty();

        CoachNudges.Facts morning = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(7, 30)), null,
                null, null, List.of(), null, null, List.of("Ripetute"), List.of(), 0, true, List.of(), null, List.of());
        assertThat(kinds(morning)).containsExactly(Kind.FUEL_FOR_TODAY);

        CoachNudges.Facts lunch = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(13, 5)), null,
                null, null, List.of(), null, null, List.of(), List.of(), 0, true, List.of(), null, List.of());
        assertThat(kinds(lunch)).containsExactly(Kind.NO_MEAL_YET);

        CoachNudges.Facts eaten = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(13, 5)), null,
                null, null, List.of(), null, null, List.of(), List.of(), 1, true, List.of(), null, List.of());
        assertThat(kinds(eaten)).isEmpty();

        CoachNudges.Facts neverLogs = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(13, 5)), null,
                null, null, List.of(), null, null, List.of(), List.of(), 0, false, List.of(), null, List.of());
        assertThat(kinds(neverLogs)).as("chi non registra i pasti non riceve il promemoria").isEmpty();

        CoachNudges.Facts evening = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(22, 0)), null,
                null, null, List.of(), null, null, List.of(), List.of(), 0, true, List.of(), null, List.of());
        assertThat(kinds(evening)).as("la giornata è finita").isEmpty();
    }

    @Test
    @DisplayName("l'annuncio: una volta, con il nome dell'account, solo agli account di prima e fino a fine mese")
    void theAnnouncement() {
        CoachNudges.Facts luca = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(23, 0)), null, null,
                null, List.of(), null, null, List.of(), List.of(), 0, false, List.of(CoachNudges.ANNOUNCEMENT_SUBJECT), "Luca", List.of());
        CoachNudges.Nudge hello = CoachNudges.due(luca).get(0);
        assertThat(hello.kind()).isEqualTo(Kind.ANNOUNCEMENT);
        assertThat(hello.subject()).as("una volta per atleta, non per giorno").isEqualTo(CoachNudges.ANNOUNCEMENT_SUBJECT);
        assertThat(hello.key()).isEqualTo("nudge.announcement");
        assertThat(hello.args()).containsExactly("Luca");

        CoachNudges.Facts noName = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(23, 0)), null, null,
                null, List.of(), null, null, List.of(), List.of(), 0, false, List.of(CoachNudges.ANNOUNCEMENT_SUBJECT), "  ", List.of());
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

    /**
     * <b>Le alzate lette si dicono e si confermano</b> (07/11, Luca: «Correzione 2 ok»): con squat, panca e stacco letti dalle
     * sedute del giorno il messaggio li nomina e chiede di confermarli, invece di «scrivi il risultato». Senza alzate lette resta
     * la frase di prima.
     */
    @Test
    @DisplayName("un test di forza con le alzate lette: il messaggio le dice e chiede di confermarle")
    void theLiftsReadAreSaid() {
        ResultPrompt strength = new ResultPrompt(UUID.randomUUID(), "Test di forza", THURSDAY.minusDays(1), 1, EventKind.TEST,
                SportType.STRENGTH);
        CoachNudges.Facts read = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(9, 0)), null, null, null,
                List.of(strength), null, null, List.of(), List.of(), 0, false, List.of(), null, List.of(),
                java.util.Map.of(strength.eventId(), "Squat 80×5, Panca piana 90×5, Stacco da terra 100×5"));

        CoachNudges.Nudge nudge = CoachNudges.due(read).get(0);
        assertThat(nudge.key()).isEqualTo("nudge.testResult.read");
        assertThat(nudge.args()).containsExactly("Test di forza", "Squat 80×5, Panca piana 90×5, Stacco da terra 100×5");
        assertThat(nudge.subject()).as("lo stesso soggetto: un messaggio per test").isEqualTo(strength.eventId().toString());

        CoachNudges.Facts unread = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(9, 0)), null, null, null,
                List.of(strength), null, null, List.of(), List.of(), 0, false, List.of(), null, List.of());
        assertThat(CoachNudges.due(unread).get(0).key()).isEqualTo("nudge.testResult");
    }

    @Test
    @DisplayName("un test con il suo allenamento chiede il risultato; passato senza, chiede perché è saltato")
    void aTestIsAWorkout() {
        ResultPrompt run = new ResultPrompt(UUID.randomUUID(), "Test dei 5 km", THURSDAY, 0, EventKind.TEST,
                SportType.RUNNING);
        ResultPrompt skipped = new ResultPrompt(UUID.randomUUID(), "Test di forza", THURSDAY.minusDays(1), 1, EventKind.TEST,
                SportType.STRENGTH);
        CoachNudges.Facts facts = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(21, 0)), null, null,
                null, List.of(run), null, null, List.of(), List.of(), 0, false, List.of(), null, List.of(skipped));

        List<CoachNudges.Nudge> due = CoachNudges.due(facts);

        assertThat(due).extracting(CoachNudges.Nudge::kind).containsExactly(Kind.TEST_RESULT, Kind.TEST_MISSED);
        assertThat(due.get(1).subject()).as("una volta per test").isEqualTo(skipped.eventId().toString());
        assertThat(due.get(1).key()).isEqualTo("nudge.testMissed");
        assertThat(due.get(1).args()).containsExactly("Test di forza", THURSDAY.minusDays(1));
        assertThat(due.get(1).links()).isEmpty();
        assertThat(due.get(1).result()).as("06/11, Davide: «Collegamento e inserimento risultati test»: se l'ha fatto senza "
                + "registrarlo, il foglio del risultato è sotto").isEqualTo(skipped.eventId());
    }

    /**
     * Il test di oggi senza la sua attività (06/11, Davide: <i>«oggi era previsto un test, registra o importa l'attività se l'hai
     * fatta e inserisci il risultato, se non l'hai fatta scrivimelo qua e la riprogrammiamo»</i>): la sera di quel giorno, con
     * «Oggi»; uno con la sua attività no; e un test passato una volta sola, anche se è fra quelli di stasera.
     */
    @Test
    @DisplayName("la sera del test senza attività: «Oggi era previsto», registra o riprogramma; con l'attività no")
    void tonightTheTestIsAsked() {
        ResultPrompt today = new ResultPrompt(UUID.randomUUID(), "Test di forza", THURSDAY, 0, EventKind.TEST,
                SportType.STRENGTH);
        ResultPrompt done = new ResultPrompt(UUID.randomUUID(), "Test dei 5 km", THURSDAY, 0, EventKind.TEST,
                SportType.RUNNING);
        ResultPrompt yesterday = new ResultPrompt(UUID.randomUUID(), "Test del nuoto", THURSDAY.minusDays(1), 1,
                EventKind.TEST, SportType.SWIMMING);

        List<ResultPrompt> missed = CoachNudges.missed(List.of(yesterday), List.of(today, done),
                java.util.Set.of(done.eventId()), THURSDAY);
        assertThat(missed).extracting(ResultPrompt::eventId).containsExactly(yesterday.eventId(), today.eventId());

        CoachNudges.Facts facts = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(20, 0)), null, null,
                null, List.of(), null, null, List.of(), List.of(), 0, false, List.of(), null, missed);
        List<CoachNudges.Nudge> due = CoachNudges.due(facts);
        assertThat(due).extracting(CoachNudges.Nudge::key).containsExactly("nudge.testMissed", "nudge.testMissed.today");
        assertThat(due.get(1).args()).containsExactly("Test di forza");
        assertThat(due.get(1).result()).isEqualTo(today.eventId());

        org.springframework.context.support.ResourceBundleMessageSource words =
                new org.springframework.context.support.ResourceBundleMessageSource();
        words.setBasename("messages");
        words.setDefaultEncoding("UTF-8");
        words.setFallbackToSystemLocale(false);
        assertThat(words.getMessage("nudge.testMissed.today", new Object[] {"Test di forza"}, Locale.ITALIAN))
                .isEqualTo("Oggi era previsto «Test di forza»: se l'hai fatto, registra o importa l'attività e inserisci il "
                        + "risultato; se non l'hai fatto, scrivimelo qui e lo riprogrammiamo.");
    }

    @Test
    @DisplayName("il test di ieri senza il suo allenamento: in chat la domanda del perché, non «Hai fatto»")
    void theSkippedTestIsAskedWhy() {
        CoachNudgeRepository claims = mock(CoachNudgeRepository.class);
        ChatService chat = mock(ChatService.class);
        AthleteClock clock = mock(AthleteClock.class);
        PainFollowUp pains = mock(PainFollowUp.class);
        RacesWaitingForAResult results = mock(RacesWaitingForAResult.class);
        HealthSleepService sleep = mock(HealthSleepService.class);
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        AthleteNow now = new AthleteNow(ROME, THURSDAY, LocalTime.of(0, 1));
        when(clock.now(ATHLETE)).thenReturn(now);
        when(clock.dayOfEating(ROME)).thenReturn(THURSDAY);
        when(pains.addedFor(eq(ATHLETE), any(), eq(now), any())).thenReturn(Optional.empty());
        when(pains.domsLine(eq(ATHLETE), eq(now), any())).thenReturn(Optional.empty());
        when(sleep.nightForTheCondition(ATHLETE, THURSDAY)).thenReturn(Optional.empty());
        when(checkIns.today(ATHLETE)).thenReturn(Optional.empty());
        ResultPrompt strength = new ResultPrompt(UUID.randomUUID(), "Test di forza", THURSDAY.minusDays(1), 1,
                EventKind.TEST, SportType.STRENGTH);
        when(results.waitingFor(ATHLETE, now)).thenReturn(List.of(strength));
        when(results.testsWithTheirWorkout(ATHLETE, now)).thenReturn(java.util.Set.of());
        when(claims.claim(eq(ATHLETE), anyString(), anyString())).thenReturn(true);
        CoachNudges nudges = new CoachNudges(claims, chat, clock, pains, results, sleep, checkIns,
                mock(NutritionEntryRepository.class), sessions, words(), mock(app.myono.repository.UserAccountRepository.class),
                mock(ChatTurnContexts.class));

        assertThat(nudges.catchUp(ATHLETE, Locale.ITALIAN)).isEqualTo(1);

        verify(claims, never()).claim(ATHLETE, "TEST_RESULT", strength.eventId().toString());
        verify(chat).fromTheCoach(eq(ATHLETE), eq("Per mercoledì 4 era previsto «Test di forza»: se l'hai fatto, registra "
                + "o importa l'attività e inserisci il risultato; se non l'hai fatto, scrivimelo qui e lo riprogrammiamo."),
                eq(List.of()), eq(strength.eventId()));
    }

    @Test
    @DisplayName("l'annuncio di nuovo, per provare il pallino: solo agli account che vedono il contesto, e fino all'08/11")
    void theAnnouncementAgain() {
        CoachNudges.Facts both = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(23, 0)), null, null,
                null, List.of(), null, null, List.of(), List.of(), 0, false,
                List.of(CoachNudges.ANNOUNCEMENT_SUBJECT, CoachNudges.ANNOUNCED_AGAIN_SUBJECT), "Davide", List.of());
        assertThat(CoachNudges.due(both)).extracting(CoachNudges.Nudge::subject)
                .containsExactly(CoachNudges.ANNOUNCEMENT_SUBJECT, CoachNudges.ANNOUNCED_AGAIN_SUBJECT);
        CoachNudges.Facts probe = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(23, 0)), null, null,
                null, List.of(), null, null, List.of(), List.of(), 0, false, List.of(CoachNudges.DOT_TEST_SUBJECT), "Davide",
                List.of());
        CoachNudges.Nudge dot = CoachNudges.due(probe).get(0);
        assertThat(dot.subject()).isEqualTo(CoachNudges.DOT_TEST_SUBJECT);
        assertThat(dot.key()).as("la prova del pallino, non un terzo annuncio").isEqualTo("nudge.dotTest");
        assertThat(words().getMessage(dot.key(), dot.args().toArray(), Locale.ITALIAN)).startsWith("Questo è un messaggio di prova");
        assertThat(CoachNudges.announcesAgain(LocalDate.of(2026, 11, 8))).isTrue();
        assertThat(CoachNudges.announcesAgain(LocalDate.of(2026, 11, 9))).isFalse();
    }

    @Test
    @DisplayName("la Home fa il giro al più una volta ogni dieci minuti per atleta: una seconda apertura non rilegge niente")
    void theHomeAsksOnceInAWhile() {
        CoachNudges nudges = new CoachNudges(mock(CoachNudgeRepository.class), mock(ChatService.class),
                mock(AthleteClock.class), mock(PainFollowUp.class), mock(RacesWaitingForAResult.class),
                mock(HealthSleepService.class), mock(DailyCheckInService.class), mock(NutritionEntryRepository.class),
                mock(PlannedSessionRepository.class), words(), mock(app.myono.repository.UserAccountRepository.class),
                mock(ChatTurnContexts.class));
        assertThat(nudges.homeMayCatchUp(ATHLETE)).isTrue();
        assertThat(nudges.homeMayCatchUp(ATHLETE)).isFalse();
        assertThat(nudges.homeMayCatchUp(UUID.randomUUID())).as("un altro atleta").isTrue();
    }

    @Test
    @DisplayName("nessuna frase del coach esce con l'apostrofo doppio: una senza argomenti non passa dal formattatore")
    void noDoubledApostrophe() throws Exception {
        // 06/11, nella cattura del messaggio di prova: «se l''hai visto». Spring rende una frase senza argomenti così com'è,
        // e una con gli argomenti dal formattatore, che di «''» fa «'». Ogni frase nudge.* resa come la scrive il coach.
        for (String bundle : List.of("messages_it.properties", "messages.properties")) {
            java.util.Properties keys = new java.util.Properties();
            try (var in = new java.io.InputStreamReader(getClass().getClassLoader().getResourceAsStream(bundle),
                    java.nio.charset.StandardCharsets.UTF_8)) {
                keys.load(in);
            }
            Locale locale = bundle.contains("_it") ? Locale.ITALIAN : Locale.ENGLISH;
            for (String key : keys.stringPropertyNames()) {
                if (!key.startsWith("nudge.")) {
                    continue;
                }
                boolean hasArgs = keys.getProperty(key).matches("(?s).*\\{\\d.*");
                // Una frase che conta (le sedute della settimana, 08/11) vuole numeri: «x» non è una quantità.
                boolean counts = keys.getProperty(key).contains(",choice,");
                Object[] args = !hasArgs ? new Object[0] : counts ? new Object[] {2, 1, 0} : new Object[] {"x", "y", "z"};
                String said = words().getMessage(key, args, locale);
                assertThat(said).as("%s in %s", key, bundle).doesNotContain("''");
            }
        }
    }

    private static ResourceBundleMessageSource words() {
        ResourceBundleMessageSource words = new ResourceBundleMessageSource();
        words.setBasename("messages");
        words.setDefaultEncoding("UTF-8");
        words.setFallbackToSystemLocale(false);
        return words;
    }

    @Test
    @DisplayName("il buongiorno del modello sta per arrivare: i messaggi di Java del mattino aspettano; se non arriva, parlano")
    @SuppressWarnings("unchecked")
    void javaWaitsForTheOpening() {
        for (boolean expected : new boolean[] {true, false}) {
            CoachNudgeRepository claims = mock(CoachNudgeRepository.class);
            ChatService chat = mock(ChatService.class);
            AthleteClock clock = mock(AthleteClock.class);
            PainFollowUp pains = mock(PainFollowUp.class);
            HealthSleepService sleep = mock(HealthSleepService.class);
            DailyCheckInService checkIns = mock(DailyCheckInService.class);
            PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
            AthleteNow now = new AthleteNow(ROME, THURSDAY, LocalTime.of(6, 55));
            when(clock.now(ATHLETE)).thenReturn(now);
            when(clock.dayOfEating(ROME)).thenReturn(THURSDAY);
            when(pains.addedFor(eq(ATHLETE), any(), eq(now), any())).thenReturn(Optional.empty());
            when(pains.domsLine(eq(ATHLETE), eq(now), any())).thenReturn(Optional.empty());
            when(sleep.nightForTheCondition(ATHLETE, THURSDAY)).thenReturn(Optional.empty());
            when(checkIns.today(ATHLETE)).thenReturn(Optional.empty());
            PlannedSession intervals = new PlannedSession(ATHLETE);
            intervals.describe(SportType.RUNNING, THURSDAY, null, null, null, null, "Ripetute · 6 × 800 m");
            when(sessions.between(ATHLETE, THURSDAY, THURSDAY.plusDays(1))).thenReturn(List.of(intervals));
            when(claims.claim(eq(ATHLETE), anyString(), anyString())).thenReturn(true);
            DayBookends bookends = mock(DayBookends.class);
            when(bookends.openingExpected(ATHLETE, now)).thenReturn(expected);
            org.springframework.beans.factory.ObjectProvider<DayBookends> provider =
                    mock(org.springframework.beans.factory.ObjectProvider.class);
            when(provider.getIfAvailable()).thenReturn(bookends);
            CoachNudges nudges = new CoachNudges(claims, chat, clock, pains, mock(RacesWaitingForAResult.class), sleep,
                    checkIns, mock(NutritionEntryRepository.class), sessions, words(),
                    mock(app.myono.repository.UserAccountRepository.class), mock(ChatTurnContexts.class));
            nudges.setBookends(provider);

            assertThat(nudges.catchUp(ATHLETE, Locale.ITALIAN)).as(expected ? "tace" : "parla").isEqualTo(expected ? 0 : 1);
        }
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
        when(claims.claim(ATHLETE, "TODAY_PLAN", "2026-11-05")).thenReturn(true, false);
        app.myono.repository.UserAccountRepository accounts = mock(app.myono.repository.UserAccountRepository.class);
        CoachNudges nudges = new CoachNudges(claims, chat, clock, pains, results, sleep, checkIns, meals, sessions,
                words, accounts, mock(ChatTurnContexts.class));

        assertThat(nudges.catchUp(ATHLETE, Locale.ITALIAN)).isEqualTo(1);
        assertThat(nudges.catchUp(ATHLETE, Locale.ITALIAN)).isZero();

        // Un messaggio solo per la seduta e per il cibo, con tutti e due i collegamenti (20/11).
        verify(chat, times(1)).fromTheCoach(eq(ATHLETE), org.mockito.ArgumentMatchers.argThat((String text) ->
                        text.startsWith("Ciao, oggi hai in programma") && text.contains("tieni d'occhio in Alimentazione")),
                eq(List.of(AppSection.TODAY, AppSection.DIET)), org.mockito.ArgumentMatchers.isNull());
        verify(chat, never()).fromTheCoach(eq(ATHLETE), anyString(), eq(List.of(AppSection.PROPOSALS)), any());
    }

    /**
     * Un test annullato con la sua seduta (10/11, Luca: «Test annullato coach sa e chiede perché in chat nel caso»): il coach
     * chiede come mai, una volta, e solo se il motivo non è detto. Con lo stesso soggetto della domanda sul test saltato, che
     * la sera non arriva anche lei.
     */
    @Test
    @DisplayName("il test annullato senza motivo: «Hai annullato… come mai?», e non anche «era previsto…»")
    void aTestCalledOffIsAskedAbout() {
        ResultPrompt runTest = new ResultPrompt(UUID.randomUUID(), "Test dei 5 km", THURSDAY, 0, EventKind.TEST,
                SportType.RUNNING);
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, THURSDAY, null, null, null, null, "Test · 5 km");
        run.skip();
        PlannedSession gym = new PlannedSession(ATHLETE);
        gym.describe(SportType.STRENGTH, THURSDAY, null, null, null, null, "Forza");

        assertThat(CoachNudges.calledOff(List.of(runTest), List.of(run, gym))).containsExactly(runTest);
        PlannedSession said = new PlannedSession(ATHLETE);
        said.describe(SportType.RUNNING, THURSDAY, null, null, null, null, "Test · 5 km");
        said.skip(app.myono.model.SkipReason.CHOSE_NOT_TO, "Ginocchio");
        assertThat(CoachNudges.calledOff(List.of(runTest), List.of(said))).as("il motivo è detto: non si chiede").isEmpty();
        PlannedSession open = new PlannedSession(ATHLETE);
        open.describe(SportType.RUNNING, THURSDAY, null, null, null, null, "Test · 5 km");
        assertThat(CoachNudges.calledOff(List.of(runTest), List.of(run, open))).as("una corsa ancora da fare").isEmpty();

        CoachNudges.Facts facts = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(19, 0)), null, null,
                null, List.of(), null, null, List.of(), List.of(), 0, false, List.of(), null, List.of(runTest))
                .withCalledOff(List.of(runTest));
        List<CoachNudges.Nudge> due = CoachNudges.due(facts);
        assertThat(due).extracting(CoachNudges.Nudge::kind).containsExactly(Kind.TEST_MISSED);
        assertThat(due.get(0).key()).isEqualTo("nudge.testCalledOff.today");
        assertThat(due.get(0).subject()).isEqualTo(runTest.eventId().toString());
        assertThat(words().getMessage("nudge.testCalledOff.today", new Object[] {"Test dei 5 km"}, Locale.ITALIAN))
                .isEqualTo("Hai annullato «Test dei 5 km» di oggi: come mai? Dimmelo qui, così lo riprogrammiamo nel momento"
                        + " giusto.");
    }

    /**
     * Con l'apertura della giornata già scritta dal modello (09/11, {@link DayBookends}), il cibo del mattino non arriva una
     * seconda volta con la frase di Java: l'apertura parla già della seduta di oggi e di cosa assumere.
     */
    @Test
    @DisplayName("aperta la giornata, il messaggio del mattino di Java non si ripete")
    void theOpeningSaysTheMorning() {
        CoachNudgeRepository claims = mock(CoachNudgeRepository.class);
        ChatService chat = mock(ChatService.class);
        AthleteClock clock = mock(AthleteClock.class);
        PainFollowUp pains = mock(PainFollowUp.class);
        HealthSleepService sleep = mock(HealthSleepService.class);
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        AthleteNow now = new AthleteNow(ROME, THURSDAY, LocalTime.of(8, 30));
        when(clock.now(ATHLETE)).thenReturn(now);
        when(clock.dayOfEating(ROME)).thenReturn(THURSDAY);
        when(pains.addedFor(eq(ATHLETE), any(), eq(now), any())).thenReturn(Optional.empty());
        when(pains.domsLine(eq(ATHLETE), eq(now), any())).thenReturn(Optional.empty());
        when(sleep.nightForTheCondition(ATHLETE, THURSDAY)).thenReturn(Optional.empty());
        when(checkIns.today(ATHLETE)).thenReturn(Optional.empty());
        PlannedSession intervals = new PlannedSession(ATHLETE);
        intervals.describe(SportType.RUNNING, THURSDAY, null, null, null, null, "Ripetute · 6 × 800 m");
        when(sessions.between(ATHLETE, THURSDAY, THURSDAY.plusDays(1))).thenReturn(List.of(intervals));
        when(claims.claim(eq(ATHLETE), anyString(), anyString())).thenReturn(true);
        when(claims.taken(ATHLETE, "DAY_OPEN", "2026-11-05")).thenReturn(true);
        CoachNudges nudges = new CoachNudges(claims, chat, clock, pains, mock(RacesWaitingForAResult.class), sleep,
                checkIns, mock(NutritionEntryRepository.class), sessions, words(),
                mock(app.myono.repository.UserAccountRepository.class), mock(ChatTurnContexts.class));

        assertThat(nudges.catchUp(ATHLETE, Locale.ITALIAN)).isZero();
        verify(claims, never()).claim(ATHLETE, "TODAY_PLAN", "2026-11-05");
        verify(chat, never()).fromTheCoach(any(), anyString(), any(), any());
    }

    /**
     * Le richieste della Home anche in chat (08/11, Luca: «Ti ho detto che tutti i messaggi che appaiono in home devono allo
     * stesso tempo inviare un messaggio e una notifica in chat»): «Pesati oggi» e «Sistema la settimana» comparivano solo in
     * Home. Le stesse condizioni delle due carte, una volta per giorno e per settimana.
     */
    @Test
    @DisplayName("«Pesati oggi» e «Sistema la settimana» anche in chat, con il collegamento della carta")
    void theHomeCardsWriteToo() {
        LocalDate nextMonday = THURSDAY.plusDays(4);
        CoachNudges.Facts facts = quiet(LocalTime.of(9, 0)).withHome(
                new CoachNudges.Home(true, nextMonday, true, 5, 2));
        List<CoachNudges.Nudge> due = CoachNudges.due(facts);

        CoachNudges.Nudge weigh = due.stream().filter(n -> n.kind() == Kind.WEIGH_TODAY).findFirst().orElseThrow();
        assertThat(weigh.subject()).isEqualTo(THURSDAY.toString());
        assertThat(weigh.links()).containsExactly(AppSection.WEIGH_IN);

        CoachNudges.Nudge week = due.stream().filter(n -> n.kind() == Kind.WEEK_SETUP).findFirst().orElseThrow();
        assertThat(week.subject()).as("una volta per settimana").isEqualTo(nextMonday.toString());
        assertThat(week.key()).isEqualTo("nudge.weekSetup.next");
        assertThat(week.args()).containsExactly(5, 2);
        assertThat(week.links()).containsExactly(AppSection.HOURS);

        assertThat(kinds(quiet(LocalTime.of(9, 0)))).as("senza le carte, niente").doesNotContain(Kind.WEIGH_TODAY,
                Kind.WEEK_SETUP);
        assertThat(CoachNudges.due(quiet(LocalTime.of(9, 0)).withHome(new CoachNudges.Home(false, nextMonday, false, 0, 0)))
                .stream().filter(n -> n.kind() == Kind.WEEK_SETUP).map(CoachNudges.Nudge::key))
                .as("senza un piano non c'è niente da smistare: niente messaggio, come niente carta (13/11)").isEmpty();
    }

    /** Ogni chiave dei messaggi nuovi c'è nelle due lingue, e si scrive. */
    @Test
    @DisplayName("le frasi dei messaggi della Home esistono in italiano e in inglese")
    void theirSentencesExist() {
        ResourceBundleMessageSource bundle = new ResourceBundleMessageSource();
        bundle.setBasenames("messages");
        bundle.setDefaultEncoding("UTF-8");
        bundle.setFallbackToSystemLocale(false);
        for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            for (String key : List.of("nudge.weighToday", "nudge.weekSetup.next", "nudge.weekSetup.this")) {
                assertThat(bundle.getMessage(key, new Object[] {5, 2}, locale)).as(key + " " + locale).doesNotContain("{");
            }
        }
    }

    /**
     * Luca, 08/11: <i>«ogni giorno in cui è prevista una seduta di allenamento, di test o di gara, il coach ti manda una notifica
     * in chat, solo in chat [...] con scritto: ciao, nome utente, oggi hai in programma [...] E mi raccomando, dacci dentro, e
     * sotto il collegamento vai al tuo programma»</i>.
     */
    @Test
    @DisplayName("il giorno di una seduta: «Ciao Luca, oggi hai in programma…», una volta al giorno, dal mattino, con il collegamento")
    void theDayOfASessionIsSaid() {
        CoachNudges.Facts named = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(7, 0)), null, null, null,
                List.of(), null, null, List.of(), List.of(), 0, false, List.of(), "Luca", List.of())
                .withHome(CoachNudges.Home.NONE.planning("il test di forza e un allenamento di corsa"));
        CoachNudges.Nudge today = CoachNudges.due(named).stream().filter(n -> n.kind() == Kind.TODAY_PLAN).findFirst()
                .orElseThrow();
        assertThat(today.subject()).as("una volta al giorno").isEqualTo(THURSDAY.toString());
        assertThat(today.key()).isEqualTo("nudge.today");
        assertThat(today.args()).containsExactly("Luca", "il test di forza e un allenamento di corsa");
        assertThat(today.links()).containsExactly(AppSection.TODAY);
        assertThat(words().getMessage(today.key(), today.args().toArray(), Locale.ITALIAN))
                .isEqualTo("Ciao Luca, oggi hai in programma il test di forza e un allenamento di corsa.");

        assertThat(kinds(quiet(LocalTime.of(4, 0)).withHome(CoachNudges.Home.NONE.planning("un allenamento di corsa"))))
                .as("non di notte").doesNotContain(Kind.TODAY_PLAN);

        // Con una seduta da sostenere il messaggio del cibo è lo stesso messaggio, con i due collegamenti: uno solo (20/11).
        CoachNudges.Facts withFuel = new CoachNudges.Facts(new AthleteNow(ROME, THURSDAY, LocalTime.of(7, 0)), null, null, null,
                List.of(), null, null, List.of("Lungo"), List.of(), 0, false, List.of(), "Davide", List.of())
                .withHome(CoachNudges.Home.NONE.planning("un allenamento di corsa"));
        assertThat(kinds(withFuel)).as("un messaggio solo, non due").containsExactly(Kind.TODAY_PLAN);
        CoachNudges.Nudge both = CoachNudges.due(withFuel).get(0);
        assertThat(both.key()).isEqualTo("nudge.today.fuel");
        assertThat(both.links()).containsExactly(AppSection.TODAY, AppSection.DIET);
        assertThat(words().getMessage(both.key(), both.args().toArray(), Locale.ITALIAN)).isEqualTo("Ciao Davide, oggi hai in programma"
                + " un allenamento di corsa. Per arrivarci bene tieni d'occhio in Alimentazione quello che assumi.");

        // Con le cifre vere dell'obiettivo (20/11): la coda la scrive Java dai numeri della carta Alimentazione.
        CoachNudges.Nudge figures = CoachNudges.due(withFuel.withHome(CoachNudges.Home.NONE.planning("un allenamento di corsa")
                .withFuel(": il tuo obiettivo di oggi è 2.600 kcal, 140 g di proteine e 310 g di carboidrati"))).get(0);
        assertThat(words().getMessage(figures.key(), figures.args().toArray(), Locale.ITALIAN)).endsWith(
                "quello che assumi: il tuo obiettivo di oggi è 2.600 kcal, 140 g di proteine e 310 g di carboidrati.");
        assertThat(words().getMessage("nudge.fuel.figures.full", new Object[] {2600, 140, 310}, Locale.ITALIAN))
                .isEqualTo("2.600 kcal, 140 g di proteine e 310 g di carboidrati");
        assertThat(kinds(quiet(LocalTime.of(9, 0)))).as("senza niente in programma, niente").doesNotContain(Kind.TODAY_PLAN);
    }

    @Test
    @DisplayName("cosa c'è oggi, a parole: la gara con il nome, il test della sua disciplina, un allenamento per le altre")
    @SuppressWarnings("unchecked")
    void whatIsPlannedTodayInWords() {
        CoachNudges nudges = new CoachNudges(mock(CoachNudgeRepository.class), mock(ChatService.class),
                mock(AthleteClock.class), mock(PainFollowUp.class), mock(RacesWaitingForAResult.class),
                mock(HealthSleepService.class), mock(DailyCheckInService.class), mock(NutritionEntryRepository.class),
                mock(PlannedSessionRepository.class), words(), mock(app.myono.repository.UserAccountRepository.class),
                mock(ChatTurnContexts.class));
        app.myono.repository.AthleteEventRepository events = mock(app.myono.repository.AthleteEventRepository.class);
        org.springframework.beans.factory.ObjectProvider<app.myono.repository.AthleteEventRepository> provider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        org.mockito.Mockito.when(provider.getIfAvailable()).thenReturn(events);
        nudges.setEvents(provider);
        org.mockito.Mockito.when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(ATHLETE, THURSDAY, THURSDAY))
                .thenReturn(List.of(new app.myono.model.AthleteEvent(ATHLETE, THURSDAY, app.myono.model.EventKind.TEST,
                        "Test di forza", null, app.myono.model.SportType.STRENGTH)));
        app.myono.model.PlannedSession gym = new app.myono.model.PlannedSession(ATHLETE);
        gym.describe(app.myono.model.SportType.STRENGTH, THURSDAY, null, null, null, null, "Test di forza");
        app.myono.model.PlannedSession run = new app.myono.model.PlannedSession(ATHLETE);
        run.describe(app.myono.model.SportType.RUNNING, THURSDAY, null, null, null, null, "Lento");

        assertThat(nudges.plannedToday(ATHLETE, THURSDAY, List.of(gym, run), Locale.ITALIAN))
                .as("la palestra del test non è un secondo allenamento").isEqualTo("il test di forza e un allenamento di corsa");

        org.mockito.Mockito.when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(ATHLETE, THURSDAY, THURSDAY))
                .thenReturn(List.of(new app.myono.model.AthleteEvent(ATHLETE, THURSDAY, app.myono.model.EventKind.RACE,
                        "Milano 10K", null, app.myono.model.SportType.RUNNING)));
        assertThat(nudges.plannedToday(ATHLETE, THURSDAY, List.of(), Locale.ITALIAN)).isEqualTo("la gara Milano 10K");
        org.mockito.Mockito.when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(ATHLETE, THURSDAY, THURSDAY))
                .thenReturn(List.of());
        assertThat(nudges.plannedToday(ATHLETE, THURSDAY, List.of(), Locale.ITALIAN)).as("niente in programma").isNull();
    }
}

