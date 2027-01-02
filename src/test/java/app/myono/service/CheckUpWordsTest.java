package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.BodyArea;

/**
 * «Come stai oggi?» del check-up si legge in Java (03/11): un dolore con la zona, un cambio di programma con il giorno,
 * e nient'altro che parole. Le frasi sono quelle del mock di Luca e quelle che lo sbaglierebbero: «ho dormito male» è il
 * sonno, «nessun dolore» non è un dolore, «non riesco a piegare il ginocchio» non è un giorno da spostare.
 */
class CheckUpWordsTest {

    /** Sabato 26 settembre 2026. */
    private static final LocalDate SATURDAY = LocalDate.of(2026, 9, 26);

    @Test
    @DisplayName("«mi fa male il ginocchio destro»: un dolore, la zona e il lato")
    void aPainWithItsZone() {
        CheckUpWords.Read read = CheckUpWords.read("Mi fa male il ginocchio destro quando scendo le scale", SATURDAY);
        assertThat(read.pain()).isTrue();
        assertThat(read.zones()).containsExactly(BodyArea.KNEE);
        assertThat(read.side()).isEqualTo(BodyArea.Side.RIGHT);
        assertThat(read.plans()).isFalse();
    }

    @Test
    @DisplayName("«domani non riesco ad allenarmi, ho un impegno»: un cambio di programma, domani")
    void aChangeOfPlansWithItsDay() {
        CheckUpWords.Read read = CheckUpWords.read("Domani non riesco ad allenarmi, ho un impegno", SATURDAY);
        assertThat(read.plans()).isTrue();
        assertThat(read.pain()).isFalse();
        assertThat(read.day()).isEqualTo(SATURDAY.plusDays(1));
        assertThat(CheckUpWords.read("Giovedì salto la corsa", SATURDAY).day())
                .as("un giorno per nome è il prossimo").isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(CheckUpWords.read("oggi non posso", SATURDAY).plans()).isTrue();
    }

    @Test
    @DisplayName("le frasi che non sono un dolore, né un cambio di programma")
    void whatIsNeither() {
        for (String words : new String[] {"Ho dormito male, poco più di cinque ore", "Nessun dolore oggi, tutto bene",
                "Il ginocchio non mi fa più male", "Mi sento gonfio dopo la cena", "Ginocchio a posto"}) {
            CheckUpWords.Read read = CheckUpWords.read(words, SATURDAY);
            assertThat(read.pain()).as(words).isFalse();
            assertThat(read.plans()).as(words).isFalse();
            assertThat(read.onlyWords()).as(words).isTrue();
        }
    }

    @Test
    @DisplayName("un dolore senza zona si chiede dove; «schiena» ne nomina due; gonfio vale con la zona")
    void theEdges() {
        assertThat(CheckUpWords.read("Ho un fastidio strano", SATURDAY).painWithoutZone()).isTrue();
        assertThat(CheckUpWords.read("La schiena mi fa male", SATURDAY).zones())
                .isEqualTo(Set.of(BodyArea.UPPER_BACK, BodyArea.LOWER_BACK));
        assertThat(CheckUpWords.read("Caviglia sinistra gonfia", SATURDAY).zones()).containsExactly(BodyArea.ANKLE_FOOT);
        CheckUpWords.Read bend = CheckUpWords.read("Non riesco a piegare il ginocchio, mi fa male", SATURDAY);
        assertThat(bend.pain()).isTrue();
        assertThat(bend.plans()).as("non è un giorno da spostare").isFalse();
        assertThat(CheckUpWords.read("My left calf hurts", SATURDAY).zones()).containsExactly(BodyArea.CALF);
    }

    /** 02/01, Davide: «Ho scritto che ho la febbre [...] che venga considerato abbassando la condizione». */
    @Test
    @DisplayName("la febbre: detta, negata, passata, di un altro; e l'ultima volta che se ne parla decide")
    void aFever() {
        for (String words : new String[] {"Ho la febbre", "ho la FEBBRE!", "Ho 38 di febbre", "Non sto bene, ho la febbre", "febbre",
                "Mi è venuta la febbre stanotte", "ho l'influenza", "Sono influenzato", "Nessun dolore ma ho un po' di febbre",
                "Senza forze, febbre", "Non sto bene ho la febbre", "Non ho dolori ma ho la febbre",
                "I have a fever", "I've got the flu", "Ieri avevo la febbre e ho ancora la febbre",
                "Non ho più la febbre\nHo di nuovo la febbre a 38"}) {
            assertThat(CheckUpWords.fever(words)).as(words).isTrue();
        }
        for (String words : new String[] {"Non ho la febbre", "non ho più la febbre", "Non credo di avere la febbre", "niente febbre",
                "Ieri avevo la febbre", "La febbre è passata", "La febbre mi è passata", "Mio figlio ha la febbre", "Sono senza febbre",
                "La musica influenza il mio umore", "no fever", "I don't have a fever", "Non mi sembra di avere la febbre", "The fever is gone", "Ho la febbre\nNon ho più la febbre", "", null}) {
            assertThat(CheckUpWords.fever(words)).as(words).isFalse();
        }
    }
}
