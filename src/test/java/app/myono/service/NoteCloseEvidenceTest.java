package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.BodyArea;

/**
 * Una nota si propone chiusa solo per quello che l'atleta ha appena detto di lei.
 *
 * <p>Il caso vero, 23/10: «la spalla dx sta gradualmente guarendo» e il coach proponeva di chiudere la nota sul
 * crociato e sul menisco del ginocchio.
 */
class NoteCloseEvidenceTest {

    private static final String KNEE = "Ho operato il crociato anteriore del ginocchio destro nel 2009, lesionato"
            + " menisco mediale nel 2022";
    private static final String SHOULDER = "Dolore alla spalla destra nelle spinte sopra la testa";
    private static final String SAID = "La spalla dx sta gradualmente guarendo, ho ricominciato a fare le spinte con"
            + " manubri su panca inclinata con carico ridotto";

    @Test
    @DisplayName("il caso della cattura: parla di spalla, la nota è sul ginocchio")
    void theShoulderDoesNotCloseTheKnee() {
        assertThat(NoteCloseEvidence.refusal(KNEE, SAID)).contains(NoteCloseEvidence.ANOTHER_AREA);
    }

    @Test
    @DisplayName("e nemmeno la nota sulla spalla: sta guarendo, non è guarita")
    void healingIsNotHealed() {
        assertThat(NoteCloseEvidence.refusal(SHOULDER, SAID)).contains(NoteCloseEvidence.STILL_HEALING);
        assertThat(NoteCloseEvidence.refusal(SHOULDER, "la spalla va molto meglio"))
                .contains(NoteCloseEvidence.STILL_HEALING);
        assertThat(NoteCloseEvidence.refusal(SHOULDER, "la spalla è quasi guarita"))
                .contains(NoteCloseEvidence.STILL_HEALING);
        assertThat(NoteCloseEvidence.refusal(SHOULDER, "la spalla non è ancora guarita del tutto"))
                .contains(NoteCloseEvidence.STILL_HEALING);
    }

    @Test
    @DisplayName("quello che è passato si chiude")
    void whatIsGoneCloses() {
        assertThat(NoteCloseEvidence.refusal(SHOULDER, "la spalla è guarita, non mi fa più male")).isEmpty();
        assertThat(NoteCloseEvidence.refusal(SHOULDER, "Spalla a posto: è passato tutto, va meglio che mai e"
                + " non la sento più")).isEmpty();
        assertThat(NoteCloseEvidence.refusal(KNEE, "il ginocchio è guarito, la spalla invece va meglio"))
                .as("il miglioramento è della spalla, non del ginocchio")
                .isEmpty();
    }

    @Test
    @DisplayName("quello che non sa leggere lo lascia al sì dell'atleta")
    void whatItCannotReadPasses() {
        assertThat(NoteCloseEvidence.refusal(KNEE, "è passato, puoi toglierla")).as("nessuna zona detta").isEmpty();
        assertThat(NoteCloseEvidence.refusal("Lavoro su turni di notte", "non lavoro più di notte")).isEmpty();
        assertThat(NoteCloseEvidence.refusal(KNEE, null)).isEmpty();
    }

    private static final String BOTH = "Dolore alla spalla destra nelle spinte e al ginocchio destro in discesa";

    /**
     * Il caso di Luca del 31/10 (DA-FARE §54): una nota con spalla e ginocchio, e la chiusura proposta per il ginocchio solo.
     * Il controllo rifiutava solo zone del tutto diverse, e la spalla se ne andava con il ginocchio.
     */
    @Test
    @DisplayName("una nota con spalla e ginocchio non si chiude per il ginocchio solo")
    void aNoteWithTwoZonesIsNotClosedForOne() {
        assertThat(NoteCloseEvidence.refusal(BOTH, "Segna te il ginocchio guarito"))
                .contains(NoteCloseEvidence.PARTLY);
        assertThat(NoteCloseEvidence.refusal(BOTH, "È passato solo il ginocchio, la spalla ancora fa lievemente male"))
                .contains(NoteCloseEvidence.PARTLY);
        assertThat(NoteCloseEvidence.refusal(BOTH, "il ginocchio sta migliorando"))
                .as("nessuna delle due passata").contains(NoteCloseEvidence.STILL_HEALING);
        assertThat(NoteCloseEvidence.refusal(BOTH, "spalla e ginocchio sono guariti")).isEmpty();
    }

    @Test
    @DisplayName("«ancora fa male» non è passato, anche senza «va meglio»")
    void stillHurtingIsNotGone() {
        assertThat(NoteCloseEvidence.refusal(SHOULDER, "la spalla ancora fa lievemente male"))
                .contains(NoteCloseEvidence.STILL_HEALING);
        assertThat(NoteCloseEvidence.refusal(SHOULDER, "la spalla mi fa ancora male")).contains(NoteCloseEvidence.STILL_HEALING);
    }

    /** Per un infortunio o un dolore dalla chat (04/11) non basta che non dica «va meglio»: deve dirlo passato. */
    @Test
    @DisplayName("«guarito» lo deve dire l'atleta, per quella zona")
    void healedIsTheirWord() {
        java.util.Set<BodyArea> knee = java.util.EnumSet.of(BodyArea.KNEE);
        assertThat(NoteCloseEvidence.saysItPassed(knee, "Segna te il ginocchio guarito")).isTrue();
        assertThat(NoteCloseEvidence.saysItPassed(knee, "il ginocchio non mi fa più male")).isTrue();
        assertThat(NoteCloseEvidence.saysItPassed(knee, "è passato")).as("senza zone, il messaggio intero").isTrue();
        assertThat(NoteCloseEvidence.saysItPassed(knee, "segna l'infortunio al ginocchio")).isFalse();
        assertThat(NoteCloseEvidence.saysItPassed(knee, "la spalla è guarita, il ginocchio così così")).isFalse();
        assertThat(NoteCloseEvidence.saysItPassed(knee, null)).isFalse();
    }

    @Test
    @DisplayName("le zone si trovano per parola, e le parole che vogliono dire altro non contano")
    void theAreasAreFoundByWord() {
        assertThat(BodyArea.namedIn(KNEE)).containsExactly(BodyArea.KNEE);
        assertThat(BodyArea.namedIn(SAID)).containsExactly(BodyArea.SHOULDER);
        assertThat(BodyArea.namedIn("Fascite plantare al piede sinistro")).containsExactly(BodyArea.ANKLE_FOOT);
        assertThat(BodyArea.namedIn("Ho anche corso in piedi tutto il giorno, I'm back")).isEmpty();
    }
}
