package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.SportType;

/**
 * Il livello dichiarato: quello che si tiene, quello che si butta, e quello che non è un errore.
 *
 * <p>Chiesto così: <i>«Chiedere livello atleta (passo km, km tot in media, numero di sedute a
 * settimana, da quanto ti alleni)(da quanto ti alleni, numero di giorni in palestra, massimale
 * squat e panca piana facoltativo)»</i>.
 *
 * <p>Tre regole, e tutte e tre hanno un modo di rompersi che non si vede:
 *
 * <ul>
 *   <li><b>Illeggibile, qui, vuol dire "non l'ha detto"</b>: il rifiuto con la frase lo fa chi salva, prima
 *       ({@code DisciplineChoice.unreadablePace}, letto dal passo della configurazione dal 03/10), e una
 *       richiesta scritta a mano che arrivasse lo stesso non porta al database un passo impossibile.</li>
 *   <li><b>Un dato vale solo dove vuol dire qualcosa.</b> Un massimale di panca appeso al nuoto non
 *       è un dato, è un campo che qualcuno ha compilato perché era lì.</li>
 *   <li><b>Fuori intervallo è come illeggibile.</b> Un passo di 45 secondi al chilometro non arriva
 *       al database a farsi rifiutare da un vincolo che nessuna schermata sa spiegare.</li>
 * </ul>
 */
class WhatTheAthleteSaysAboutTheirLevelTest {

    /**
     * Due caselle, minuti e secondi, dal 03/10 (Luca: «il campo passo sui 5 km e km secchi deve essere sempre con le
     * caselle minuti e secondi»): era un campo solo, «5:30», e la tastiera numerica non ha i due punti.
     */
    @Test
    @DisplayName("il passo si scrive in minuti e secondi e si tiene in secondi")
    void paceIsReadAsMinutesAndSeconds() {
        assertThat(running("5", "30").level().paceOneKm()).isEqualTo(330);
        assertThat(running("4", "05").level().paceOneKm()).isEqualTo(245);
        assertThat(running("4", "5").level().paceOneKm()).isEqualTo(245);
        assertThat(running(" 04 ", " 00 ").level().paceOneKm()).isEqualTo(240);
        assertThat(running("6", "").level().paceOneKm()).as("i secondi vuoti sono zero").isEqualTo(360);
    }

    @Test
    @DisplayName("e torna nelle due caselle come lo si è scritto, con lo zero davanti ai secondi")
    void paceComesBackTheWayItIsWritten() {
        DisciplineChoice row = new DisciplineChoice(SportType.RUNNING);
        row.setPaceOneKmSeconds(245);
        row.setPaceFiveKmSeconds(null);
        assertThat(row.getPaceOneKmMin()).isEqualTo("4");
        assertThat(row.getPaceOneKmSec()).isEqualTo("05");
        assertThat(row.getPaceFiveKmMin()).isNull();
        assertThat(row.getPaceFiveKmSec()).isNull();
    }

    @Test
    @DisplayName("un passo illeggibile o impossibile non arriva al database, e chi salva lo rifiuta")
    void anUnreadablePaceIsRefusedBeforeAndSilentAfter() {
        String[][] wrong = {{"5", "60"}, {"", "30"}, {"cinque", ""}, {"1", "30"}, {"15", "01"}, {"4,", ""},
            {"4.5", ""}, {"123", "0"}};
        for (String[] typed : wrong) {
            assertThat(running(typed[0], typed[1]).level().paceOneKm())
                    .as("«%s» e «%s» non sono un passo", typed[0], typed[1]).isNull();
            assertThat(DisciplineChoice.unreadablePace(typed[0], typed[1]))
                    .as("«%s» e «%s»: rifiutati con la frase", typed[0], typed[1]).isTrue();
        }
        assertThat(DisciplineChoice.unreadablePace("", "")).as("vuote: non lo sa, ed è facoltativo").isFalse();
        assertThat(DisciplineChoice.unreadablePace(null, null)).isFalse();
        assertThat(DisciplineChoice.unreadablePace("2", "00")).isFalse();
        assertThat(DisciplineChoice.unreadablePace("15", "00")).isFalse();
    }

    @Test
    @DisplayName("i massimali sono solo della forza, il passo solo di chi misura in chilometri")
    void eachFigureOnlyWhereItMeansSomething() {
        DisciplineChoice gym = new DisciplineChoice(SportType.STRENGTH);
        gym.setSelected(true);
        gym.setBestSquatKg("110");
        gym.setBestBenchKg("82,5");
        gym.setPaceOneKmMin("5");
        gym.setPaceOneKmSec("30");

        AthleteDiscipline.Level level = gym.toDiscipline().level();
        assertThat(level.bestSquatKg()).isEqualByComparingTo("110.0");
        // La virgola come la batte chi scrive in italiano.
        assertThat(level.bestBenchKg()).isEqualByComparingTo("82.5");
        assertThat(level.paceOneKm())
                .as("una seduta di palestra non ha un passo")
                .isNull();

        DisciplineChoice run = new DisciplineChoice(SportType.RUNNING);
        run.setSelected(true);
        run.setBestSquatKg("110");
        assertThat(run.toDiscipline().level().bestSquatKg())
                .as("un massimale di squat appeso alla corsa è un campo compilato per sbaglio")
                .isNull();
    }

    @Test
    @DisplayName("un massimale illeggibile o fuori scala non arriva al database")
    void anImpossibleMaximalIsSilence() {
        for (String typed : new String[] {"tanto", "-5", "900", ""}) {
            DisciplineChoice gym = new DisciplineChoice(SportType.STRENGTH);
            gym.setSelected(true);
            gym.setBestSquatKg(typed);
            assertThat(gym.toDiscipline().level().bestSquatKg())
                    .as("«" + typed + "» non è un carico")
                    .isNull();
        }
    }

    @Test
    @DisplayName("chi non ha risposto niente non ha dichiarato zero")
    void nothingDeclaredIsNotZero() {
        DisciplineChoice bare = new DisciplineChoice(SportType.RUNNING);
        bare.setSelected(true);

        assertThat(bare.toDiscipline().level().saysAnything()).isFalse();
        assertThat(bare.toDiscipline().level().yearsTraining()).isNull();
        assertThat(new AthleteDiscipline.Level(0, null, null, null, null).saysAnything())
                .as("zero anni è una risposta: è «ho cominciato adesso»")
                .isTrue();
    }

    @Test
    @DisplayName("il km secco e i cinque chilometri sono due domande, e viaggiano separate")
    void theTwoPacesAreTwoQuestions() {
        DisciplineChoice row = new DisciplineChoice(SportType.RUNNING);
        row.setSelected(true);
        row.setPaceOneKmMin("3");
        row.setPaceOneKmSec("40");
        row.setPaceFiveKmMin("4");
        row.setPaceFiveKmSec("15");

        AthleteDiscipline.Level level = row.toDiscipline().level();
        assertThat(level.paceOneKm()).isEqualTo(220);
        assertThat(level.paceFiveKm()).isEqualTo(255);

        // Il km secco senza i cinque e' il caso normale: lo sanno tutti, l'altro lo sa chi l'ha
        // misurato.
        DisciplineChoice onlyOne = new DisciplineChoice(SportType.RUNNING);
        onlyOne.setSelected(true);
        onlyOne.setPaceOneKmMin("3");
        onlyOne.setPaceOneKmSec("40");
        assertThat(onlyOne.toDiscipline().level().paceFiveKm()).isNull();
        assertThat(onlyOne.toDiscipline().level().saysAnything()).isTrue();
    }

    private static AthleteDiscipline running(String minutes, String seconds) {
        DisciplineChoice row = new DisciplineChoice(SportType.RUNNING);
        row.setSelected(true);
        row.setPaceOneKmMin(minutes);
        row.setPaceOneKmSec(seconds);
        return row.toDiscipline();
    }
}
