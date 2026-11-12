package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.context.support.ResourceBundleMessageSource;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.AthleteIntake;
import app.myono.dto.CatalogExercise;
import app.myono.dto.GymBrief;
import app.myono.dto.GymNeeds;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.model.GymExperience;
import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.GymSplit;
import app.myono.model.SportType;
import app.myono.model.SupportedLanguage;

/**
 * <b>La scheda del builder si scrive dal catalogo</b> (05/10, lotto 3, {@code docs/lavoro/CATALOGO-ESERCIZI.md} §6):
 * Java fa la struttura e i candidati, il modello sceglie fra quattro e dice perché, il server non crede alla scelta, e
 * senza modello la scheda c'è lo stesso. Il servizio vero, con il catalogo vero e i messaggi veri; il modello è finto.
 */
class AGymCardIsWrittenFromTheCatalogueTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final GymCandidates CANDIDATES = new GymCandidates(CATALOG);

    /** La settimana con il primo candidato di ogni spazio: il ripiego senza modello. */
    private static List<GymCandidates.ChosenCard> first(GymNeeds needs) {
        return CANDIDATES.week(needs).stream().map(card -> GymCandidates.pick(card, List.of())).toList();
    }

    private final CoachClient coach = mock(CoachClient.class);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final UserService users = mock(UserService.class);
    private final HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final CoachTopicPolicy topicPolicy = mock(CoachTopicPolicy.class);
    private final SecondCheck secondCheck = mock(SecondCheck.class);
    private final GymWordsReader words = mock(GymWordsReader.class);
    private final GymPlanFromCatalog writer = new GymPlanFromCatalog(coach, budget, mock(AiMetrics.class), language,
            users, history, app.myono.TestJson.mapper(), clock, topicPolicy, secondCheck, mock(AthletePortrait.class),
            CANDIDATES, words, messages());

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private static final GymBrief BRIEF = new GymBrief(List.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), false,
            GymSplit.COACH_DECIDES, 60, GymFocus.HYPERTROPHY, GymExperience.UNDER_TWO_YEARS, GymPlace.FULL_GYM, null);

    private static final GymNeeds NEEDS = new GymNeeds(BRIEF.days(), false, BRIEF.split(), BRIEF.minutes(),
            BRIEF.focus(), BRIEF.experience(), BRIEF.place(), Map.of(SportType.RUNNING, 3), null, false, Set.of(),
            false, false, Set.of(), false, Set.of(), Set.of());

    @BeforeEach
    void anAthleteWithNothingToRead() {
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        when(language.instructionFor(any(SupportedLanguage.class))).thenReturn("");
        when(users.getIntake(ATHLETE)).thenReturn(AthleteIntake.empty());
        when(history.openInjuries(ATHLETE)).thenReturn(List.of());
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 10, 5));
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(topicPolicy.passes(anyString(), anyString())).thenReturn(true);
        when(secondCheck.passes(any(), anyString(), anyString())).thenReturn(true);
    }

    private ChatClient answering(String reply) {
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), any())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        when(client.prompt().options(any()).system(anyString()).user(anyString()).call().chatResponse())
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(reply)))));
        return client;
    }

    /**
     * Il passo F: senza modello la settimana è il primo candidato di ogni spazio, con un nome e un perché fissi, e la
     * pagina lo dice. Gli esercizi sono quelli del catalogo, con il loro id, come si eseguono nella lingua dell'atleta, e
     * nessun carico.
     */
    @Test
    @DisplayName("senza modello: le schede ci sono, dal catalogo, con il nome e il perché fissi e la riga che lo dice")
    void withoutTheModelTheCardsAreStillThere() {
        when(coach.withoutTools()).thenReturn(Optional.empty());

        GymPlanWriter.Draft draft = writer.draft(ATHLETE, BRIEF, NEEDS, List.of());

        assertThat(draft.failed()).isFalse();
        assertThat(draft.noticeKey()).isEqualTo(GymPlanFromCatalog.FIXED_NOTICE);
        assertThat(draft.days()).extracting(GymPlanWriter.Day::name).containsExactly("Total body A", "Total body B");
        List<GymCandidates.ChosenCard> first = first(NEEDS);
        for (int card = 0; card < 2; card++) {
            GymPlanWriter.Day day = draft.days().get(card);
            List<ScannedExercise> exercises = day.exercises();
            assertThat(exercises).extracting(ScannedExercise::catalogId)
                    .containsExactlyElementsOf(first.get(card).exercises().stream()
                            .map(chosen -> chosen.exercise().id()).toList());
            for (int index = 0; index < exercises.size(); index++) {
                ScannedExercise exercise = exercises.get(index);
                GymCandidates.Chosen chosen = first.get(card).exercises().get(index);
                CatalogExercise known = CATALOG.find(exercise.catalogId()).orElseThrow();
                assertThat(exercise.name()).isEqualTo(known.nameIt());
                assertThat(exercise.notes()).isEqualTo(known.cueIt());
                assertThat(exercise.sets()).hasSize(chosen.sets()).allSatisfy(set -> {
                    assertThat(set.weightKg()).as("il peso lo sceglie l'atleta").isNull();
                    assertThat(set.reps()).isEqualTo(chosen.reps());
                    assertThat(set.restSeconds()).isEqualTo((short) chosen.restSeconds());
                });
            }
            assertThat(day.summary()).startsWith("Tutto il corpo in una seduta")
                    .contains("Prima di cominciare: 8 minuti").contains(exercises.get(0).name());
        }
        verify(budget, never()).reserve(any(), any());
    }

    /**
     * Con quattro giorni il ripiego scriveva «Parte alta», «Parte bassa», «Parte alta», «Parte bassa»: quattro schede
     * nella libreria, due nomi. Trovato dallo scan del ramo (05/10).
     */
    @Test
    @DisplayName("senza modello e con quattro giorni: quattro nomi diversi")
    void fourCardsHaveFourNames() {
        when(coach.withoutTools()).thenReturn(Optional.empty());
        GymBrief four = new GymBrief(List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY), false, GymSplit.COACH_DECIDES, 60, GymFocus.HYPERTROPHY,
                GymExperience.UNDER_TWO_YEARS, GymPlace.FULL_GYM, null);
        GymNeeds needs = new GymNeeds(four.days(), false, four.split(), four.minutes(), four.focus(),
                four.experience(), four.place(), Map.of(), null, false, Set.of(), false, false, Set.of(), false,
                Set.of(), Set.of());

        List<String> names = writer.draft(ATHLETE, four, needs, List.of()).days().stream()
                .map(GymPlanWriter.Day::name).toList();

        assertThat(names).hasSize(4).doesNotHaveDuplicates();
        assertThat(names.get(0)).as("il primo resta com'è").doesNotEndWith(" 2");
    }

    /**
     * Il passo E: il modello sceglie fra i candidati, e il server tiene la scelta solo se è fra quelli dello spazio. Il
     * nome e il perché sono del modello; la riga del ripiego non c'è.
     */
    /**
     * Luca, 10/10: <i>«categorizzare ogni esercizio con i gruppi muscolari coinvolti [...] così il modello non deve
     * capirlo da sé»</i>. Il modello sceglie fra quattro candidati: accanto a ognuno, i suoi muscoli principali, scritti
     * nel catalogo. Solo i principali: i secondari allungherebbero ogni riga, e la scelta non li chiede.
     */
    @Test
    @DisplayName("ogni candidato arriva al modello con i suoi muscoli principali")
    void everyCandidateCarriesItsMainMuscles() {
        List<GymCandidates.CardCandidates> week = CANDIDATES.week(NEEDS);
        String block = GymPlanFromCatalog.weekBlock(week, SupportedLanguage.ITALIAN);

        for (GymCandidates.CardCandidates card : week) {
            for (GymCandidates.SlotCandidates slot : card.slots()) {
                for (CatalogExercise exercise : slot.candidates()) {
                    String muscles = exercise.primaryMuscles().stream()
                            .map(muscle -> muscle.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '))
                            .collect(java.util.stream.Collectors.joining(", "));
                    assertThat(block).contains(exercise.id() + " (" + exercise.nameIt() + "; " + muscles + ")");
                }
            }
        }
        assertThat(block).as("i secondari dello squat non ci sono")
                .doesNotContain("calves, glutes, hamstrings, lower back");
    }

    @Test
    @DisplayName("la scelta del modello vale fra i candidati dello spazio, e un id inventato prende il primo")
    void theModelChoosesAmongTheCandidates() {
        List<GymCandidates.CardCandidates> week = CANDIDATES.week(NEEDS);
        String second = week.get(0).slots().get(0).candidates().get(1).id();
        String first = week.get(0).slots().get(1).candidates().get(0).id();
        answering("""
                {"cards":[{"name":"Gambe e spinta","summary":"Per chi corre: forza prima, poi supporto.",
                  "picks":["%s","Inventato_Dal_Modello"]},
                  {"name":"Tirata","summary":"La schiena."}]}""".formatted(second));

        GymPlanWriter.Draft draft = writer.draft(ATHLETE, BRIEF, NEEDS, List.of());

        assertThat(draft.noticeKey()).isNull();
        GymPlanWriter.Day day = draft.days().get(0);
        assertThat(day.name()).isEqualTo("Gambe e spinta");
        assertThat(day.summary()).startsWith("Per chi corre: forza prima, poi supporto.").contains("Prima di cominciare");
        assertThat(day.exercises().get(0).catalogId()).as("scelto fra i quattro").isEqualTo(second);
        assertThat(day.exercises().get(1).catalogId()).as("inventato: il primo").isEqualTo(first);
        assertThat(draft.days().get(1).exercises()).extracting(ScannedExercise::catalogId)
                .as("una scheda senza scelte: i primi candidati")
                .containsExactlyElementsOf(first(NEEDS).get(1).exercises().stream()
                        .map(chosen -> chosen.exercise().id()).toList());
        verify(budget).reserve(ATHLETE, "gym-plan");
    }

    /** Una risposta trattenuta dai controlli non si mostra: la scheda è quella del ripiego, e lo dice. */
    @Test
    @DisplayName("una risposta trattenuta dai controlli: il ripiego, con la riga")
    void aWithheldAnswerFallsBack() {
        answering("""
                {"cards":[{"name":"Spinta","summary":"Prendi un Oki prima.","picks":[]}]}""");
        when(topicPolicy.passes(anyString(), anyString())).thenReturn(false);

        GymPlanWriter.Draft draft = writer.draft(ATHLETE, BRIEF, NEEDS, List.of());

        assertThat(draft.noticeKey()).isEqualTo(GymPlanFromCatalog.FIXED_NOTICE);
        assertThat(draft.days()).extracting(GymPlanWriter.Day::summary).noneMatch(why -> why.contains("Oki"));
    }

    /**
     * Il passo B: con delle limitazioni, una lettura fallita ferma la proposta - una scheda che ignora una spalla
     * operata è peggio di nessuna - e il modello della scelta non si chiama.
     */
    @Test
    @DisplayName("le limitazioni non si leggono: nessuna proposta, e nessuna seconda chiamata")
    void unreadLimitationsStopTheProposal() {
        when(users.getIntake(ATHLETE)).thenReturn(new AthleteIntake(null, "Spalla destra operata", null, false));
        when(words.read(eq(ATHLETE), any())).thenReturn(GymWordsReader.Read.problem("plan.brief.error.wordsUnread"));

        GymPlanWriter.Draft draft = writer.draft(ATHLETE, BRIEF, NEEDS, List.of());

        assertThat(draft.errorKey()).isEqualTo("plan.brief.error.wordsUnread");
        verify(coach, never()).withoutTools();
    }

    /** Quello che le parole escludono non arriva sulla scheda, e niente sopra la testa per la spalla. */
    @Test
    @DisplayName("quello che le parole escludono non c'è, e la spalla non va sopra la testa")
    void theWordsShapeTheCards() {
        when(users.getIntake(ATHLETE)).thenReturn(new AthleteIntake(null, "Spalla destra operata", null, false));
        String squat = first(NEEDS).get(0).exercises().get(0).exercise().id();
        when(words.read(eq(ATHLETE), any())).thenReturn(new GymWordsReader.Read(Set.of(squat), true, Set.of(), app.myono.dto.GymWishes.NONE, null));
        when(coach.withoutTools()).thenReturn(Optional.empty());

        GymPlanWriter.Draft draft = writer.draft(ATHLETE, BRIEF, NEEDS, List.of());

        List<String> ids = draft.days().stream().flatMap(day -> day.exercises().stream())
                .map(ScannedExercise::catalogId).toList();
        assertThat(ids).doesNotContain(squat).noneMatch(GymCandidates.OVERHEAD::contains);
        assertThat(ids).allSatisfy(id -> assertThat(CATALOG.find(id).orElseThrow().pattern())
                .isNotIn(CatalogExercise.Pattern.VERTICAL_PUSH, CatalogExercise.Pattern.VERTICAL_PULL));
    }

    @Test
    @DisplayName("una risposta che non si legge non è una scelta")
    void anUnreadableReplyIsNoChoice() {
        assertThat(writer.parse("Ecco la tua scheda!", 2)).isEmpty();
        assertThat(writer.parse("{\"cards\":[{\"name\":\"A\"},{\"name\":\"B\"},{\"name\":\"C\"}]}", 2))
                .as("al più quante le schede").hasSize(2);
    }
}
