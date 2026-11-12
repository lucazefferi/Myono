package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Cambiare un obiettivo non cambia la settimana che l'atleta ha già quasi vissuto.
 *
 * <p><b>Il report.</b> <i>"Oggi ho cambiato i miei obiettivi durante la pianificazione della
 * settimana prossima, aumentando a 3 sedute di camminata, e lui lo ha applicato anche alla settimana
 * passata seppure quella era pianificata con due camminate. Le modifiche agli obiettivi non devono
 * essere retroattive."</i>
 *
 * <p>Ed è la spiegazione di un numero che era rimasto senza: la riga diceva <i>"mancano 2 sedute di
 * Camminata"</i> dove l'atleta ne vedeva al massimo una. Con il bersaglio alzato da due a tre,
 * 3 − 1 = 2 è aritmetica giusta su una premessa sbagliata.
 *
 * <p><b>Il meccanismo, e perché è così.</b> {@code user_disciplines} tiene un valore solo per
 * disciplina — quello di adesso — e la settimana in corso ci veniva giudicata contro. Lo scatto si
 * scrive nel momento del cambio e contiene i valori di <em>prima</em>: nessuna riga per una settimana
 * significa che in quella settimana nessuno ha toccato niente, e allora i valori correnti
 * <em>sono</em> quelli con cui è stata pianificata. Chi non cambia mai i suoi obiettivi — quasi tutti
 * — non si porta dietro nemmeno una riga.
 */
class GoalChangesAreNotRetroactiveTest {

    private static final Path REPOSITORY =
            Path.of("src/main/java/app/myono/repository/UserDisciplineRepository.java");
    private static final Path MIGRATION = Path.of(
            "src/main/resources/db/migration/V75__week_targets_are_not_retroactive.sql");

    /** Il sorgente senza commenti: qui le parole in gioco compaiono nelle spiegazioni. */
    private static String source() throws IOException {
        return Files.readString(REPOSITORY, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
    }

    /**
     * Lo scatto si prende <b>prima</b> della cancellazione.
     *
     * <p>È l'ordine che decide se funziona: {@code replaceAll} cancella e reinserisce, quindi dopo la
     * DELETE i valori di prima non esistono più da nessuna parte.
     */
    @Test
    @DisplayName("i valori di prima si congelano prima che la riscrittura li cancelli")
    void theSnapshotIsTakenBeforeTheDelete() throws IOException {
        String source = source();

        int freeze = source.indexOf("freezeThisWeek(userId, weekMonday, disciplines)");
        int delete = source.indexOf("DELETE FROM user_disciplines");

        assertThat(freeze).as("lo scatto viene preso").isGreaterThan(-1);
        assertThat(delete).as("e la riscrittura cancella, come faceva").isGreaterThan(-1);
        assertThat(freeze)
                .as("ma dopo la DELETE i valori di prima non esistono più da nessuna parte")
                .isLessThan(delete);
    }

    /**
     * Un salvataggio che non tocca i numeri non congela niente.
     *
     * <p>È il caso che romperebbe tutto in silenzio: la pagina degli obiettivi e il modulo della
     * settimana risalvano l'elenco intero ogni volta. Se un risalvataggio innocuo scrivesse lo
     * scatto, fisserebbe la settimana sui valori correnti e il cambio <em>vero</em> che arriva dopo
     * non verrebbe più registrato — cioè il difetto tornerebbe, con una tabella in più.
     */
    @Test
    @DisplayName("solo un bersaglio davvero diverso fa scattare il congelamento")
    void anInnocentResaveFreezesNothing() throws IOException {
        String source = source();

        assertThat(source)
                .as("si confrontano i due numeri, non l'elenco intero")
                .contains("targetsDiffer(before, incoming)")
                .contains("was.weeklySessions(), is.weeklySessions()")
                .contains("compareKm(was.weeklyKm(), is.weeklyKm())");
        assertThat(source)
                .as("e le distanze si confrontano per valore: 15 e 15.00 sono lo stesso bersaglio")
                .contains("was.compareTo(is)");
    }

    /**
     * Il secondo cambio della stessa settimana non sovrascrive il primo.
     *
     * <p>I bersagli di una settimana sono quelli del suo lunedì, non quelli dell'ultima volta che
     * qualcuno ci ha ripensato dentro.
     */
    @Test
    @DisplayName("lo scatto di una settimana si scrive una volta sola")
    void theWeekIsFrozenOnlyOnce() throws IOException {
        assertThat(source())
                .contains("SELECT count(*) FROM week_targets WHERE user_id = ? AND week_monday = ?")
                .contains("if (already != null && already > 0)");
    }

    /** Senza scatto si leggono i valori correnti, che è il caso di quasi tutti. */
    @Test
    @DisplayName("nessuno scatto vuol dire nessun cambio, quindi valgono i valori di adesso")
    void noSnapshotMeansTheCurrentValues() throws IOException {
        assertThat(source())
                .contains("return frozen.isEmpty() ? findFor(userId)");
    }

    /**
     * E i due posti che giudicano la settimana in corso lo leggono, mentre gli altri no.
     *
     * <p>La distinzione è il punto: il modulo, la scheda in palestra e la settimana da proporre
     * vogliono sapere cosa l'atleta allena <em>adesso</em>. Solo chi giudica una settimana già
     * cominciata deve guardare indietro.
     */
    @Test
    @DisplayName("la percentuale della home e la riga di ciò che manca leggono i bersagli della settimana")
    void thetwoJudgesReadTheFrozenTargets() throws IOException {
        assertThat(Files.readString(
                Path.of("src/main/java/app/myono/service/DashboardService.java"),
                StandardCharsets.UTF_8))
                .as("la percentuale di questa settimana")
                .contains("disciplines.findForWeek(userId, monday)");

        assertThat(Files.readString(
                Path.of("src/main/java/app/myono/service/NextWorkoutService.java"),
                StandardCharsets.UTF_8))
                .as("e la riga che dice cosa manca per chiuderla")
                .contains("users.disciplinesForWeek(userId, startOfWeekDate(userId))");
    }

    /** La tabella è per atleta e per settimana, e sparisce con l'account. */
    @Test
    @DisplayName("la tabella è per atleta, e il reset la porta via")
    void theTableBelongsToTheAthlete() throws IOException {
        assertThat(Files.readString(MIGRATION, StandardCharsets.UTF_8))
                .contains("user_id         UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE")
                .contains("PRIMARY KEY (user_id, week_monday, discipline)");

        assertThat(AccountResetRepository.clearedTables())
                .as("una fotografia di allenamenti che dopo un reset non esistono più")
                .contains("week_targets");
    }
}
