package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.BodyArea;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

/**
 * Un dolore e le sedute dei prossimi sette giorni (05/10): solo dove la zona c'entra, e con le fasce della
 * letteratura. Luca: <i>«se ti dico mi fa male il polso ma io ho una corsa tutta la settimana è inutile che ti dico
 * di abbassare i chilometri»</i>.
 */
class PainAdaptationTest {

    /** Lunedì 05/10/2026. */
    private static final LocalDate MON = LocalDate.of(2026, 10, 5);

    private static PainAdaptation.Planned run(LocalDate day, SessionKind kind, String km) {
        return new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING, kind, day, new BigDecimal(km), null);
    }

    private static PainAdaptation.Planned other(SportType sport, LocalDate day, String km, Integer minutes) {
        return new PainAdaptation.Planned(UUID.randomUUID(), sport, null, day, km == null ? null : new BigDecimal(km),
                minutes == null ? null : minutes.shortValue());
    }

    @Test
    @DisplayName("il polso e una settimana di corsa: niente da cambiare")
    void aWristDoesNotTouchTheRuns() {
        List<PainAdaptation.Planned> week = List.of(run(MON, SessionKind.EASY_RUN, "8"),
                run(MON.plusDays(2), SessionKind.QUALITY, "10"), run(MON.plusDays(5), SessionKind.LONG_RUN, "18"));

        assertThat(PainAdaptation.rows(BodyArea.WRIST, 6, MON, week)).isEmpty();
    }

    @Test
    @DisplayName("polpaccio 4/10: ogni corsa il 20% in meno, le ripetute anche a ritmo facile; la palestra e la gara restano")
    void aModeratePainShortensWhatLoadsTheArea() {
        PainAdaptation.Planned easy = run(MON.plusDays(1), SessionKind.EASY_RUN, "10");
        PainAdaptation.Planned intervals = run(MON.plusDays(2), SessionKind.QUALITY, "7");
        PainAdaptation.Planned gym = other(SportType.STRENGTH, MON.plusDays(3), null, 60);
        PainAdaptation.Planned race = run(MON.plusDays(6), SessionKind.RACE, "21.1");

        List<PainAdaptation.Row> rows = PainAdaptation.rows(BodyArea.CALF, 4, MON, List.of(easy, intervals, gym, race));

        assertThat(rows).extracting(row -> row.session().id()).containsExactly(easy.id(), intervals.id());
        assertThat(rows.get(0).reduce().op()).isEqualTo("SHORTEN");
        assertThat(rows.get(0).reduce().km()).isEqualByComparingTo("8");
        assertThat(rows.get(0).drop()).as("da 3 a 5 non si toglie niente").isNull();
        assertThat(rows.get(0).why()).isEqualTo("pain.why.moderate");
        assertThat(rows.get(1).reduce().km()).as("7 x 0,8 = 5,6, in giù al mezzo chilometro").isEqualByComparingTo("5.5");
        assertThat(rows.get(1).why()).isEqualTo("pain.why.moderateHard");
    }

    @Test
    @DisplayName("polpaccio 6/10: nei primi tre giorni togliere o fare metà; dopo, il 20% in meno")
    void aSeverePainOffersToDropTheFirstThreeDays() {
        PainAdaptation.Planned tomorrow = run(MON.plusDays(1), SessionKind.EASY_RUN, "9");
        PainAdaptation.Planned thirdDay = run(MON.plusDays(2), SessionKind.QUALITY, "8");
        PainAdaptation.Planned fourthDay = run(MON.plusDays(3), SessionKind.EASY_RUN, "10");

        List<PainAdaptation.Row> rows = PainAdaptation.rows(BodyArea.CALF, 6, MON,
                List.of(tomorrow, thirdDay, fourthDay));

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).drop().op()).isEqualTo("DROP");
        assertThat(rows.get(0).reduce().km()).as("metà di 9, in giù al mezzo chilometro").isEqualByComparingTo("4.5");
        assertThat(rows.get(0).why()).isEqualTo("pain.why.severeEarly");
        assertThat(rows.get(1).drop()).as("il terzo giorno è ancora nelle 72 ore").isNotNull();
        assertThat(rows.get(2).drop()).as("il quarto no").isNull();
        assertThat(rows.get(2).reduce().km()).isEqualByComparingTo("8");
        assertThat(rows.get(2).why()).isEqualTo("pain.why.severeLater");
    }

    @Test
    @DisplayName("da 1 a 2 ci si allena come previsto, e oltre i sette giorni non si guarda")
    void aMildPainAndTheEighthDayChangeNothing() {
        assertThat(PainAdaptation.rows(BodyArea.KNEE, 2, MON, List.of(run(MON, SessionKind.EASY_RUN, "8")))).isEmpty();
        assertThat(PainAdaptation.rows(BodyArea.KNEE, 5, MON, List.of(run(MON.plusDays(7), SessionKind.EASY_RUN, "8"))))
                .isEmpty();
        assertThat(PainAdaptation.rows(BodyArea.KNEE, 5, MON, List.of(run(MON.minusDays(1), SessionKind.EASY_RUN, "8"))))
                .as("ieri è passato").isEmpty();
    }

    @Test
    @DisplayName("la spalla tocca il nuoto e non la corsa; un Hyrox a minuti si accorcia ai cinque minuti")
    void eachDisciplineLoadsItsOwnAreas() {
        PainAdaptation.Planned swim = other(SportType.SWIMMING, MON.plusDays(1), "2.5", null);
        PainAdaptation.Planned run = run(MON.plusDays(2), SessionKind.EASY_RUN, "8");
        PainAdaptation.Planned hyrox = other(SportType.HYROX, MON.plusDays(4), null, 62);

        List<PainAdaptation.Row> rows = PainAdaptation.rows(BodyArea.SHOULDER, 4, MON, List.of(swim, run, hyrox));

        assertThat(rows).extracting(row -> row.session().id()).containsExactly(swim.id(), hyrox.id());
        assertThat(rows.get(0).reduce().km()).isEqualByComparingTo("2");
        assertThat(rows.get(1).reduce().op()).isEqualTo("SHORTEN_MIN");
        assertThat(rows.get(1).reduce().expectedMin()).isEqualTo(62);
        assertThat(rows.get(1).reduce().min()).as("62 x 0,8 = 49,6, in giù ai cinque").isEqualTo(45);
        assertThat(PainAdaptation.rows(BodyArea.QUADS, 4, MON, List.of(swim))).as("il nuoto non carica il quadricipite")
                .isEmpty();
    }

    @Test
    @DisplayName("una seduta senza km né minuti si può togliere, non ridurre; con niente da fare non è una riga")
    void aSessionWithoutAMeasureCanOnlyBeDropped() {
        PainAdaptation.Planned bare = other(SportType.RUNNING, MON, null, null);

        assertThat(PainAdaptation.rows(BodyArea.CALF, 4, MON, List.of(bare))).isEmpty();
        List<PainAdaptation.Row> severe = PainAdaptation.rows(BodyArea.CALF, 7, MON, List.of(bare));
        assertThat(severe).hasSize(1);
        assertThat(severe.get(0).reduce()).isNull();
        assertThat(severe.get(0).drop()).isNotNull();
        assertThat(PainAdaptation.reduced(other(SportType.RUNNING, MON, "0.5", null), PainAdaptation.MODERATE_KEEPS))
                .as("mezzo chilometro meno il 20% non è una corsa").isNull();
    }

    @Test
    @DisplayName("la palestra aspetta il lotto 2, e un corso o «altro» non caricano niente che si sappia")
    void theGymAndTheUnknownAreLeftAlone() {
        assertThat(PainAdaptation.loadedBy(SportType.STRENGTH)).isEmpty();
        assertThat(PainAdaptation.loadedBy(SportType.TRAINING)).isEmpty();
        assertThat(PainAdaptation.loadedBy(SportType.OTHER)).isEmpty();
        assertThat(PainAdaptation.loadedBy(SportType.HYROX)).containsExactlyInAnyOrder(BodyArea.values());
    }

    @Test
    @DisplayName("da 7 in su, o gonfio, o che fa male da fermo: il messaggio dice di farlo vedere")
    void aStrongPainSendsToADoctor() {
        assertThat(PainAdaptation.seeSomeone(6, false)).isFalse();
        assertThat(PainAdaptation.seeSomeone(7, false)).isTrue();
        assertThat(PainAdaptation.seeSomeone(3, true)).isTrue();
    }

    @Test
    @DisplayName("i giorni di palestra dei sette, perché la proposta li nomini invece di tacerli")
    void theGymDaysAreNamed() {
        List<PainAdaptation.Planned> week = List.of(other(SportType.STRENGTH, MON.plusDays(1), null, 60),
                other(SportType.STRENGTH, MON.plusDays(1), null, 30), run(MON.plusDays(2), SessionKind.EASY_RUN, "8"),
                other(SportType.STRENGTH, MON.plusDays(7), null, 60));

        assertThat(PainAdaptation.gymDays(MON, week)).containsExactly(MON.plusDays(1));
    }
}
