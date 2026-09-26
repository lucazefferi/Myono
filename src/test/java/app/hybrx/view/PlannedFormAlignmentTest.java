package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Due campi affiancati partono dalla stessa altezza.
 *
 * <p><i>"Devono essere allineati, attualmente le input non lo sono."</i> Nel modulo per programmare
 * a mano, ORA cominciava dodici pixel piu' in basso di GIORNO, e CHILOMETRI piu' in basso di
 * DISCIPLINA.
 *
 * <p><b>Erano quei dodici pixel, e venivano da una regola scritta per un caso diverso.</b> Lo stacco
 * fra due campi <em>impilati</em> era {@code .planned-field + .planned-field}, che pero' e' vero
 * anche per due campi <em>affiancati</em> dentro a una {@code .planned-row}: il secondo di ogni
 * coppia prendeva un margine sopra e scendeva rispetto al primo. Il {@code form >} e' quello che
 * distingue i due casi — i campi impilati sono figli diretti del modulo — e dentro alla riga la
 * spaziatura la da' il gap.
 *
 * <p>Il difetto era in due moduli, non in uno: quello per programmare e quello per correggere una
 * seduta gia' programmata usavano le stesse classi. Dal 26/09 il primo e' il foglio «Nuova seduta»
 * (campi uno sotto l'altro, e nessuna riga); la regola resta per il secondo, la piega «Modifica» del
 * pannello di una seduta, che ha ancora GIORNO e ORA affiancati.
 */
class PlannedFormAlignmentTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("lo stacco verticale vale solo fra campi impilati, non fra campi affiancati")
    void theGapBetweenStackedFieldsDoesNotReachInsideARow() throws IOException {
        assertThat(css())
                .as("solo i figli diretti del modulo, cioe' quelli impilati")
                .contains("form > .planned-field + .planned-field) { margin-top: 12px; }");
        assertThat(css())
                .as("la vecchia regola avrebbe abbassato il secondo campo di ogni coppia")
                .doesNotContain("       .planned-field + .planned-field) { margin-top: 12px; }");
    }

    /**
     * E dentro alla riga la spaziatura la da' il gap, su tutte e due gli assi.
     *
     * <p>Su tutte e due perche' tre campi su uno schermo stretto vanno a capo — "minuti" scende
     * sotto "disciplina" e "chilometri" — e con il gap solo orizzontale la seconda riga finirebbe
     * appiccicata alla prima. {@code align-items: start} perche' quello che conta e' che comincino
     * tutti dallo stesso punto, non che siano alti uguali.
     */
    @Test
    @DisplayName("dentro la riga spaziano il gap e l'allineamento in cima")
    void theRowSpacesItselfAndStartsFlush() throws IOException {
        assertThat(css()).contains(
                ".planned-row { display: flex; flex-wrap: wrap; align-items: start; gap: 12px; }");
    }
}
