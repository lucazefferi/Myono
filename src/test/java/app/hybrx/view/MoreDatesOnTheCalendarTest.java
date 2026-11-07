package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le date segnate sulla home sono tutte raggiungibili, non solo la prima (sotto la striscia della
 * settimana; per qualche ora del 26/09 in «Oggi», poi di nuovo qui).
 *
 * <p><b>Chiesto così:</b> <i>"+ altre X in caso ci siano più eventi o gare programmati; cliccando il
 * + apre tutti gli eventi fissati uno sopra l'altro con lo stesso formato di quello in
 * homepage."</i> Chi ha una gara fra tre settimane e un test fra cinque non aveva modo di saperlo
 * senza aprire il calendario del mese — cioè proprio nel caso in cui il promemoria serve di più.
 */
class MoreDatesOnTheCalendarTest {

    private static final Locale IT = Locale.of("it");
    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 14);

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutMarkupComments(String template) {
        return template.replaceAll("(?s)<!--.*?-->", "");
    }

    private static AthleteEventView on(LocalDate day) {
        return AthleteEventView.of(
                new AthleteEvent(UUID.randomUUID(), day, EventKind.RACE, "Gara", null,
                        SportType.RUNNING),
                TODAY);
    }

    /**
     * La regola che il commento di {@code upcomingOf} dichiara, verificata invece che dichiarata: la
     * prima della lista è esattamente quella che il riquadro mostra da sola. Sono la stessa domanda —
     * «quali devono ancora arrivare» — e due risposte diverse sarebbero una data che compare due
     * volte o una che non compare affatto.
     */
    @Test
    @DisplayName("la prossima è la prima delle prossime")
    void theNextOneIsTheFirstOfTheUpcoming() {
        List<AthleteEventView> marked = List.of(
                on(TODAY.minusDays(9)), on(TODAY), on(TODAY.plusDays(27)), on(TODAY.plusDays(90)));

        List<AthleteEventView> upcoming = AthleteEventView.upcomingOf(marked);

        assertThat(upcoming).as("il passato resta fuori").hasSize(3);
        assertThat(upcoming.get(0))
                .as("oggi conta come prossima, dalle due parti")
                .isEqualTo(AthleteEventView.nextOf(marked));
        assertThat(upcoming).allMatch(event -> !event.isPast());
    }

    /**
     * Una gara fissata vince sulla data piu' vicina (07/11, Luca, con «Test dei 5 km · + altre 4» sulla Home: <i>«se c'è una
     * gara nel calendario fissata, quella pastiglia deve sempre mostrare la gara, il test è sotto a parte quando clicca
     * altri»</i>). Il test fra tre giorni va sotto «+ altre», dopo la gara; senza gare resta la data piu' vicina.
     */
    @Test
    @DisplayName("con una gara fissata la riga mostra la gara, e il test va sotto le altre")
    void aRaceComesFirst() {
        AthleteEventView test = AthleteEventView.of(new AthleteEvent(UUID.randomUUID(), TODAY.plusDays(3),
                EventKind.TEST, "Test dei 5 km", null, SportType.RUNNING), TODAY);
        AthleteEventView race = on(TODAY.plusDays(20));
        AthleteEventView later = AthleteEventView.of(new AthleteEvent(UUID.randomUUID(), TODAY.plusDays(30),
                EventKind.TEST, "Test di forza", null, SportType.STRENGTH), TODAY);
        List<AthleteEventView> marked = List.of(test, race, later);

        assertThat(AthleteEventView.nextOf(marked)).isEqualTo(race);
        assertThat(AthleteEventView.upcomingOf(marked)).containsExactly(race, test, later);
        assertThat(AthleteEventView.nextOf(List.of(test, later)))
                .as("senza gare, la piu' vicina").isEqualTo(test);
    }

    /** Nessuna data segnata: nessuna lista e nessun errore. */
    @Test
    @DisplayName("senza date segnate la lista è vuota, non nulla")
    void withNothingMarkedTheListIsEmpty() {
        assertThat(AthleteEventView.upcomingOf(null)).isEmpty();
        assertThat(AthleteEventView.upcomingOf(List.of(on(TODAY.minusDays(1))))).isEmpty();
    }

    /**
     * <i>"Con lo stesso formato di quello in homepage"</i> è la richiesta, e un frammento solo è il
     * modo di garantirla: due copie dello stesso markup sono due formati che fra un mese si
     * somigliano soltanto.
     *
     * <p>La riga è una, nel file della striscia ({@code eventRow}), e le date sotto la settimana
     * ({@code nextDates}) la includono per la prima e per tutte le altre; la carta delle gare su
     * {@code /programma} per le sue.
     */
    @Test
    @DisplayName("la riga è un frammento solo, usato dalla prima e da tutte le altre")
    void everyRowComesFromTheSameFragment() throws IOException {
        String strip = withoutMarkupComments(read(STRIP));
        String today = datesOf(strip);

        assertThat(strip).contains("th:fragment=\"eventRow(event, from)\"");
        // Il secondo parametro dice DA DOVE si sta premendo, cosi' togliendo una data si torna dove
        // si era. Sulla home e' 'dashboard' - era null finche' la home era anche il posto in cui
        // quelle date si scrivevano; adesso il modulo sta su "Gare, eventi e obiettivi" e la home
        // e' diventata l'eccezione da nominare.
        assertThat(today)
                .as("la prima")
                .contains("~{fragments/week-strip :: eventRow(${nextEvent}, 'dashboard')}");
        assertThat(today)
                .as("e tutte le altre")
                .contains("~{fragments/week-strip :: eventRow(${event}, 'dashboard')}");
    }

    /** Il frammento delle date sotto la settimana, dal suo tag d'apertura alla fine del file. */
    private static String datesOf(String strip) {
        int dates = strip.indexOf("th:fragment=\"nextDates\"");
        assertThat(dates).as("le date sotto la settimana sono un frammento").isGreaterThan(-1);
        return strip.substring(strip.lastIndexOf('<', dates));
    }

    /**
     * La prima data si vede sempre, le altre si chiedono: la tendina è un <b>fratello</b> della
     * riga, non qualcosa che le sta dentro. Dentro, «e altre 4» sarebbe una tendina dentro a una data
     * sola invece che sotto tutte — e dentro al collegamento non è nemmeno markup valido.
     *
     * <p>Dal 26/09 la riga è un {@code <li>} di un elenco (mock 01), quindi la tendina sta in un
     * {@code <li>} suo accanto: un {@code <details>} non è un figlio di {@code <ul>}.
     */
    @Test
    @DisplayName("la tendina sta accanto alla riga, non dentro")
    void theDisclosureIsBesideTheLinkNotInsideIt() throws IOException {
        String strip = withoutMarkupComments(read(STRIP));
        String today = datesOf(strip);

        int row = strip.indexOf("th:fragment=\"eventRow(event, from)\"");
        assertThat(row).isGreaterThan(0);
        int link = strip.indexOf("<a class=\"record-open\"", row);
        assertThat(link).as("il collegamento della riga").isGreaterThan(row);
        assertThat(strip.substring(link, strip.indexOf("</a>", link)))
                .as("niente tendina e niente modulo dentro al collegamento")
                .doesNotContain("<details")
                .doesNotContain("<form");
        assertThat(today)
                .as("ed è la stessa di «e altre 4» dei contatori: stesso elemento, stesse classi")
                .contains("<details class=\"week-more week-more-events\"");
        assertThat(today.substring(today.lastIndexOf("<li", today.indexOf("week-more-events")),
                        today.indexOf("week-more-events")))
                .as("in un <li> suo, fratello delle righe")
                .startsWith("<li");
        // th:if sul <details> e th:each su quello dentro: th:replace vale 100 e th:each 200, quindi
        // sullo stesso tag il frammento verrebbe incluso prima che la variabile del ciclo esista.
        assertThat(today).contains("<th:block th:each=\"event : ${rest}\">");
    }

    /**
     * Una chiave che conta ha bisogno di {@code choice}: <i>"+ altre 1"</i> arriva sullo schermo di
     * qualcuno. Resa per davvero, perché un formato malformato esplode al rendering e in un diff
     * sembra a posto.
     */
    @Test
    @DisplayName("una sola in più non si legge «altre 1»")
    void oneMoreIsSingular() {
        assertThat(render(IT, 1)).isEqualTo("+ un'altra");
        assertThat(render(IT, 2)).isEqualTo("+ altre 2");
        assertThat(render(Locale.ENGLISH, 1)).isEqualTo("+ 1 more");
        assertThat(render(Locale.ENGLISH, 4)).isEqualTo("+ 4 more");
    }

    /**
     * <i>"Formato giorno (numero) mese (scritto OTT, DIC, MAR e così via) anno (numero)."</i> Era
     * {@code dd/MM/yyyy}: tre numeri fra barre si leggono solo dopo aver deciso quale dei due primi
     * è il mese, e un'applicazione usata in due lingue non può chiedere quella decisione a chi
     * guarda.
     */
    @Test
    @DisplayName("la data si legge «13 DIC 2026», e il mese è nella lingua dell'atleta")
    void theDateSpellsItsMonth() {
        assertThat(on(LocalDate.of(2026, 12, 13)).dayLabel(IT)).isEqualTo("13 DIC 2026");
        assertThat(on(LocalDate.of(2026, 10, 11)).dayLabel(IT)).isEqualTo("11 OTT 2026");
        assertThat(on(LocalDate.of(2026, 3, 1)).dayLabel(IT)).isEqualTo("1 MAR 2026");
        assertThat(on(LocalDate.of(2026, 12, 13)).dayLabel(Locale.ENGLISH))
                .as("la lingua decide il nome del mese, non il formato")
                .isEqualTo("13 DEC 2026");
    }

    /**
     * <b>La casella a sinistra della riga</b> (mock 01, 26/09): il giorno grande e il mese sotto,
     * come nel calendario del telefono. «12» e «OTT», nella lingua dell'atleta e con lo stesso
     * formattatore di {@link AthleteEventView#dayLabel}: un mese scritto in due modi in due punti
     * della stessa riga sarebbero due larghezze per la stessa cosa.
     *
     * <p><b>E l'anno solo quando non è quest'anno</b>, nella casella sotto il mese: una gara fra otto mesi
     * può essere a maggio dell'anno dopo, e «12 MAG» da solo si leggerebbe come fra otto mesi o fra
     * venti. Quest'anno invece l'anno non dice niente. La riga che lo stampa la prova
     * {@code HomeTodayTest.theYearIsInTheBoxWhenItIsNotThisOne}.
     */
    @Test
    @DisplayName("la casella del giorno: «12» e «OTT», e l'anno solo se non è quest'anno")
    void theDayBoxReadsDayAndMonth() {
        AthleteEventView october = on(LocalDate.of(2026, 10, 12));
        assertThat(october.dayNumber()).isEqualTo("12");
        assertThat(october.monthLabel(IT)).isEqualTo("OTT");
        assertThat(october.monthLabel(Locale.ENGLISH)).isEqualTo("OCT");
        assertThat(on(LocalDate.of(2026, 3, 1)).dayNumber()).as("senza lo zero davanti").isEqualTo("1");
        assertThat(on(LocalDate.of(2026, 3, 1)).monthLabel(IT)).isEqualTo("MAR");
        assertThat(october.yearLabel()).as("quest'anno l'anno non dice niente").isNull();
        assertThat(on(LocalDate.of(2027, 5, 12)).yearLabel()).isEqualTo("2027");
        assertThat(on(LocalDate.of(2025, 12, 20)).yearLabel())
                .as("anche all'indietro: una gara dell'anno scorso lo dice")
                .isEqualTo("2025");
    }

    /** E i due posti che la stampano la chiedono nella lingua, invece di una costante. */
    @Test
    @DisplayName("tutti e due i riquadri scrivono la data nella stessa lingua")
    void bothBoxesAskForTheLocale() throws IOException {
        // Una pagina sola, e prima erano due: il riquadro delle date non disegna piu' un elenco -
        // lo disegna la carta delle gare, con la riga che sta qui dentro - quindi una data da
        // scrivere con il nome del mese esiste in un posto solo. Cercare il divieto anche dove non
        // c'e' niente da vietare e' un controllo che non puo' andare rosso.
        for (Path page : new Path[] { STRIP }) {
            // Sulla data segnata, e su quella soltanto: nella striscia c'e' anche il dayLabel() di
            // DayPlan, che e' un "dd/MM" senza nomi di mese e quindi senza lingua da chiedere. Un
            // divieto scritto sul nome del metodo invece che su chi lo chiama vieta anche quello.
            assertThat(withoutMarkupComments(read(page)))
                    .as(page.toString())
                    .contains("${event.dayLabel(#locale)}")
                    .as("e il mese della casella a sinistra, dal 26/09, nella stessa lingua")
                    .contains("${event.monthLabel(#locale)}")
                    .doesNotContain("${event.dayLabel()}");
        }
    }

    private static String render(Locale locale, Object argument) {
        String pattern = ResourceBundle.getBundle("messages", locale)
                .getString("week.nextEvent.more");
        return new MessageFormat(pattern, locale).format(new Object[] { argument });
    }
}
