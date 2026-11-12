package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'ordine della libreria delle schede lo decideva l'atleta; dal 24/10 la libreria non c'e' piu', e con lei il riordino
 * (Luca: «Toglierla, senza riordino»). L'ordine lasciato resta, e decide da dove parte «Scegli la scheda».
 *
 * <p>Segnalato con la lista aperta: <i>"metti tasto per spostare le schede anche qua, mi urta avere
 * ordine sballato delle lettere"</i>. Erano ordinate per ultima modifica - che e' l'ordine in cui le
 * cose sono state toccate, non un ordine che qualcuno abbia scelto - quindi A-Forza, B-Metabolico e
 * C-Ipertrofia uscivano C, A, B. Le lettere stanno in quei nomi proprio perche' la sequenza vuole
 * dire qualcosa.
 *
 * <p>Una colonna e non un ordinamento per nome: l'alfabeto sistemerebbe queste tre e nient'altro -
 * una scheda chiamata "Gambe" viene dopo "Petto" per chi la usa e prima nell'alfabeto - e
 * rimetterebbe l'ordine fuori dalle mani dell'atleta, che e' da dove e' appena uscito.
 */
class PlanLibraryOrderTest {

    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V68__training_plan_order.sql");
    private static final Path REPOSITORY =
            Path.of("src/main/java/app/myono/repository/TrainingPlanRepository.java");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/myono/controller/TrainingPlanController.java");
    private static final Path SERVICE =
            Path.of("src/main/java/app/myono/service/TrainingPlanService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * La posizione decide, l'ultima modifica fa da spareggio.
     *
     * <p>Che e' cio' che tiene una scheda appena creata - posizione zero, non ancora messa da
     * nessuna parte - in cima dove le schede nuove sono sempre state.
     */
    @Test
    @DisplayName("la libreria si legge per posizione, e poi per ultima modifica")
    void theLibraryIsReadInOrder() throws IOException {
        assertThat(read(REPOSITORY))
                .contains("findByUserIdOrderByPositionAscUpdatedAtDesc")
                .as("nessuna lettura resta sull'ordine vecchio")
                .doesNotContain("findByUserIdOrderByUpdatedAtDesc");
        assertThat(read(SERVICE)).doesNotContain("findByUserIdOrderByUpdatedAtDesc");
    }

    /**
     * E le posizioni partono da quello che la lista sta gia' mostrando.
     *
     * <p>Senza il riempimento, il giorno del rilascio ogni scheda varrebbe zero e la libreria si
     * riordinerebbe da sola sotto gli occhi di chi la apre - che e' lo stesso disturbo, una volta
     * sola e senza nemmeno un bottone da premere.
     */
    @Test
    @DisplayName("le posizioni partono dall'ordine che la lista mostrava")
    void positionsAreBackfilled() throws IOException {
        String migration = read(MIGRATION);

        assertThat(migration).contains("ADD COLUMN position SMALLINT NOT NULL DEFAULT 0");
        assertThat(migration)
                .as("numerate per atleta, nell'ordine in cui erano gia' disegnate")
                .contains("ROW_NUMBER() OVER (PARTITION BY user_id ORDER BY updated_at DESC)");
        assertThat(migration).contains("CREATE INDEX idx_training_plans_user_position");
    }

    /**
     * La stessa presa della programmazione settimanale, chiesta per nome.
     *
     * <p><i>"La sezione schede deve avere icona per spostare le schede uguale a quella nella
     * programmazione settimanale."</i> Stesso disegno e stessa regola, non una seconda copia degli
     * stessi undici valori. La presa della settimana proposta e' andata il 09/10 (L7), la libreria il 24/10: la regola
     * e' rimasta di «Riordina» sola, e una sola.
     */
    @Test
    @DisplayName("la presa e' la stessa dell'agenda, e trascina tutta la riga")
    void theGripIsTheOneFromTheWeek() throws IOException {
        String css = read(Path.of("src/main/resources/static/css/app.css"));
        String js = read(Path.of("src/main/resources/static/js/app.js"));

        // La coppia era con l'agenda, poi con la settimana proposta (andata il 09/10, L7). Quello che
        // questa prova tiene fermo non e' con CHI sta in coppia: e' che non ci sia una seconda copia degli
        // stessi undici valori.
        String rules = css.replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(rules.split("\\n\\.plan-grip \\{", -1).length - 1)
                .as("una regola sola per la presa").isEqualTo(1);
        assertThat(rules).contains(".plan-grip::before { content: \"\\28FF\"; }")
                .doesNotContain("proposal-grip");
        assertThat(js)
                .as("sopra la meta' del vicino va prima, sotto va dopo: senza questo l'ultima riga"
                        + " non si raggiunge")
                .contains("var before = event.clientY < box.top + box.height / 2;");
    }

    /**
     * <b>Le frecce di chi non ha lo script stanno dove sta la presa che sostituiscono</b>: a
     * sinistra, e con loro la presa non si disegna. La riga non si impila piu' (il blocco a 520
     * punti se n'e' andato con la carta, 26/09), quindi le frecce non hanno una riga da cui
     * staccarsi: la garanzia di prima - una freccia accanto alla scheda che sposta - resta.
     */
    @Test
    @DisplayName("senza script le frecce prendono il posto della presa, accanto al nome")
    void theArrowsStayWithTheirSchedule() throws IOException {
        String css = read(Path.of("src/main/resources/static/css/app.css"));

        assertThat(css)
                .contains(".plan-row > .plan-move { order: -1;")
                .contains(".plan-row:has(> .plan-move:not([hidden])) > .plan-grip { display: none; }");
    }

    /**
     * Nessuno riordina piu' le schede (24/10): la pagina, le frecce, il trascinamento e i due indirizzi che li salvavano
     * sono andati con la libreria. Le annotazioni esatte, non le parole: un commento puo' nominarle.
     */
    @Test
    @DisplayName("la libreria non si riordina piu': niente indirizzi, niente metodi del servizio")
    void nobodyReordersTheLibraryAnyMore() throws IOException {
        assertThat(read(CONTROLLER)).doesNotContain("@PostMapping(\"/plans/order\")")
                .doesNotContain("@PostMapping(\"/plans/{planId}/move\")");
        assertThat(read(SERVICE)).doesNotContain("public void movePlan(").doesNotContain("public void reorder(");
        assertThat(Files.exists(Path.of("src/main/resources/templates/plan/list.html"))).isFalse();
    }
}
