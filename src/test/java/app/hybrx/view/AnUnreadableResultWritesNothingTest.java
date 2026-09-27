package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.AthleteEvent;
import app.hybrx.model.AthleteResult;

/**
 * Il risultato di una gara: un numero che non si legge non cancella quello che c'era (taglio 8, D7, e la
 * critica al piano E2).
 *
 * <p><b>Prima.</b> Il servizio riscriveva ogni colonna con quello che leggeva, e «illeggibile vuol dire non
 * l'ha detto»: una frequenza «300», dei km «21.1.1», un dislivello «1 200» diventavano {@code NULL} sopra al
 * valore salvato. E le tre caselle del tempo diventavano «h:mm:ss» nel controller, prima del servizio:
 * «5.0» nelle ore - una casella numerica, che il browser lascia partire - non si leggeva, e 1:47 diventava
 * 0:47:00. Qui passa tutto dal controller vero, con il risultato di prima sulla riga.
 */
class AnUnreadableResultWritesNothingTest {

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({
        "hours,5.0", "hours,25", "minutes,60", "seconds,5.5",
        "distanceKm,21.1.1", "distanceKm,1500", "distanceKm,1.2345",
        "heartRate,300", "heartRate,15.0", "heartRate,20",
        "elevation,1 200", "elevation,30001", "elevation,12.55"
    })
    @DisplayName("un campo senza la sua forma: niente scritto, e il foglio torna com'era scritto")
    void aFieldThatDoesNotReadWritesNothing(String field, String typed) {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 35);
        AthleteResult before = storico.resultOf(verona, 6420, new BigDecimal("21100.0"));

        BodyPages.Answer sent = storico.post("/events/" + verona.getId() + "/result",
                withField(field, typed));

        verify(before, never()).record(any(), any(), any(), any(), any());
        verify(storico.resultRows, never()).save(any());
        assertThat(sent.flash()).containsKey("resultTyped");
        assertThat(TemplatePages.element(storico.render(storico.follow(sent)), "id=\"race-" + verona.getId() + "\""))
                .contains("value=\"" + typed + "\"");
    }

    @Test
    @DisplayName("tutto nella sua forma, la virgola compresa: si scrive, con i numeri giusti")
    void aResultThatReadsIsWritten() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 35);
        AthleteResult before = storico.resultOf(verona, 6420, new BigDecimal("21100.0"));

        BodyPages.Answer sent = storico.post("/events/" + verona.getId() + "/result",
                withField("note", " caldo "));

        verify(before).record(6480, new BigDecimal("21100.0"), (short) 150,
                new BigDecimal("1200.5"), "caldo");
        assertThat(sent.redirect()).isEqualTo("/storico/gare#elenco");
    }

    @Test
    @DisplayName("una gara senza risultato: la riga si prende una volta sola, poi si scrive")
    void aFirstResultClaimsItsRow() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 35);

        storico.post("/events/" + verona.getId() + "/result", withField("note", ""));

        verify(storico.resultRows).claim(any(), any(), any(), any(), any());
        verify(storico.resultOf(verona)).record(6480, new BigDecimal("21100.0"), (short) 150,
                new BigDecimal("1200.5"), null);
    }

    /** Il modulo di Giulia - 1:48:00, 21,1 km, 150, 1200,5 - con un campo cambiato. */
    private static String[] withField(String field, String typed) {
        java.util.Map<String, String> form = new java.util.LinkedHashMap<>();
        form.put("hours", "1");
        form.put("minutes", "48");
        form.put("seconds", "00");
        form.put("distanceKm", "21,1");
        form.put("heartRate", "150");
        form.put("elevation", "1200,5");
        form.put("note", "");
        form.put("from", "storico");
        form.put("p", "0");
        form.put(field, typed);
        return form.entrySet().stream().flatMap(e -> java.util.stream.Stream.of(e.getKey(), e.getValue()))
                .toArray(String[]::new);
    }
}
