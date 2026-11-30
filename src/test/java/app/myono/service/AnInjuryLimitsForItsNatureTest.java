package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AthleteInjury;
import app.myono.model.BodyArea;
import app.myono.model.InjuryNature;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * Un infortunio limita per i giorni della sua natura (30/11, DA-FARE §115 C). Luca: <i>«un'operazione al crociato anteriore
 * almeno 90 giorni, fratture semplici 30, strappi muscolari 15, questioni neurologiche o altro dobbiamo essere molto
 * prudenti»</i>, contati dal giorno dell'infortunio. Fino ad allora limitava finché l'atleta non lo segnava guarito: Roberto,
 * con un'ernia L5-S1 e le spalle, *«addio»*.
 */
class AnInjuryLimitsForItsNatureTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

    private static AthleteInjury read(String name, int daysAgo, InjuryNature nature) {
        AthleteInjury injury = new AthleteInjury(ATHLETE, name, TODAY.minusDays(daysAgo), null);
        injury.readCheckInterval((short) 7, nature, AthleteInjury.fingerprintOf(name, null));
        injury.recordedAt(TODAY.minusDays(daysAgo).atStartOfDay(InjuryWindow.ROME).toInstant());
        return injury;
    }

    @Test
    @DisplayName("una tendinopatia limita 20 giorni, un crociato operato 90; non letta, la più prudente")
    void theDaysOfItsNature() {
        assertThat(InjuryWindow.stillLimits(read("Tendinopatia rotulea destra", 19, InjuryNature.TENDINOPATHY), List.of(),
                TODAY)).isTrue();
        assertThat(InjuryWindow.stillLimits(read("Tendinopatia rotulea destra", 20, InjuryNature.TENDINOPATHY), List.of(),
                TODAY)).as("dal ventesimo giorno, con attenzione").isFalse();
        assertThat(InjuryWindow.stillLimits(read("Crociato operato", 60, InjuryNature.ACL_SURGERY), List.of(), TODAY))
                .isTrue();
        AthleteInjury unread = new AthleteInjury(ATHLETE, "Ernia L5 S1", TODAY.minusDays(60), null);
        assertThat(unread.nature()).isEqualTo(InjuryNature.NEUROLOGICAL_OR_OTHER);
        assertThat(InjuryWindow.stillLimits(unread, List.of(), TODAY)).as("90 giorni, finché non è letta").isTrue();
        assertThat(InjuryNature.MUSCLE_TEAR.days()).isEqualTo(15);
        assertThat(InjuryNature.SIMPLE_FRACTURE.days()).isEqualTo(30);
        assertThat(InjuryNature.MENISCUS_SURGERY.days()).isEqualTo(60);
    }

    /**
     * Un infortunio vecchio registrato oggi limita per i giorni della sua natura da oggi (revisione del 30/11, Luca: «se io
     * registro che ho avuto un infortunio grave al gomito e non posso fare certi esercizi, il modello dovrebbe capirlo»).
     */
    @Test
    void anOldInjuryWrittenTodayLimitsFromToday() {
        AthleteInjury elbow = read("Lussazione del gomito", 1000, InjuryNature.SIMPLE_FRACTURE);
        elbow.recordedAt(TODAY.minusDays(2).atTime(12, 0).atZone(InjuryWindow.ROME).toInstant());

        assertThat(InjuryWindow.stillLimits(elbow, List.of(), TODAY)).isTrue();
        elbow.recordedAt(TODAY.minusDays(40).atTime(12, 0).atZone(InjuryWindow.ROME).toInstant());
        assertThat(InjuryWindow.stillLimits(elbow, List.of(), TODAY)).as("registrato da più dei suoi 30 giorni").isFalse();
    }

    @Test
    @DisplayName("un dolore nuovo nella sua zona fa ripartire il conto; uno altrove no")
    void aNewPainThereStartsAgain() {
        AthleteInjury knee = read("Tendinopatia al ginocchio destro", 25, InjuryNature.TENDINOPATHY);
        PainReport kneeAgain = new PainReport(BodyArea.KNEE, BodyArea.Side.RIGHT, 4, TODAY.minusDays(5),
                TODAY.minusDays(5).atStartOfDay(InjuryWindow.ROME).toInstant());
        PainReport elsewhere = new PainReport(BodyArea.SHOULDER, BodyArea.Side.LEFT, 4, TODAY.minusDays(5),
                TODAY.minusDays(5).atStartOfDay(InjuryWindow.ROME).toInstant());

        assertThat(InjuryWindow.stillLimits(knee, List.of(elsewhere), TODAY)).isFalse();
        assertThat(InjuryWindow.stillLimits(knee, List.of(kneeAgain), TODAY)).isTrue();
    }

    @Test
    @DisplayName("il coach lo legge: la natura, e oltre i suoi giorni «da allenare con attenzione», non da girarci intorno")
    void theCoachIsTold() {
        StringBuilder text = new StringBuilder();
        OpenInjuries.appendTo(text, List.of(read("Tendinopatia rotulea destra", 30, InjuryNature.TENDINOPATHY),
                read("Crociato operato", 10, InjuryNature.ACL_SURGERY)), List.of(), TODAY);

        String said = text.toString();
        assertThat(said).contains("kind: tendinopathy; ALREADY EXPLAINED; PAST THE USUAL RECOVERY FOR ITS KIND (20 days)")
                .contains("kind: acl surgery; ALREADY EXPLAINED\n").contains("except the ones PAST THE USUAL RECOVERY");
    }

    /**
     * Dalla revisione del 30/11: una lettura di prima, senza la natura, faceva tornare la cadenza a sette giorni, e una
     * frattura letta a 28 si richiedeva subito. La cadenza resta la sua finché la natura non si legge; la natura non letta non
     * si dice al coach.
     */
    @Test
    @DisplayName("una lettura di prima della natura tiene la sua cadenza, si rilegge una volta, e la natura non si dice")
    void aReadingFromBeforeKeepsItsCadence() {
        AthleteInjury fracture = new AthleteInjury(ATHLETE, "Frattura del perone", TODAY.minusDays(10), null);
        fracture.readCheckInterval((short) 28, AthleteInjury.fingerprintOf("Frattura del perone", null));

        assertThat(fracture.checkEvery(7)).isEqualTo(28);
        assertThat(fracture.checkIntervalIsCurrent()).as("si rilegge, per la natura").isFalse();
        assertThat(fracture.natureIsRead()).isFalse();
        StringBuilder text = new StringBuilder();
        OpenInjuries.appendTo(text, List.of(fracture), List.of(), TODAY);
        assertThat(text.toString()).doesNotContain("kind:");
    }

    @Test
    @DisplayName("un dolore al ginocchio destro non fa ripartire il conto del sinistro")
    void theOtherSideDoesNotStartAgain() {
        AthleteInjury left = read("Tendinopatia ginocchio sinistro", 25, InjuryNature.TENDINOPATHY);
        left.locate(BodyArea.KNEE, BodyArea.Side.LEFT);
        PainReport right = new PainReport(BodyArea.KNEE, BodyArea.Side.RIGHT, 4, TODAY.minusDays(2),
                TODAY.minusDays(2).atStartOfDay(InjuryWindow.ROME).toInstant());
        assertThat(InjuryWindow.stillLimits(left, List.of(right), TODAY)).isFalse();
    }
}
