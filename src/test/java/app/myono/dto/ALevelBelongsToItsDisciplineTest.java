package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.SkillLevel;
import app.myono.model.SportType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il livello di «Cosa alleni», disciplina per disciplina (31/10, Luca: «passo sul km e sui 5 per corsa, le informazioni più
 * appropriate anche per gli altri sport ... il tempo per Hyrox ... livello principiante intermedio e avanzato per CrossFit
 * ... km medi a settimana per camminata e trekking, trail running come per corsa»): ogni dato resta alla disciplina che lo
 * chiede, e quello che non si legge vuol dire «non l'ha detto».
 */
class ALevelBelongsToItsDisciplineTest {

    private static DisciplineChoice row(SportType sport) {
        DisciplineChoice row = new DisciplineChoice(sport);
        row.setSelected(true);
        row.setYearsTraining(3);
        row.setPaceOneKm("4:30");
        row.setPaceFiveKm("5:00");
        row.setPaceHundredM("1:45");
        row.setHyroxFull("1:25:00");
        row.setHyroxHalf("45:00");
        row.setSkillLevel("ADVANCED");
        row.setBestSquatKg("100");
        return row;
    }

    @Test
    @DisplayName("ogni disciplina tiene il suo dato e nessun altro")
    void eachKeepsItsOwn() {
        AthleteDiscipline.Level trail = row(SportType.TRAIL).toDiscipline().level();
        assertThat(trail.paceOneKm()).as("il trail come la corsa").isEqualTo(270);
        assertThat(trail.paceFiveKm()).isEqualTo(300);
        assertThat(trail.paceHundredM()).isNull();

        AthleteDiscipline.Level swim = row(SportType.SWIMMING).toDiscipline().level();
        assertThat(swim.paceHundredM()).isEqualTo(105);
        assertThat(swim.paceOneKm()).as("il nuoto ha il passo sui 100 m, non sul km").isNull();

        AthleteDiscipline.Level hyrox = row(SportType.HYROX).toDiscipline().level();
        assertThat(hyrox.hyroxFull()).isEqualTo(5100);
        assertThat(hyrox.hyroxHalf()).isEqualTo(2700);
        assertThat(hyrox.skill()).isNull();

        assertThat(row(SportType.CROSSFIT).toDiscipline().level().skill()).isEqualTo(SkillLevel.ADVANCED);
        assertThat(row(SportType.OCR).toDiscipline().level().skill()).isEqualTo(SkillLevel.ADVANCED);

        AthleteDiscipline.Level walk = row(SportType.WALKING).toDiscipline().level();
        assertThat(walk.paceOneKm()).as("la camminata chiede i km a settimana, non il passo").isNull();
        assertThat(walk.yearsTraining()).as("gli anni, a tutte").isEqualTo(3);

        AthleteDiscipline.Level gym = row(SportType.STRENGTH).toDiscipline().level();
        assertThat(gym.bestSquatKg()).isEqualByComparingTo("100");
        assertThat(gym.hyroxFull()).isNull();
    }

    @Test
    @DisplayName("un tempo fuori scala o scritto male non si salva; un livello inventato nemmeno")
    void whatCannotBeReadIsNotSaid() {
        assertThat(DisciplineChoice.secondsBetween("0:20:00", 2700, 14400)).as("venti minuti per un Hyrox").isNull();
        assertThat(DisciplineChoice.secondsBetween("1:75:00", 2700, 14400)).as("settantacinque minuti").isNull();
        assertThat(DisciplineChoice.secondsBetween("un'ora", 2700, 14400)).isNull();
        assertThat(DisciplineChoice.secondsBetween("1:02:30", 2700, 14400)).isEqualTo(3750);
        assertThat(DisciplineChoice.secondsBetween("2:05", 40, 600)).isEqualTo(125);
        DisciplineChoice crossfit = row(SportType.CROSSFIT);
        crossfit.setSkillLevel("EXPERT");
        assertThat(crossfit.toDiscipline().level().skill()).isNull();
    }

    @Test
    @DisplayName("il coach legge il livello dichiarato, con le unità per esteso")
    void theCoachReadsIt() {
        assertThat(row(SportType.HYROX).toDiscipline().level().describe())
                .isEqualTo("3 years, HYROX best 1:25:00, half HYROX best 0:45:00");
        assertThat(row(SportType.SWIMMING).toDiscipline().level().describe()).isEqualTo("3 years, 1:45/100 m swimming");
        assertThat(AthleteDiscipline.Level.NOTHING_DECLARED.describe()).isNull();
    }
}
