package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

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
 *   <li><b>Illeggibile vuol dire "non l'ha detto"</b>, non "errore". Un campo facoltativo battuto a
 *       metà non può rifiutare una schermata che l'atleta ha per il resto compilato — è la stessa
 *       scelta di {@code PlanSaveForm}, presa dopo che un {@code step="15"} dentro a una piega
 *       chiusa aveva reso muto il salvataggio di una scheda intera.</li>
 *   <li><b>Un dato vale solo dove vuol dire qualcosa.</b> Un massimale di panca appeso al nuoto non
 *       è un dato, è un campo che qualcuno ha compilato perché era lì.</li>
 *   <li><b>Fuori intervallo è come illeggibile.</b> Un passo di 45 secondi al chilometro non arriva
 *       al database a farsi rifiutare da un vincolo che nessuna schermata sa spiegare.</li>
 * </ul>
 */
class WhatTheAthleteSaysAboutTheirLevelTest {

    @Test
    @DisplayName("il passo si scrive 5:30 e si tiene in secondi")
    void paceIsReadAsMinutesAndSeconds() {
        assertThat(running("5:30").level().paceOneKm()).isEqualTo(330);
        assertThat(running("4:05").level().paceOneKm()).isEqualTo(245);
        // Come lo si batte davvero: con l'apostrofo, con il punto, con uno spazio intorno.
        assertThat(running("4'05").level().paceOneKm()).isEqualTo(245);
        assertThat(running("4.05").level().paceOneKm()).isEqualTo(245);
        assertThat(running(" 5:30 ").level().paceOneKm()).isEqualTo(330);
    }

    @Test
    @DisplayName("e torna a schermo come lo si è scritto, con lo zero davanti ai secondi")
    void paceComesBackTheWayItIsWritten() {
        assertThat(running("4:05").level().oneKmAsWritten()).isEqualTo("4:05");
        assertThat(running("5:30").level().oneKmAsWritten()).isEqualTo("5:30");
        assertThat(AthleteDiscipline.Level.NOTHING_DECLARED.oneKmAsWritten()).isNull();
        assertThat(AthleteDiscipline.Level.NOTHING_DECLARED.fiveKmAsWritten()).isNull();
    }

    @Test
    @DisplayName("un passo illeggibile o impossibile è un passo non dichiarato, non un errore")
    void anUnreadablePaceIsSilence() {
        for (String typed : new String[] {"5:", "cinque e mezzo", "", "   ", "1:30", "20:00", "99"}) {
            assertThat(running(typed).level().paceOneKm())
                    .as("«" + typed + "» non è un passo, e non deve rifiutare la schermata")
                    .isNull();
        }
    }

    @Test
    @DisplayName("i massimali sono solo della forza, il passo solo di chi misura in chilometri")
    void eachFigureOnlyWhereItMeansSomething() {
        DisciplineChoice gym = new DisciplineChoice(SportType.STRENGTH);
        gym.setSelected(true);
        gym.setBestSquatKg("110");
        gym.setBestBenchKg("82,5");
        gym.setPaceOneKm("5:30");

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
        row.setPaceOneKm("3:40");
        row.setPaceFiveKm("4:15");

        AthleteDiscipline.Level level = row.toDiscipline().level();
        assertThat(level.paceOneKm()).isEqualTo(220);
        assertThat(level.paceFiveKm()).isEqualTo(255);

        // Il km secco senza i cinque e' il caso normale: lo sanno tutti, l'altro lo sa chi l'ha
        // misurato.
        DisciplineChoice onlyOne = new DisciplineChoice(SportType.RUNNING);
        onlyOne.setSelected(true);
        onlyOne.setPaceOneKm("3:40");
        assertThat(onlyOne.toDiscipline().level().paceFiveKm()).isNull();
        assertThat(onlyOne.toDiscipline().level().saysAnything()).isTrue();
    }

    private static AthleteDiscipline running(String pace) {
        DisciplineChoice row = new DisciplineChoice(SportType.RUNNING);
        row.setSelected(true);
        row.setPaceOneKm(pace);
        return row.toDiscipline();
    }
}
