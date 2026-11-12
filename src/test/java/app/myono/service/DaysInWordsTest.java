package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SupportedLanguage;

/**
 * Luca, 28/10, con la carta «Hybrx dice» del mercoledì: <i>«Basta menzionare le date numeriche, deve dire martedì
 * mercoledì giovedì ecc e se si riferisce a giorni della sett prima o dopo deve dire esempio martedì scorso, giovedì
 * prossimo, per le date più lontane esempio mercoledì 12 dicembre ecc»</i>.
 */
class DaysInWordsTest {

    /** Mercoledì 28 ottobre 2026, il giorno della cattura. */
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 10, 28);
    private static final SupportedLanguage IT = SupportedLanguage.ITALIAN;

    @Test
    @DisplayName("i giorni come li dice l'atleta: oggi, ieri, domani, il giorno, «scorso», «prossimo», e lontano il mese")
    void eachDayHasItsWords() {
        assertThat(DaysInWords.phrase(WEDNESDAY, WEDNESDAY, IT)).isEqualTo("oggi");
        assertThat(DaysInWords.phrase(WEDNESDAY.minusDays(1), WEDNESDAY, IT)).isEqualTo("ieri");
        assertThat(DaysInWords.phrase(WEDNESDAY.plusDays(1), WEDNESDAY, IT)).isEqualTo("domani");
        assertThat(DaysInWords.phrase(LocalDate.of(2026, 10, 26), WEDNESDAY, IT)).isEqualTo("lunedì");
        assertThat(DaysInWords.phrase(LocalDate.of(2026, 11, 1), WEDNESDAY, IT)).as("la domenica di questa settimana")
                .isEqualTo("domenica");
        assertThat(DaysInWords.phrase(LocalDate.of(2026, 10, 20), WEDNESDAY, IT)).isEqualTo("martedì scorso");
        assertThat(DaysInWords.phrase(LocalDate.of(2026, 10, 25), WEDNESDAY, IT)).isEqualTo("domenica scorsa");
        assertThat(DaysInWords.phrase(LocalDate.of(2026, 11, 5), WEDNESDAY, IT)).isEqualTo("giovedì prossimo");
        assertThat(DaysInWords.phrase(LocalDate.of(2026, 11, 8), WEDNESDAY, IT)).isEqualTo("domenica prossima");
        assertThat(DaysInWords.phrase(LocalDate.of(2026, 12, 12), WEDNESDAY, IT)).isEqualTo("sabato 12 dicembre");
        assertThat(DaysInWords.phrase(LocalDate.of(2026, 10, 12), WEDNESDAY, IT)).isEqualTo("lunedì 12 ottobre");
        assertThat(DaysInWords.phrase(LocalDate.of(2027, 6, 15), WEDNESDAY, IT)).as("oltre sei mesi, l'anno")
                .endsWith(" 15 giugno 2027");
        assertThat(DaysInWords.phrase(LocalDate.of(2026, 11, 5), WEDNESDAY, SupportedLanguage.ENGLISH))
                .isEqualTo("next Thursday");
    }

    @Test
    @DisplayName("la risposta della cattura, riscritta: «del 26/10» diventa «di lunedì»")
    void theAnswerOfTheCaptureIsRewritten() {
        String written = "Il trail del 26/10 e la Spinta del 27/10 sono fatti; la corsa e la forza del 29/10, più la "
                + "forza del 31/10, coprono ciò che resta. Il 10 km del 01/11 è vicino: non usare i 6 km del 29/10.";
        assertThat(DaysInWords.inWords(written, WEDNESDAY, IT)).isEqualTo("Il trail di lunedì e la Spinta di ieri sono "
                + "fatti; la corsa e la forza di domani, più la forza di sabato, coprono ciò che resta. Il 10 km di "
                + "domenica è vicino: non usare i 6 km di domani.");
    }

    @Test
    @DisplayName("la regola di prima («giovedì 29/10»), le date intere e quelle lontane; all'inizio della frase la maiuscola")
    void theOldShapeAndTheFarDays() {
        assertThat(DaysInWords.inWords("Giovedì 29/10 corri, poi martedì 03/11 forza.", WEDNESDAY, IT))
                .isEqualTo("Domani corri, poi martedì prossimo forza.");
        assertThat(DaysInWords.inWords("La seduta (lunedì 12/10) era lunga.", WEDNESDAY, IT))
                .isEqualTo("La seduta (lunedì 12 ottobre) era lunga.");
        assertThat(DaysInWords.inWords("Il 12/12 c'è la gara, dal 20/10 al 25/10 hai scaricato.", WEDNESDAY, IT))
                .isEqualTo("Sabato 12 dicembre c'è la gara, da martedì scorso a domenica scorsa hai scaricato.");
        assertThat(DaysInWords.inWords("Seduta del 2026-10-26, entro il 30/10.", WEDNESDAY, IT))
                .isEqualTo("Seduta di lunedì, entro venerdì.");
        assertThat(DaysInWords.inWords("Gara on 29/10 and the 03/11.", WEDNESDAY, SupportedLanguage.ENGLISH))
                .isEqualTo("Gara tomorrow and next Tuesday.");
    }

    /** Il resto dei numeri con la barra non sono date: un voto, un intervallo di ripetizioni, le serie chiuse. */
    @Test
    @DisplayName("un voto, un intervallo di ripetizioni e le serie chiuse restano come sono")
    void whatIsNotADateStays() {
        String numbers = "Hai chiuso tutte le 28/28 serie: fai 10/12 ripetizioni a RPE 8/10, e 3/4 del carico.";
        assertThat(DaysInWords.inWords(numbers, WEDNESDAY, IT)).isEqualTo(numbers);
        assertThat(DaysInWords.inWords("il 31/02 non esiste", WEDNESDAY, IT)).isEqualTo("il 31/02 non esiste");
        assertThat(DaysInWords.inWords(null, WEDNESDAY, IT)).isNull();
    }

    /**
     * L'articolo davanti a un giorno che non lo vuole (06/11, Luca sulla chat: «Il test dei 5 km è già segnato per il
     * domenica», «un secondo test massimale il domani» - «deve parlare la lingua selezionata correttamente»). Il modello copia
     * la parola del giorno dal prompt e ci mette davanti l'articolo; il server la rimette italiana. «La domenica» e «il
     * lunedì» (ogni domenica, ogni lunedì) restano.
     */
    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("«per il domenica» e «il domani» tornano italiani; «la domenica» e «il lunedì» restano")
    void noArticleBeforeADay() {
        assertThat(DaysInWords.inWords("Il test dei 5 km è già segnato per il domenica.", WEDNESDAY, IT))
                .isEqualTo("Il test dei 5 km è già segnato per domenica.");
        assertThat(DaysInWords.inWords("Non aggiungerei un secondo test il domani, né dal domani.", WEDNESDAY, IT))
                .isEqualTo("Non aggiungerei un secondo test domani, né da domani.");
        assertThat(DaysInWords.inWords("Il oggi e del domenica: Il domani.", WEDNESDAY, IT))
                .isEqualTo("Oggi e di domenica: Domani.");
        String fine = "La domenica corri, il lunedì riposi, e pensa al domani.";
        assertThat(DaysInWords.inWords(fine, WEDNESDAY, IT)).isEqualTo(fine);
    }
}
