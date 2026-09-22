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
 * Il promemoria sotto la striscia mostra tutte le date segnate, non solo la prima.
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
     */
    @Test
    @DisplayName("la riga è un frammento solo, usato dalla prima e da tutte le altre")
    void everyRowComesFromTheSameFragment() throws IOException {
        String strip = withoutMarkupComments(read(STRIP));

        assertThat(strip).contains("th:fragment=\"eventRow(event, from)\"");
        // Il secondo parametro dice DA DOVE si sta premendo, cosi' togliendo una data si torna dove
        // si era. Sulla home e' 'dashboard' - era null finche' la home era anche il posto in cui
        // quelle date si scrivevano; adesso il modulo sta su "Gare, eventi e obiettivi" e la home
        // e' diventata l'eccezione da nominare.
        assertThat(strip)
                .as("la prima")
                .contains("~{fragments/week-strip :: eventRow(${nextEvent}, 'dashboard')}");
        assertThat(strip)
                .as("e tutte le altre")
                .contains("~{fragments/week-strip :: eventRow(${event}, 'dashboard')}");
    }

    /**
     * La prima data si vede sempre, le altre si chiedono: la tendina è un <b>fratello</b> del
     * riquadro, non qualcosa che gli sta dentro. Era obbligato — un {@code <details>} dentro a un
     * {@code <a>} non è markup valido e il browser lo sposta fuori da solo — e adesso che il
     * riquadro è un {@code <div>} l'obbligo non c'è più, ma la forma resta quella giusta: dentro,
     * «e altre 4» sarebbe una tendina dentro a una data sola invece che sotto tutte.
     */
    @Test
    @DisplayName("la tendina sta accanto al riquadro, non dentro")
    void theDisclosureIsBesideTheLinkNotInsideIt() throws IOException {
        String strip = withoutMarkupComments(read(STRIP));

        int row = strip.indexOf("<div class=\"week-next-event\" th:fragment=\"eventRow(event, from)\"");
        assertThat(row).isGreaterThan(0);
        assertThat(strip.substring(row, strip.indexOf("</form>", row)))
                .as("niente tendina dentro il riquadro")
                .doesNotContain("<details");
        assertThat(strip)
                .as("ed è la stessa di «e altre 4» dei contatori: stesso elemento, stesse classi")
                .contains("<details class=\"week-more week-more-events\"");
        // th:if sul <details> e th:each su quello dentro: th:replace vale 100 e th:each 200, quindi
        // sullo stesso tag il frammento verrebbe incluso prima che la variabile del ciclo esista.
        assertThat(strip).contains("<th:block th:each=\"event : ${rest}\">");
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
                    .doesNotContain("${event.dayLabel()}");
        }
    }

    private static String render(Locale locale, Object argument) {
        String pattern = ResourceBundle.getBundle("messages", locale)
                .getString("week.nextEvent.more");
        return new MessageFormat(pattern, locale).format(new Object[] { argument });
    }
}
