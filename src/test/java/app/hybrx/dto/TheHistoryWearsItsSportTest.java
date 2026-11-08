package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni riga dello storico porta la sagoma della sua disciplina.
 *
 * <p><b>Chiesto così:</b> <i>"fagli mettere queste icone nello storico, al posto di queste"</i>, con
 * accanto la scarpa, il bilanciere e le due impronte — e cerchiata in rosso la linea di battito che
 * c'era su ogni riga. Una corsa, una camminata e una nuotata si distinguevano solo leggendo la
 * parola accanto, che è esattamente il lavoro che un'icona dovrebbe togliere.
 *
 * <p>Le sagome esistevano già: sono quelle di dove le discipline si scelgono e si pianificano.
 */
class TheHistoryWearsItsSportTest {

    private static final Path ICONE =
            Path.of("src/main/resources/templates/fragments/icons.html");
    private static final Path STORICO =
            Path.of("src/main/resources/templates/fragments/workout-history.html");

    private static HistoryRow riga(HistoryRow.Kind kind, String sport) {
        return new HistoryRow(kind, UUID.randomUUID(), Instant.parse("2026-09-20T17:00:00Z"),
                "Push Day", sport, null, null, null, null, null, false, null);
    }

    /** La palestra prende il bilanciere, e lo prende dal tipo di riga: lì {@code sport} è null. */
    @Test
    @DisplayName("palestra: il bilanciere, deciso dal tipo di riga e non dal campo")
    void aGymRowWearsTheBarbell() {
        assertThat(riga(HistoryRow.Kind.GYM, null).iconName()).isEqualTo("sport-strength");
    }

    /** Corsa, camminata, trekking e nuoto hanno la loro. */
    @Test
    @DisplayName("ogni disciplina con una sagoma prende la sua")
    void eachSportWearsItsOwn() {
        assertThat(riga(HistoryRow.Kind.ACTIVITY, "RUNNING").iconName()).isEqualTo("sport-running");
        assertThat(riga(HistoryRow.Kind.ACTIVITY, "WALKING").iconName()).isEqualTo("sport-walking");
        assertThat(riga(HistoryRow.Kind.ACTIVITY, "HIKING").iconName()).isEqualTo("sport-hiking");
        assertThat(riga(HistoryRow.Kind.ACTIVITY, "SWIMMING").iconName()).isEqualTo("sport-swimming");
        assertThat(riga(HistoryRow.Kind.ACTIVITY, "CYCLING").iconName()).isEqualTo("sport-cycling");
    }

    /**
     * «Allenamento» e «altro» tengono la linea di battito, e non è una mancanza: sono le due voci
     * che non nominano nessuna disciplina, e un'icona specifica lì sarebbe una disciplina inventata
     * per riempire un posto. Il ripiego serve comunque a un'altra cosa: una riga senza icona in
     * mezzo a quattro che ce l'hanno si legge come una riga a cui manca qualcosa.
     */
    @Test
    @DisplayName("allenamento tiene il segno generico, altro l'omino che corre, mai il vuoto")
    void anythingElseKeepsTheOldMark() {
        assertThat(riga(HistoryRow.Kind.ACTIVITY, "TRAINING").iconName()).isEqualTo("session");
        // «Altro» dall'08/11 ha l'omino che corre di «Aggiungi attività», l'icona neutra dello sport scritto col suo nome.
        assertThat(riga(HistoryRow.Kind.ACTIVITY, "OTHER").iconName()).isEqualTo("sport-other");
        assertThat(riga(HistoryRow.Kind.ACTIVITY, null).iconName())
                .as("e un campo vuoto non fa esplodere niente")
                .isEqualTo("session");
    }

    /**
     * <b>Ogni disciplina che l'atleta può dichiarare ha la sua icona</b>, e la prova la chiede
     * all'elenco delle discipline invece che a una lista scritta qui: <i>"per ogni attività usa
     * l'icona appropriata, non solo quelle 3"</i>. Il giorno che ne entra una nuova, questa prova
     * va in rosso chiedendo la sagoma — che è l'unico momento in cui costa poco disegnarla.
     *
     * <p>{@code TRAINING} e {@code OTHER} sono fuori di proposito: non nominano nessuna disciplina.
     */
    @Test
    @DisplayName("ogni disciplina dichiarabile ha la sua icona, nessuna esclusa")
    void everySelectableSportHasOne() throws IOException {
        String icone = Files.readString(ICONE, StandardCharsets.UTF_8);

        for (app.hybrx.model.SportType sport : app.hybrx.model.SportType.selectable()) {
            if (sport == app.hybrx.model.SportType.TRAINING) {
                continue;
            }
            String nome = riga(HistoryRow.Kind.ACTIVITY, sport.name()).iconName();
            assertThat(nome)
                    .as(sport + " ha una sagoma sua, non il segno generico")
                    .isEqualTo("sport-" + sport.name().toLowerCase(java.util.Locale.ROOT));
            assertThat(icone).as("e la raccolta la disegna").contains("th:case=\"'" + nome + "'\"");
        }
    }

    /**
     * <b>Ogni nome che questo metodo può restituire esiste davvero nella raccolta.</b> Il frammento
     * delle icone è uno {@code switch} con un caso vuoto in fondo: un nome sbagliato non va in
     * rosso da nessuna parte, disegna il nulla — cioè la riga resta senza icona e non lo scopre
     * nessuno finché non la si guarda.
     */
    @Test
    @DisplayName("tutti i nomi che puo' restituire esistono nella raccolta delle icone")
    void everyNameItCanReturnIsDrawn() throws IOException {
        String icone = Files.readString(ICONE, StandardCharsets.UTF_8);

        List<HistoryRow> righe = List.of(
                riga(HistoryRow.Kind.GYM, null),
                riga(HistoryRow.Kind.ACTIVITY, "RUNNING"),
                riga(HistoryRow.Kind.ACTIVITY, "WALKING"),
                riga(HistoryRow.Kind.ACTIVITY, "HIKING"),
                riga(HistoryRow.Kind.ACTIVITY, "SWIMMING"),
                riga(HistoryRow.Kind.ACTIVITY, "CYCLING"),
                riga(HistoryRow.Kind.ACTIVITY, "TRAINING"));
        for (HistoryRow riga : righe) {
            assertThat(icone)
                    .as("la raccolta disegna " + riga.iconName())
                    .contains("th:case=\"'" + riga.iconName() + "'\"");
        }

        assertThat(Files.readString(STORICO, StandardCharsets.UTF_8))
                .as("e lo storico chiede alla riga quale sia, invece di deciderlo nel template")
                .contains("icon(${workout.iconName()})");
    }
}
