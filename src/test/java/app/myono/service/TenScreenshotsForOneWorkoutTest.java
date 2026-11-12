package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.UploadedImage;

/**
 * <b>Dieci screenshot dal «+» dei grafici di un allenamento, cinque in chat</b> (Luca, 13/10: <i>«Alza limite upload foto
 * nei grafici a 10 ma segnati che sta solo per utenti premium»</i>). Il tetto della chat resta cinque: ogni immagine e'
 * nel prompt, e «guarda questa» non ne chiede dieci. Dal «+» si caricano le schermate di un allenamento solo - il
 * riepilogo, i giri, il battito, i parziali - e dieci per tutti finche' l'abbonamento e' un segnaposto (DA-FARE §41).
 */
class TenScreenshotsForOneWorkoutTest {

    private static List<UploadedImage> screens(int how) {
        return Collections.nCopies(how, new UploadedImage("image/jpeg", new byte[] {1, 2, 3}));
    }

    @Test
    @DisplayName("dal «+» passano dieci screenshot, e l'undicesimo si rifiuta con la sua frase")
    void tenFromTheChartsPlus() {
        UUID onto = UUID.randomUUID();
        APhotoAloneIsNotReadForNotesTest fixture = new APhotoAloneIsNotReadForNotesTest();
        UUID athlete = fixture.athlete();
        UUID conversation = fixture.conversationId();

        assertThat(fixture.service().ask(athlete, conversation, "Ecco i dati", screens(10), null, false, onto)
                .messageKey()).as("dieci passano").isNotEqualTo("photo.read.error.tooManyWorkout");
        assertThat(fixture.service().ask(athlete, conversation, "Ecco i dati", screens(11), null, false, onto)
                .messageKey()).isEqualTo("photo.read.error.tooManyWorkout");
    }

    @Test
    @DisplayName("in chat restano cinque")
    void fiveInTheChat() {
        APhotoAloneIsNotReadForNotesTest fixture = new APhotoAloneIsNotReadForNotesTest();
        assertThat(fixture.service().ask(fixture.athlete(), fixture.conversationId(), "Guarda", screens(6), null, true, null)
                .messageKey()).isEqualTo("photo.read.error.tooMany");
        assertThat(fixture.service().ask(fixture.athlete(), fixture.conversationId(), "Guarda", screens(5), null, true, null)
                .messageKey()).isNotEqualTo("photo.read.error.tooMany");
    }
}
