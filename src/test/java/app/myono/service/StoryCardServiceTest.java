package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.dto.StoryCard;
import app.myono.dto.StoryFacts;
import app.myono.exception.NotFoundException;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.StoryFactsRepository;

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
    private MuscleWork muscles;

    @BeforeEach
    void setUp() {
        facts = mock(StoryFactsRepository.class);
        activities = mock(ActivityQueryRepository.class);
        when(activities.personalBests(any())).thenReturn(Map.of());
        muscles = mock(MuscleWork.class);
        when(muscles.ofActivity(any(), any())).thenReturn(Optional.empty());
        service = new StoryCardService(facts, activities, bundle(), muscles);
    }

    private static MessageSource bundle() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("classpath:messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private void allenamento(StoryFacts found) {
        when(facts.find(ALLENAMENTO, ATLETA)).thenReturn(Optional.of(found));
    }

    private StoryCard cartolina() {
        return service.card(ALLENAMENTO, ATLETA, Locale.ITALIAN);
    }

    @Test
    @DisplayName("una corsa: distanza, tempo, passo, e niente frequenza")
    void aRunShowsDistanceTimeAndPace() {
        allenamento(new StoryFacts(ALLENAMENTO, false, 10000.0, 2903, 290.0, 712, null, null, null));

        StoryCard card = cartolina();

        assertThat(card.stats()).extracting(StoryCard.Stat::label)
                .containsExactly("Distanza", "Tempo", "Passo medio");
        assertThat(card.stats()).extracting(StoryCard.Stat::value)
                .containsExactly("10,00 km", "48:23", "4:50/km");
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
        allenamento(new StoryFacts(ALLENAMENTO, false, 10000.0, 2903, 285.0, null, null, null, null));

        assertThat(cartolina().stats())
                .extracting(StoryCard.Stat::value)
                .contains("4:45/km")
                .doesNotContain("4:50/km");
    }

    @Test
    @DisplayName("una camminata senza passo misurato ha due colonne, non un trattino")
    void aWalkWithoutAPaceHasTwoColumns() {
        allenamento(new StoryFacts(ALLENAMENTO, false, 4200.0, 3120, null, null, null, null, null));

        StoryCard card = cartolina();

        assertThat(card.stats()).extracting(StoryCard.Stat::label)
                .containsExactly("Distanza", "Tempo");
        assertThat(card.stats()).extracting(StoryCard.Stat::value)
                .allSatisfy(value -> assertThat(value).doesNotContain("-").doesNotContain("—"));
    }

    /**
     * <b>Le calorie entrano dove manca una colonna</b> (15/11, Luca, sulle attività scritte a mano: <i>«devono anche
     * mostrare le calorie consumate [...] Idem la card condivisibile»</i>). Un «Motocross» o una palestra scritti a mano non
     * hanno distanza né passo, e la cartolina diceva solo il tempo; ora tempo e calorie. Le colonne restano al più tre:
     * una corsa con distanza, tempo e passo è piena, e le calorie non spingono fuori il passo. Zero non è una colonna, e
     * senza peso nel profilo le calorie non ci sono.
     */
    @Test
    @DisplayName("senza distanza o senza passo le calorie prendono il posto vuoto; una corsa piena resta di tre")
    void theCaloriesTakeAColumnThatIsFree() {
        allenamento(new StoryFacts(ALLENAMENTO, false, null, 5400, null, 812, null, null, null));
        StoryCard card = cartolina();
        assertThat(card.stats()).extracting(StoryCard.Stat::label).containsExactly("Tempo", "Calorie");
        assertThat(card.stats()).extracting(StoryCard.Stat::value).containsExactly("1:30:00", "812 kcal");

        allenamento(new StoryFacts(ALLENAMENTO, false, 4200.0, 3120, null, 260, null, null, null));
        assertThat(cartolina().stats()).extracting(StoryCard.Stat::label)
                .as("una camminata senza passo misurato").containsExactly("Distanza", "Tempo", "Calorie");

        allenamento(new StoryFacts(ALLENAMENTO, false, 10000.0, 2903, 290.0, 712, null, null, null));
        assertThat(cartolina().stats()).extracting(StoryCard.Stat::label)
                .containsExactly("Distanza", "Tempo", "Passo medio");

        allenamento(new StoryFacts(ALLENAMENTO, false, null, 5400, null, 0, null, null, null));
        assertThat(cartolina().stats()).extracting(StoryCard.Stat::label)
                .as("«0 kcal» su una foto direbbe una cosa falsa").containsExactly("Tempo");
        allenamento(new StoryFacts(ALLENAMENTO, false, null, 5400, null, null, null, null, null));
        assertThat(cartolina().stats()).extracting(StoryCard.Stat::label)
                .as("senza peso nel profilo: niente calorie, e niente trattino").containsExactly("Tempo");
    }

    /** 23/12, Luca, with 11.539 kg on the page of a workout and 8.149 on its story: «Conta il volume più alto sempre». */
    @Test
    @DisplayName("the story of a gym workout says the volume of its muscle map, not the sum of the written loads")
    void theStorySaysTheMapsVolume() {
        allenamento(new StoryFacts(ALLENAMENTO, true, null, 4360, null, 412, 24, 7, 8149));
        when(muscles.ofActivity(ATLETA, ALLENAMENTO))
                .thenReturn(Optional.of(new app.myono.dto.MuscleMap(false, 11539, java.util.List.of())));

        assertThat(cartolina().stats()).extracting(StoryCard.Stat::value).contains("11.539 kg").doesNotContain("8.149 kg");
    }

    /**
     * <b>Il volume prende il posto delle calorie.</b> Le colonne sono al massimo tre, quindi è
     * una che cede: le calorie di una seduta sono una stima da durata e peso corporeo — lo stesso
     * numero per un'ora leggera e per un'ora pesante — mentre il volume è misurato serie per
     * serie, ed è il numero che un palestrato posta.
     */
    @Test
    @DisplayName("una seduta di palestra: tempo, serie, volume")
    void aGymSessionShowsTimeSetsAndVolume() {
        allenamento(new StoryFacts(ALLENAMENTO, true, null, 4360, null, 412, 24, 7, 7082));

        StoryCard card = cartolina();

        assertThat(card.stats()).extracting(StoryCard.Stat::label)
                .containsExactly("Tempo", "Serie", "Volume");
        assertThat(card.stats()).extracting(StoryCard.Stat::value)
                .as("il separatore segue la lingua, come i chilometri")
                .containsExactly("1:12:40", "24", "7.082 kg");
    }

    /**
     * <b>A corpo libero non c'è un volume</b>, e zero non è una colonna: lì tornano le
     * calorie, che sono l'unica cosa che quella seduta sa dire oltre al tempo e alle serie. Una
     * cartolina con «0 kg» sopra direbbe una cosa falsa a chi la guarda.
     */
    @Test
    @DisplayName("senza chili sollevati tornano le calorie")
    void bodyweightFallsBackToCalories() {
        allenamento(new StoryFacts(ALLENAMENTO, true, null, 4360, null, 412, 24, 7, 0));

        assertThat(cartolina().stats()).extracting(StoryCard.Stat::label)
                .containsExactly("Tempo", "Serie", "Calorie");
    }

    /**
     * The Racing card (22/12, Luca: «Racing, al posto della carta App», «Anche le corsa e altri sport»): the figure that counts
     * comes first and is the big one - the distance, the volume of a gym workout, the time when there is neither - and at most
     * three follow. A figure the workout does not have is not on the card.
     */
    @Test
    @DisplayName("la carta Racing: prima il numero che conta, poi al più tre, per ogni sport")
    void theRacingCardLeadsWithTheFigureThatCounts() {
        allenamento(new StoryFacts(ALLENAMENTO, false, 10020.0, 2903, 290.0, 712, null, null, null));
        assertThat(cartolina().racing()).extracting(StoryCard.Stat::label)
                .containsExactly("Distanza", "Tempo", "Passo medio", "Calorie");
        assertThat(cartolina().racing()).extracting(StoryCard.Stat::value)
                .containsExactly("10,02 km", "48:23", "4:50/km", "712 kcal");

        allenamento(new StoryFacts(ALLENAMENTO, true, null, 4360, null, 412, 24, 7, 7082));
        assertThat(cartolina().racing()).extracting(StoryCard.Stat::label)
                .containsExactly("Volume", "Tempo", "Esercizi", "Calorie");
        assertThat(cartolina().racing()).extracting(StoryCard.Stat::value)
                .containsExactly("7.082 kg", "1:12:40", "7", "412 kcal");

        allenamento(new StoryFacts(ALLENAMENTO, false, null, 5400, null, 812, null, null, null));
        assertThat(cartolina().racing()).as("un Motocross scritto a mano: il tempo è il numero grande")
                .extracting(StoryCard.Stat::value).containsExactly("1:30:00", "812 kcal");

        allenamento(new StoryFacts(ALLENAMENTO, true, null, 4360, null, null, 24, 7, 0));
        assertThat(cartolina().racing()).as("a corpo libero niente «0 kg»")
                .extracting(StoryCard.Stat::value).containsExactly("1:12:40", "7");
    }

    /**
     * <b>La coppa è un fatto sul conto intero</b>, non sulla riga: essere il più veloce su una
     * distanza classica non è qualcosa che un allenamento possa sapere da solo. Una sola
     * interrogazione sul conto, la stessa che mette la coppa nello storico.
     */
    @Test
    @DisplayName("il record accende la coppa, e solo per chi ce l'ha")
    void thePersonalBestLightsTheBadge() {
        allenamento(new StoryFacts(ALLENAMENTO, false, 10000.0, 2903, 290.0, null, null, null, null));
        assertThat(cartolina().personalBest()).isFalse();

        when(activities.personalBests(ATLETA)).thenReturn(Map.of(ALLENAMENTO, "10k"));
        assertThat(cartolina().personalBest()).isTrue();
    }

    /**
     * Una corsa dal vivo (10/10) arriva dallo storico con l'id della seduta, e il record e' dell'allenamento che la seduta
     * ha scritto: la coppa si cerca su quello. Prima un 10 km da record corso col telefono non l'aveva mai.
     */
    @Test
    @DisplayName("dallo storico con l'id della seduta, la coppa si cerca sull'allenamento")
    void theBadgeIsLookedUpOnTheWorkoutNotTheSession() {
        UUID seduta = UUID.randomUUID();
        when(facts.find(seduta, ATLETA)).thenReturn(Optional.of(
                new StoryFacts(ALLENAMENTO, false, 10000.0, 2903, 290.0, null, null, null, null)));
        when(activities.personalBests(ATLETA)).thenReturn(Map.of(ALLENAMENTO, "10k"));

        assertThat(service.card(seduta, ATLETA, Locale.ITALIAN).personalBest()).isTrue();
    }

    /**
     * La virgola segue la lingua dell'atleta, come la stessa cifra fa nello storico: una cartolina
     * che la scrive al contrario sembra di qualcun altro.
     */
    @Test
    @DisplayName("10,00 km in italiano, 10.00 km in inglese: due decimali in ogni carta della cartolina (31/12)")
    void theSeparatorFollowsTheLanguage() {
        allenamento(new StoryFacts(ALLENAMENTO, false, 10000.0, 2903, 290.0, null, null, null, null));

        assertThat(service.card(ALLENAMENTO, ATLETA, Locale.ENGLISH)
                .stats()).extracting(StoryCard.Stat::value).first().isEqualTo("10.00 km");
        assertThat(service.card(ALLENAMENTO, ATLETA, Locale.ITALIAN)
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
        when(facts.find(any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(this::cartolina).isInstanceOf(NotFoundException.class);
    }
}
