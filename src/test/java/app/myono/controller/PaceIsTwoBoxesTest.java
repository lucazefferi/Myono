package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il passo si scrive in due caselle, perché in una non si poteva scrivere.
 *
 * <p><b>Il difetto, da due schermate.</b> Il campo era uno solo, con {@code inputmode="numeric"} e il
 * segnaposto {@code 4:45}. Il tastierino che il telefono apre per un campo numerico <b>non ha i due
 * punti</b>: l'atleta ha scritto {@code 430} intendendo 4:30, e il lettore capiva 430 secondi, cioè
 * <b>7:10 al chilometro</b>.
 *
 * <p>Il modo in cui falliva è il peggiore disponibile. Non c'era nessun errore: il modulo si spediva,
 * il programma si costruiva, e dodici settimane intere venivano scritte su un passo sbagliato di due
 * minuti e mezzo — fondo, soglia, ripetute, passo gara, tutti derivati da quel numero. Sullo schermo
 * non c'era una sola riga che permettesse di accorgersene.
 *
 * <p>Con due caselle la forma ambigua non esiste: non c'è niente da interpretare, quindi non c'è
 * niente da sbagliare. Questo test tiene ferme tutte e due le metà — il lettore e il modulo — perché
 * rimettere un campo solo sembrerebbe più pulito e riporterebbe esattamente qui.
 */
class PaceIsTwoBoxesTest {

    /**
     * Il modulo «Nuovo piano», dove dal 03/10 stanno le domande del programma: fino ad allora erano il
     * passo 3 del foglio «Fissa una gara o un evento».
     */
    private static final Path PAGE =
            Path.of("src/main/resources/templates/training/plan-new.html");

    @Test
    @DisplayName("quattro e trenta fanno 4:30, non 430 secondi")
    void fourThirtyIsFourThirty() {
        assertThat(ProgrammeController.pace(4, 30))
                .as("270 secondi, non 430")
                .isEqualTo((short) 270);
        assertThat(ProgrammeController.pace(3, 0)).isEqualTo((short) 180);
        assertThat(ProgrammeController.pace(5, 59)).isEqualTo((short) 359);
    }

    @Test
    @DisplayName("una casella sola riempita vale comunque")
    void halfAnAnswerIsStillAnAnswer() {
        assertThat(ProgrammeController.pace(4, null))
                .as("«quattro minuti» è una risposta")
                .isEqualTo((short) 240);
        assertThat(ProgrammeController.pace(null, null))
                .as("nessuna risposta invece no: il generatore ha il suo ripiego")
                .isNull();
    }

    /** A tester, 23/12, with «5:90» and «5:99» in the boxes: «Nei secondi mi fa mettere un valore maggiore di 59». */
    @Test
    @DisplayName("sessanta secondi e più non sono un passo: «Avanti» si ferma, e il server non lo legge come 6:30")
    void sixtySecondsAreNotATime() throws java.io.IOException {
        assertThat(ProgrammeController.pace(5, 90)).as("era 390 secondi, cioè 6:30").isNull();
        assertThat(ProgrammeController.pace(5, 60)).isNull();
        assertThat(ProgrammeController.pace(5, 59)).isEqualTo((short) 359);

        String page = java.nio.file.Files.readString(PAGE, java.nio.charset.StandardCharsets.UTF_8);
        for (String box : java.util.List.of("plan-pace-sec", "plan-pace-five-sec")) {
            int at = page.indexOf("id=\"" + box + "\"");
            assertThat(page.substring(at, page.indexOf('>', page.indexOf("data-plan-said", at)))).as(box)
                    .contains("data-plan-check=\"seconds\"").contains("data-plan-said=#{programme.setup.pace.sec.most}");
        }
        assertThat(java.nio.file.Files.readString(Path.of("src/main/resources/static/js/plan-new.js"),
                java.nio.charset.StandardCharsets.UTF_8))
                .contains("if (kind === 'seconds') {").contains("parseInt(value, 10) > 59");
    }

    /**
     * Un passo di venti minuti al chilometro o di trenta secondi non è un atleta che si prepara a
     * una gara: è un dito scivolato. Il ripiego del generatore è più onesto di dodici settimane
     * costruite su quel numero.
     */
    @Test
    @DisplayName("fuori scala vale come non detto")
    void outOfScaleCountsAsUnsaid() {
        assertThat(ProgrammeController.pace(0, 30)).isNull();
        assertThat(ProgrammeController.pace(1, 0)).isNull();
        assertThat(ProgrammeController.pace(20, 0)).isNull();
        assertThat(ProgrammeController.pace(null, 45))
                .as("quarantacinque secondi al chilometro non è un passo")
                .isNull();
    }

    @Test
    @DisplayName("i chilometri accettano la virgola, perché il tastierino la offre")
    void kilometresTakeAComma() {
        assertThat(ProgrammeController.number("28,5"))
                .isEqualByComparingTo(new java.math.BigDecimal("28.5"));
        assertThat(ProgrammeController.number("28.5"))
                .isEqualByComparingTo(new java.math.BigDecimal("28.5"));
        assertThat(ProgrammeController.number(" 30 "))
                .isEqualByComparingTo(new java.math.BigDecimal("30"));
        assertThat(ProgrammeController.number("trenta")).isNull();
        assertThat(ProgrammeController.number(null)).isNull();
    }

    @Test
    @DisplayName("piu' cifre di quante la casella ne lasci scrivere non sono un numero da leggere")
    void kilometresStopWhereTheBoxStops() {
        // 42 km, ma in piu' caratteri di TextLimits.BASELINE_KM: una richiesta scritta a mano.
        assertThat(ProgrammeController.number(
                "0".repeat(app.myono.dto.TextLimits.BASELINE_KM) + "42")).isNull();
    }

    @Test
    @DisplayName("e il modulo ha davvero due caselle, non una con i due punti dentro")
    void theFormHasTwoBoxes() throws IOException {
        String page = Files.readString(PAGE, StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "");

        assertThat(page).contains("name=\"paceMin\"").contains("name=\"paceSec\"");
        assertThat(page)
                .as("il campo unico non deve tornare: il tastierino non ha i due punti")
                .doesNotContain("name=\"flatKmPace\"");

        // I due punti sono disegnati fra le caselle, non da scrivere dentro una.
        assertThat(page).contains("programme-pace-sep");
    }

    /**
     * I giorni erano un {@code <input type="number">}: su un telefono è una tastiera che si apre e
     * copre metà schermo per scegliere fra quattro valori.
     */
    @Test
    @DisplayName("i giorni si scelgono toccando, non digitando")
    void daysAreTappedNotTyped() throws IOException {
        String page = Files.readString(PAGE, StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "");

        int field = page.indexOf("name=\"daysPerWeek\"");
        assertThat(field).as("il campo dei giorni").isGreaterThan(0);

        String tag = page.substring(page.lastIndexOf('<', field), field);
        assertThat(tag)
                .as("una scelta fra quattro valori non apre una tastiera")
                .contains("type=\"radio\"");
    }
}
