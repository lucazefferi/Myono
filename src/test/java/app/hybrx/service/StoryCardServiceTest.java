package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.hybrx.dto.HistoryRow;
import app.hybrx.dto.StoryCard;
import app.hybrx.dto.StoryFacts;
import app.hybrx.exception.NotFoundException;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.StoryFactsRepository;

/**
 * La cartolina dice quello che l'allenamento sa di sé, e nient'altro.
 *
 * <p>La cartolina finisce nella storia di qualcun altro, quindi due cose devono essere vere e
 * nessuna delle due si vede guardando il codice.
 *
 * <p><b>Le cifre sono scritte qui e non nel browser.</b> La tela viene dipinta da uno script, e uno
 * script che divide, arrotonda o converte è un secondo posto dove un passo può venire diverso da
 * quello scritto sulla pagina dell'allenamento. Questa applicazione l'ha già pagato una volta: una
 * durata trascorsa divisa per una distanza disse a un atleta di aver corso a 5:11 quando aveva
 * corso a 4:49.
 *
 * <p><b>Due colonne o tre, mai un trattino.</b> Una camminata senza passo misurato, o una seduta
 * finita prima che esistesse la stima delle calorie, ha una colonna in meno. Un "—" grande settanta
 * pixel su una foto che sta per essere pubblicata è peggio di una colonna che non c'è.
 *
 * <p>Il fascio dei messaggi è quello vero e non un finto: metà del valore di questa classe è che le
 * chiavi esistano davvero in tutte e due le lingue, e un {@code StaticMessageSource} direbbe di sì
 * a qualunque nome le si scriva dentro.
 */
class StoryCardServiceTest {

    private static final UUID ATLETA = UUID.randomUUID();
    private static final UUID ALLENAMENTO = UUID.randomUUID();

    private StoryFactsRepository facts;
    private ActivityQueryRepository activities;
    private StoryCardService service;

    @BeforeEach
    void setUp() {
        facts = mock(StoryFactsRepository.class);
        activities = mock(ActivityQueryRepository.class);
        when(activities.personalBests(any())).thenReturn(Map.of());
        service = new StoryCardService(facts, activities, bundle());
    }

    private static MessageSource bundle() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("classpath:messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private void corsa(StoryFacts found) {
        when(facts.activity(ALLENAMENTO, ATLETA)).thenReturn(Optional.of(found));
    }

    private StoryCard cartolina(HistoryRow.Kind kind) {
        return service.card(kind, ALLENAMENTO, ATLETA, Locale.ITALIAN);
    }

    @Test
    @DisplayName("una corsa: distanza, tempo, passo, e sotto la frequenza")
    void aRunShowsDistanceTimeAndPace() {
        corsa(new StoryFacts(false, 10000.0, 2903, 290.0, 163, 712, null));

        StoryCard card = cartolina(HistoryRow.Kind.ACTIVITY);

        assertThat(card.stats()).extracting(StoryCard.Stat::label)
                .containsExactly("Distanza", "Tempo", "Passo medio");
        assertThat(card.stats()).extracting(StoryCard.Stat::value)
                .containsExactly("10,0 km", "48:23", "4:50/km");
        assertThat(card.heartRate()).isEqualTo("163 bpm");
    }

    /**
     * <b>Il passo è quello misurato.</b> 10 km in 48:23 fanno 4:50 al chilometro, e qui il passo
     * misurato è 4:45: la cartolina scrive il secondo. Non è un caso di prova costruito ad arte —
     * è la differenza fra tempo trascorso e tempo in movimento, che è esattamente ciò che una
     * divisione perderebbe.
     */
    @Test
    @DisplayName("il passo non si ricava dividendo: e' quello misurato")
    void thePaceIsTheMeasuredOne() {
        corsa(new StoryFacts(false, 10000.0, 2903, 285.0, null, null, null));

        assertThat(cartolina(HistoryRow.Kind.ACTIVITY).stats())
                .extracting(StoryCard.Stat::value)
                .contains("4:45/km")
                .doesNotContain("4:50/km");
    }

    @Test
    @DisplayName("una camminata senza passo misurato ha due colonne, non un trattino")
    void aWalkWithoutAPaceHasTwoColumns() {
        corsa(new StoryFacts(false, 4200.0, 3120, null, null, null, null));

        StoryCard card = cartolina(HistoryRow.Kind.ACTIVITY);

        assertThat(card.stats()).extracting(StoryCard.Stat::label)
                .containsExactly("Distanza", "Tempo");
        assertThat(card.stats()).extracting(StoryCard.Stat::value)
                .allSatisfy(value -> assertThat(value).doesNotContain("-").doesNotContain("—"));
        assertThat(card.heartRate()).isNull();
    }

    @Test
    @DisplayName("una seduta di palestra: tempo, serie, calorie")
    void aGymSessionShowsTimeSetsAndCalories() {
        when(facts.gymSession(ALLENAMENTO, ATLETA))
                .thenReturn(Optional.of(new StoryFacts(true, null, 4360, null, null, 412, 24)));

        StoryCard card = cartolina(HistoryRow.Kind.GYM);

        assertThat(card.stats()).extracting(StoryCard.Stat::label)
                .containsExactly("Tempo", "Serie", "Calorie");
        assertThat(card.stats()).extracting(StoryCard.Stat::value)
                .containsExactly("1:12:40", "24", "412 kcal");
    }

    /**
     * <b>La pastiglia è un fatto sul conto intero</b>, non sulla riga: essere il più veloce su una
     * distanza classica non è qualcosa che un allenamento possa sapere da solo. Una sola
     * interrogazione sul conto, la stessa che mette la coppa nello storico.
     */
    @Test
    @DisplayName("il record accende la pastiglia, e solo per chi ce l'ha")
    void thePersonalBestLightsTheBadge() {
        corsa(new StoryFacts(false, 10000.0, 2903, 290.0, 163, null, null));
        assertThat(cartolina(HistoryRow.Kind.ACTIVITY).personalBest()).isFalse();

        when(activities.personalBests(ATLETA)).thenReturn(Map.of(ALLENAMENTO, "10k"));
        assertThat(cartolina(HistoryRow.Kind.ACTIVITY).personalBest()).isTrue();
    }

    /**
     * La virgola segue la lingua dell'atleta, come la stessa cifra fa nello storico: una cartolina
     * che la scrive al contrario sembra di qualcun altro.
     */
    @Test
    @DisplayName("10,0 km in italiano, 10.0 km in inglese")
    void theSeparatorFollowsTheLanguage() {
        corsa(new StoryFacts(false, 10000.0, 2903, 290.0, null, null, null));

        assertThat(service.card(HistoryRow.Kind.ACTIVITY, ALLENAMENTO, ATLETA, Locale.ENGLISH)
                .stats()).extracting(StoryCard.Stat::value).first().isEqualTo("10.0 km");
        assertThat(service.card(HistoryRow.Kind.ACTIVITY, ALLENAMENTO, ATLETA, Locale.ITALIAN)
                .stats()).extracting(StoryCard.Stat::label).first().isEqualTo("Distanza");
    }

    /**
     * <b>L'allenamento di un altro non esiste.</b> Le due interrogazioni filtrano sull'atleta, quindi
     * un id cambiato nella barra degli indirizzi non trova niente — e "niente" è la stessa risposta
     * che darebbe un id inventato, che è il punto: nessuna delle due conferma che l'altra esista.
     */
    @Test
    @DisplayName("quello di un altro atleta non c'e', ed e' la stessa risposta di uno inesistente")
    void somebodyElsesWorkoutIsSimplyNotThere() {
        when(facts.activity(any(), any())).thenReturn(Optional.empty());
        when(facts.gymSession(any(), any())).thenReturn(Optional.empty());

        for (HistoryRow.Kind kind : List.of(HistoryRow.Kind.ACTIVITY, HistoryRow.Kind.GYM)) {
            assertThatThrownBy(() -> cartolina(kind)).isInstanceOf(NotFoundException.class);
        }
    }
}
