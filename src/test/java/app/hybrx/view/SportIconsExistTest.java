package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DashboardSummary;

/**
 * Le discipline che hanno una sagoma, e l'elenco che dice quali sono.
 *
 * <p><b>Perché l'elenco esiste.</b> La legenda sotto il grafico dei sette giorni non scrive più i
 * nomi: <i>"sostituisci le scritte corsa palestra camminata con una legenda con le icone delle
 * discipline allenate coi rispettivi colori"</i>. Una legenda fatta di sole icone si regge finché
 * ogni disciplina ne ha una — e la bicicletta è dichiarabile e non ce l'ha.
 *
 * <p>{@code icons.html} per un nome che non conosce non disegna niente, di proposito. Sotto una
 * colonna va bene: la barra sopra dice già tutto. In una legenda sarebbe un buco, perché la legenda
 * è l'unico posto dove quel colore viene spiegato — una riga di sola icona, senza icona, è una riga
 * invisibile. Quindi chi non ha una sagoma tiene la parola, e {@code hasIcon()} è chi lo decide.
 *
 * <p><b>Questo test è ciò che rende innocua la copia.</b> Due elenchi della stessa cosa divergono:
 * chi aggiunge una sagoma e non la nomina nel record lascia una parola dove poteva esserci un
 * disegno; chi la nomina e non la disegna rimette il buco. Nessuna delle due cose fallisce da sola —
 * si vedono solo aprendo la pagina con quella disciplina dichiarata.
 */
class SportIconsExistTest {

    private static final Path ICONS =
            Path.of("src/main/resources/templates/fragments/icons.html");

    /** I nomi {@code sport-*} davvero disegnati nel foglio delle icone. */
    private static Set<String> drawn() throws IOException {
        String html = Files.readString(ICONS, StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("th:case=\"'sport-([a-z]+)'\"").matcher(html);
        Set<String> found = new TreeSet<>();
        while (m.find()) {
            found.add(m.group(1));
        }
        return found;
    }

    /** Quelle che il record dichiara di avere: lo stesso elenco, scritto dall'altra parte. */
    private static Set<String> declared() {
        Set<String> found = new TreeSet<>();
        for (app.hybrx.model.SportType sport : app.hybrx.model.SportType.values()) {
            String suffix = sport.name().toLowerCase(java.util.Locale.ROOT);
            if (new DashboardSummary.LegendEntry(suffix, "vol-c1").hasIcon()) {
                found.add(suffix);
            }
        }
        return found;
    }

    @Test
    @DisplayName("ogni disciplina dichiarata con icona ne ha davvero una disegnata, e viceversa")
    void theTwoListsAgree() throws IOException {
        assertThat(declared())
                .as("aggiungere una sagoma senza nominarla qui lascia una parola dove poteva"
                        + " esserci un disegno; nominarla senza disegnarla rimette il buco")
                .isEqualTo(drawn());
    }

    /**
     * <b>La bicicletta adesso ha la sua sagoma</b>, ed era l'unica disciplina dichiarabile a non
     * averla: <i>"per ogni attività usa l'icona appropriata, non solo quelle 3"</i>. Qui c'era
     * l'asserzione opposta, scritta apposta perché fallisse il giorno in cui qualcuno l'avesse
     * disegnata — che è il modo giusto di scoprire che un ripiego non serve più.
     *
     * <p>Il ripiego resta per «allenamento», che non nomina nessuna disciplina; «altro» dall'08/11 ha l'omino che corre di
     * «Aggiungi attività», l'icona neutra (lo sport scritto dall'atleta col suo nome).
     */
    @Test
    @DisplayName("ogni disciplina dichiarabile ha la sua sagoma, tranne il generico allenamento")
    void everySelectableSportButTrainingHasOne() {
        for (app.hybrx.model.SportType sport : app.hybrx.model.SportType.selectable()) {
            String suffix = sport.name().toLowerCase(java.util.Locale.ROOT);
            assertThat(new DashboardSummary.LegendEntry(suffix, "vol-c1").hasIcon())
                    .as(sport + " ha una sagoma sua")
                    .isEqualTo(sport != app.hybrx.model.SportType.TRAINING);
        }
    }
}
