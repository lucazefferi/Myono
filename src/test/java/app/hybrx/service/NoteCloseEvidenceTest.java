package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.BodyArea;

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

    @Test
    @DisplayName("le zone si trovano per parola, e le parole che vogliono dire altro non contano")
    void theAreasAreFoundByWord() {
        assertThat(BodyArea.namedIn(KNEE)).containsExactly(BodyArea.KNEE);
        assertThat(BodyArea.namedIn(SAID)).containsExactly(BodyArea.SHOULDER);
        assertThat(BodyArea.namedIn("Fascite plantare al piede sinistro")).containsExactly(BodyArea.ANKLE_FOOT);
        assertThat(BodyArea.namedIn("Ho anche corso in piedi tutto il giorno, I'm back")).isEmpty();
    }
}
