package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.config.CacheConfig;
import app.hybrx.dto.CatalogExercise;
import app.hybrx.dto.CatalogExercise.Pattern;

/**
 * <b>Le parole dell'atleta diventano id del catalogo, e nient'altro</b> (05/10, il passo B del catalogo,
 * {@code docs/lavoro/CATALOGO-ESERCIZI.md} §6). «Niente stacco da terra», «spalla operata», «mi piace la panca»: il
 * modello le traduce in nomi e schemi, il server tiene solo quello che il catalogo conosce, e la lettura si paga una
 * volta per atleta e per testo.
 */
class TheAthletesWordsBecomeCatalogueIdsTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.hybrx.TestJson.mapper());
    private static final UUID ATHLETE = UUID.randomUUID();

    private static GymWordsReader reader(CoachClient coach, AiBudgetGuard budget) {
        return new GymWordsReader(coach, budget, mock(AiMetrics.class), CATALOG, app.hybrx.TestJson.mapper());
    }

    private static final GymWordsReader PARSER = reader(mock(CoachClient.class), mock(AiBudgetGuard.class));

    @Test
    @DisplayName("un nome, in italiano o in inglese, diventa il suo id; uno che il catalogo non conosce si butta")
    void namesInEitherLanguage() {
        GymWordsReader.Read read = PARSER.parse("""
                {"exclude":["stacco da terra","burpee volante del lunedì"],"prefer":["Barbell bench press"]}""");

        assertThat(read.failed()).isFalse();
        assertThat(read.excluded()).containsExactly("Barbell_Deadlift");
        assertThat(read.preferred()).containsExactly("Barbell_Bench_Press_-_Medium_Grip");
        assertThat(read.avoidOverhead()).isFalse();
    }

    @Test
    @DisplayName("uno schema toglie tutti i suoi esercizi; uno schema inventato niente; la spalla dice sopra la testa")
    void aPatternTakesItsExercises() {
        GymWordsReader.Read read = PARSER.parse("""
                ```json
                {"excludePatterns":["HINGE","JUMPING","hinge"],"avoidOverhead":true,"prefer":["stacco rumeno"]}
                ```""");

        List<String> hinges = CATALOG.all().stream().filter(exercise -> exercise.pattern() == Pattern.HINGE)
                .map(CatalogExercise::id).toList();
        assertThat(hinges).hasSizeGreaterThan(5);
        assertThat(read.excluded()).containsExactlyInAnyOrderElementsOf(hinges);
        assertThat(read.avoidOverhead()).isTrue();
        assertThat(read.preferred()).as("chiesto, ma escluso: l'esclusione vince").isEmpty();
    }

    @Test
    @DisplayName("una risposta che non si legge è un fallimento, non una lettura vuota")
    void anUnreadableReplyFails() {
        assertThat(PARSER.parse("Non posso aiutarti con questo.").errorKey()).isEqualTo("plan.brief.error.wordsUnread");
        assertThat(PARSER.parse("[\"stacco da terra\"]").failed()).isTrue();
        assertThat(PARSER.parse("").failed()).isTrue();
    }

    /**
     * Con il modello spento le regole funzionano: è la lettura delle parole che manca, e la frase lo dice. Diceva «la
     * scrittura delle schede non è attiva», che non è vero (scan del ramo, 05/10).
     */
    @Test
    @DisplayName("senza modello la frase dice che sono le parole a non potersi leggere")
    void withoutTheModelTheWordsAreWhatIsMissing() {
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(java.util.Optional.empty());

        assertThat(reader(coach, mock(AiBudgetGuard.class)).read(ATHLETE,
                new GymWordsReader.Words(null, "Spalla destra operata", List.of())).errorKey())
                .isEqualTo("plan.brief.error.wordsNeedTheModel");
    }

    @Test
    @DisplayName("senza parole nessuna chiamata")
    void noWordsNoCall() {
        CoachClient coach = mock(CoachClient.class);
        AiBudgetGuard budget = mock(AiBudgetGuard.class);

        GymWordsReader.Read read = reader(coach, budget).read(ATHLETE,
                new GymWordsReader.Words("  ", null, List.of()));

        assertThat(read.excluded()).isEmpty();
        verify(coach, never()).withoutTools();
        verify(budget, never()).reserve(any(), any());
    }

    // ---------- una volta per atleta e per testo ----------

    static final CoachClient COACH = mock(CoachClient.class);
    static final AiBudgetGuard BUDGET = mock(AiBudgetGuard.class);

    @Configuration
    @EnableCaching
    @Import(CacheConfig.class)
    static class Words {
        @Bean
        GymWordsReader gymWordsReader() {
            return reader(COACH, BUDGET);
        }
    }

    /**
     * Con la cache vera, quella della configurazione, e il servizio dietro al suo proxy: la stessa domanda non paga due
     * volte, una parola cambiata sì, e un fallimento non si tiene - la prossima proposta riprova.
     */
    @Test
    @DisplayName("le stesse parole si leggono una volta; altre parole, o un fallimento, si rileggono")
    void theReadingIsPaidOnce() {
        reset(COACH, BUDGET);
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(BUDGET.tryAcquireCallSlot(any())).thenReturn(true);
        when(BUDGET.reserve(any(), any())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        when(client.prompt().options(any()).system(anyString()).user(anyString()).call().chatResponse())
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(
                        "{\"exclude\":[\"stacco da terra\"]}")))));
        GymWordsReader.Words knee = new GymWordsReader.Words(null, "Ginocchio destro operato", List.of());
        GymWordsReader.Words back = new GymWordsReader.Words("niente stacco da terra", null, List.of());

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Words.class)) {
            GymWordsReader words = context.getBean(GymWordsReader.class);

            when(COACH.withoutTools()).thenReturn(Optional.empty());
            assertThat(words.read(ATHLETE, knee).failed()).as("nessun modello").isTrue();

            when(COACH.withoutTools()).thenReturn(Optional.of(client));
            assertThat(words.read(ATHLETE, knee).excluded()).containsExactly("Barbell_Deadlift");
            assertThat(words.read(ATHLETE, knee).excluded()).containsExactly("Barbell_Deadlift");
            verify(BUDGET, times(1)).reserve(eq(ATHLETE), eq("gym-words"));

            words.read(ATHLETE, back);
            words.read(UUID.randomUUID(), knee);
            verify(BUDGET, times(3)).reserve(any(), eq("gym-words"));
        }
    }

    /**
     * Le parole sulla forma della seduta diventano schemi e un numero (Luca, 14/10: «spalle ogni giorno con alzate
     * laterali con e senza cavo, addome a ogni seduta, sempre un esercizio di bicipiti e uno di tricipiti, 10 esercizi per
     * scheda almeno», e la proposta non aveva né spalle né braccia). Uno schema escluso non si chiede, e un numero fuori
     * misura si ferma al tetto.
     */
    @Test
    @DisplayName("ogni seduta, gli schemi voluti e quanti esercizi: dalle parole, e escludere vince")
    void theShapeOfTheSession() {
        GymWordsReader.Read read = PARSER.parse("""
                {"exclude":["plank","dead bug"],"excludePatterns":["POWER"],"prefer":["alzate laterali","alzate laterali ai cavi"],
                 "everySession":["SHOULDER_ISOLATION","CORE","BICEPS","TRICEPS","POWER","NOT_A_PATTERN"],
                 "favourPatterns":["SINGLE_LEG","POWER"],"minExercises":10}""");

        assertThat(read.failed()).isFalse();
        assertThat(read.wishes().everySession()).containsExactlyInAnyOrder(Pattern.SHOULDER_ISOLATION, Pattern.CORE,
                Pattern.BICEPS, Pattern.TRICEPS);
        assertThat(read.wishes().favoured()).containsExactly(Pattern.SINGLE_LEG);
        assertThat(read.wishes().minExercises()).isEqualTo(10);
        assertThat(read.preferred()).contains("Side_Lateral_Raise", "Cable_Seated_Lateral_Raise");
        assertThat(PARSER.parse("{\"minExercises\":100}").wishes().minExercises()).as("al tetto")
                .isEqualTo(app.hybrx.dto.GymWishes.MOST_EXERCISES);
        assertThat(PARSER.parse("{\"exclude\":[]}").wishes().isEmpty()).as("niente chiesto").isTrue();
        assertThat(GymWordsReader.instructions()).as("letto come lo leggerebbe un personal trainer")
                .contains("common knowledge in").contains("\"everySession\"").contains("\"minExercises\"");
    }
}
