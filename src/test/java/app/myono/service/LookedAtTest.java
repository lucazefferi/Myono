package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.dto.ActivitySummary;
import app.myono.model.SupportedLanguage;

/**
 * La riga che il server scrive sotto ogni risposta della chat: cosa il coach ha guardato.
 *
 * <p>Luca, 04/10: <i>«ci deve essere scritto sempre in che periodo il bot ha guardato in modo automatico»</i>,
 * <i>«una cosa del tipo (risposta generata guardando il riassunto degli ultimi 6 mesi e le ultime x sedute in
 * modo approfondito)»</i>. Rese dal pacchetto vero, in tutte e due le lingue: una scelta scritta male nel
 * pacchetto si rompe quando si rende, non quando si legge.
 */
class LookedAtTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 4);

    private final LookedAt lookedAt = new LookedAt(messages());

    private static ReloadableResourceBundleMessageSource messages() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    /** Una corsa di quel giorno alle sette di sera, ora di Roma. */
    private static ActivitySummary runOn(LocalDate day) {
        return new ActivitySummary(UUID.randomUUID(), LocalDateTime.of(day, java.time.LocalTime.of(19, 0))
                .atZone(ROME).toInstant(), "RUNNING", null, 1800, 5000.0, 360.0, null, null, null, null, null,
                null, "WATCH", null, null, null, null);
    }

    /** Le ultime cinque, dalla più nuova come le dà la home. */
    private static final List<ActivitySummary> FIVE = List.of(runOn(TODAY.minusDays(1)), runOn(TODAY.minusDays(2)),
            runOn(TODAY.minusDays(3)), runOn(TODAY.minusDays(5)), runOn(TODAY.minusDays(6)));

    @Test
    @DisplayName("senza periodo: il riassunto dei sei mesi e le ultime sedute con i loro giorni")
    void withNoPeriodItNamesTheSummaryAndTheLastSessions() {
        assertThat(lookedAt.caption(FIVE, List.of(), ROME, TODAY, SupportedLanguage.ITALIAN))
                .isEqualTo("Risposta generata guardando il riassunto degli ultimi 6 mesi e, nel dettaglio, "
                        + "le ultime 5 sedute (dal 28/09 al 03/10).");
        assertThat(lookedAt.caption(FIVE, List.of(), ROME, TODAY, SupportedLanguage.ENGLISH))
                .isEqualTo("Answer based on the summary of the last 6 months and, in detail, "
                        + "the last 5 sessions (from 28/09 to 03/10).");
    }

    @Test
    @DisplayName("una seduta sola è «l'ultima seduta», e un giorno solo non è un intervallo")
    void oneSessionIsTheLastSession() {
        assertThat(lookedAt.caption(List.of(runOn(TODAY)), List.of(), ROME, TODAY, SupportedLanguage.ITALIAN))
                .isEqualTo("Risposta generata guardando il riassunto degli ultimi 6 mesi e, nel dettaglio, "
                        + "l'ultima seduta (del 04/10).");
    }

    @Test
    @DisplayName("i giorni letti dentro i sei mesi si aggiungono al riassunto, una volta l'uno e al più tre")
    void theDaysAToolReadAreAdded() {
        List<LookedAt.Days> read = List.of(
                new LookedAt.Days(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31)),
                new LookedAt.Days(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31)),
                new LookedAt.Days(LocalDate.of(2026, 7, 15), LocalDate.of(2026, 7, 15)),
                new LookedAt.Days(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31)),
                new LookedAt.Days(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30)));

        assertThat(lookedAt.caption(FIVE, read, ROME, TODAY, SupportedLanguage.ITALIAN))
                .isEqualTo("Risposta generata guardando il riassunto degli ultimi 6 mesi, nel dettaglio "
                        + "le ultime 5 sedute (dal 28/09 al 03/10) e gli allenamenti dal 01/05 al 31/05, "
                        + "del 15/07, dal 01/08 al 31/08.");
    }

    /**
     * Luca, 10/10, con la cattura di «Guarda gli ultimi 12 mesi»: <i>«Di base deve essere 6 mesi [...], ma se faccio
     * una ricerca dicendo che voglio un periodo più lungo poi nel commento deve esserci scritto "Risposta generata
     * guardando il riassunto degli ultimi x mesi" o "... periodo compreso tra ecc"»</i>. La riga diceva «il riassunto
     * degli ultimi 6 mesi, [...] e gli allenamenti dal 10/10/2025 al 10/10»: il periodo chiesto in coda, e l'anno da
     * una parte sola.
     */
    @Test
    @DisplayName("un periodo letto oltre i sei mesi prende il posto del riassunto, in testa, con le sue date")
    void aLongerPeriodLeadsTheSentence() {
        LocalDate today = LocalDate.of(2026, 10, 10);
        List<ActivitySummary> five = List.of(runOn(LocalDate.of(2026, 10, 9)), runOn(LocalDate.of(2026, 9, 21)));
        assertThat(lookedAt.caption(five, List.of(new LookedAt.Days(LocalDate.of(2025, 10, 10), today)), ROME, today,
                SupportedLanguage.ITALIAN))
                .isEqualTo("Risposta generata guardando gli allenamenti degli ultimi 12 mesi (dal 10/10/2025 al "
                        + "10/10/2026) e, nel dettaglio, le ultime 2 sedute (dal 21/09 al 09/10).");
        assertThat(lookedAt.caption(five, List.of(new LookedAt.Days(LocalDate.of(2025, 10, 10), today)), ROME, today,
                SupportedLanguage.ENGLISH))
                .isEqualTo("Answer based on the workouts of the last 12 months (from 10/10/2025 to 10/10/2026) and, "
                        + "in detail, the last 2 sessions (from 21/09 to 09/10).");
        assertThat(lookedAt.caption(five, List.of(new LookedAt.Days(LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 3, 31))), ROME, today, SupportedLanguage.ITALIAN))
                .as("un periodo che non arriva a oggi: le sue date")
                .isEqualTo("Risposta generata guardando gli allenamenti dal 01/01 al 31/03 e, nel dettaglio, "
                        + "le ultime 2 sedute (dal 21/09 al 09/10).");
        assertThat(lookedAt.caption(five, List.of(new LookedAt.Days(null, LocalDate.of(2026, 4, 12))), ROME, today,
                SupportedLanguage.ITALIAN))
                .as("tutto lo storico")
                .isEqualTo("Risposta generata guardando gli allenamenti dal primo registrato al 12/04 e, nel "
                        + "dettaglio, le ultime 2 sedute (dal 21/09 al 09/10).");
    }

    @Test
    @DisplayName("senza allenamenti lo dice, invece di nominare sedute che non ci sono")
    void withNoWorkoutsItSaysSo() {
        assertThat(lookedAt.caption(List.of(), List.of(), ROME, TODAY, SupportedLanguage.ITALIAN))
                .isEqualTo("Risposta generata senza allenamenti da guardare: non ne hai ancora registrato nessuno.");
    }

    @Test
    @DisplayName("al posto di «non ho accesso»: cosa ha guardato, e se guardare più indietro")
    void theAnswerToNoDataAsksToLookFurther() {
        assertThat(lookedAt.askToLookFurther(FIVE, List.of(), ROME, TODAY, SupportedLanguage.ITALIAN))
                .isEqualTo("Ho guardato il riassunto degli ultimi 6 mesi e, nel dettaglio, le ultime 5 sedute "
                        + "(dal 28/09 al 03/10), e lì non c'è quello che chiedi. Vuoi che guardi più indietro, in "
                        + "tutto il tuo storico? Rispondi «sì», oppure dimmi un periodo, per esempio «a marzo» o "
                        + "«da gennaio ad aprile».");
    }

    /**
     * Senza allenamenti «non ho dati sui tuoi allenamenti» è vero, e la risposta resta quella del modello. Luca, 05/10,
     * dopo «Cosa sai di me» con un profilo pieno e nessun allenamento: il server aveva buttato la risposta e chiesto
     * di collegare un'app o caricare un file .FIT - *«doveva rispondere con i dati che sapeva, ovvero profilo»*.
     */
    @Test
    @DisplayName("senza allenamenti non c'è niente da chiedere: la risposta del modello resta")
    void withNoWorkoutsTheAnswerStays() {
        for (SupportedLanguage language : SupportedLanguage.values()) {
            assertThat(lookedAt.askToLookFurther(List.of(), List.of(), ROME, TODAY, language)).isNull();
        }
    }

    @Test
    @DisplayName("la frase di ogni caso sta nella colonna che la tiene")
    void everySentenceFitsItsColumn() {
        List<LookedAt.Days> longest = List.of(
                new LookedAt.Days(null, LocalDate.of(2024, 12, 31)),
                new LookedAt.Days(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31)),
                new LookedAt.Days(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31)));
        List<ActivitySummary> lastYear = List.of(runOn(LocalDate.of(2025, 12, 30)), runOn(LocalDate.of(2025, 1, 2)));
        for (SupportedLanguage language : SupportedLanguage.values()) {
            assertThat(lookedAt.caption(lastYear, longest, ROME, TODAY, language).length())
                    .isLessThanOrEqualTo(app.myono.model.ChatMessage.LOOKED_AT_LENGTH);
        }
    }
}
