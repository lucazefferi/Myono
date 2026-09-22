package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un tempo si legge come lo scrive una persona, o il risultato si perde.
 *
 * <p>Questo modulo si compila <b>la sera di una gara</b>, con il telefono in mano e la testa
 * altrove. Chi scrive {@code 1:42:07} e viene respinto perché il campo voleva i secondi non
 * riprova: il risultato non esiste più, e l'avviso in home si spegne da solo dopo tre giorni senza
 * che nessuno sappia perché non è stato registrato.
 *
 * <p>Quindi si accettano tutte le forme in cui la gente lo scrive, e <b>illeggibile vuol dire «non
 * l'ha detto»</b> — mai un errore che rifiuta l'intero modulo. È la stessa scelta di
 * {@code PlanSaveForm} e del livello dichiarato.
 */
class ATimeIsWrittenTheWayPeopleWriteItTest {

    @Test
    @DisplayName("ore, minuti e secondi, con i separatori che si usano davvero")
    void everyWayPeopleWriteATime() {
        assertThat(Durations.secondsFrom("1:42:07")).isEqualTo(6127);
        assertThat(Durations.secondsFrom("1h42")).isEqualTo(6120);
        assertThat(Durations.secondsFrom("42:07")).isEqualTo(2527);
        assertThat(Durations.secondsFrom("42.07")).isEqualTo(2527);
        assertThat(Durations.secondsFrom(" 1:42:07 ")).isEqualTo(6127);
    }

    @Test
    @DisplayName("un numero solo sono minuti, perché è così che si dice quanto è durata")
    void abareNumberIsMinutes() {
        // 95 secondi non è il tempo di nessuna gara, e leggerlo così darebbe un numero assurdo
        // senza che niente se ne accorga.
        assertThat(Durations.secondsFrom("95")).isEqualTo(95 * 60);
        assertThat(Durations.secondsFrom("30")).isEqualTo(1800);
    }

    @Test
    @DisplayName("illeggibile o impossibile è silenzio, non un errore")
    void anUnreadableTimeIsSilence() {
        for (String typed : new String[] {"", "   ", "un'ora e mezza", "abc", "1:2:3:4", "0"}) {
            assertThat(Durations.secondsFrom(typed))
                    .as("«" + typed + "» non deve rifiutare il modulo")
                    .isNull();
        }
    }

    @Test
    @DisplayName("e torna a schermo com'era, con le ore solo quando ci sono")
    void itComesBackTheWayItWasWritten() {
        assertThat(Durations.asWritten(6127)).isEqualTo("1:42:07");
        assertThat(Durations.asWritten(2527)).isEqualTo("42:07");
        // Sotto l'ora niente "0:": un 42:07 scritto "0:42:07" si legge come un tempo diverso.
        assertThat(Durations.asWritten(1800)).isEqualTo("30:00");
        assertThat(Durations.asWritten(null)).isNull();
    }

    @Test
    @DisplayName("e ciò che si scrive si rilegge identico")
    void whatIsWrittenIsReadBack() {
        for (String typed : new String[] {"1:42:07", "42:07", "3:00:00"}) {
            assertThat(Durations.asWritten(Durations.secondsFrom(typed)))
                    .as("andata e ritorno di «" + typed + "»")
                    .isEqualTo(typed);
        }
        // Le ore a zero non si riscrivono: "0:42:07" e "42:07" sono lo stesso tempo, e la seconda
        // e' quella che si legge senza contare i due punti.
        assertThat(Durations.asWritten(Durations.secondsFrom("0:42:07"))).isEqualTo("42:07");
    }
}
