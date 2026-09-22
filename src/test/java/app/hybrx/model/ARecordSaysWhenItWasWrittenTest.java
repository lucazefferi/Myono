package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La data sotto al nome è quella di inserimento — o di modifica, se è stato modificato.
 *
 * <p>Chiesto così: <i>«a questo punto metti una piccola data sotto il nome, a sinistra: la data di
 * inserimento o modifica nel caso sia stata modificata»</i>.
 *
 * <p><b>Non è {@code achieved_on}</b>, ed è la distinzione che questa prova tiene ferma: quella è
 * il giorno in cui la prestazione è <i>successa</i>, la scrive l'atleta e può essere di dieci anni
 * fa. Confonderle vorrebbe dire una tessera che dice «2016» per un record scritto stamattina.
 */
class ARecordSaysWhenItWasWrittenTest {

    private static AthleteRecord unRecord() {
        return new AthleteRecord(UUID.randomUUID(), RecordArea.GYM, "Panca piana",
                new BigDecimal("110"), LocalDate.of(2016, 5, 4), null);
    }

    @Test
    @DisplayName("appena scritto dice quando e' stato scritto, non quando e' successo")
    void aFreshRecordSaysWhenItWasWritten() {
        Instant prima = Instant.now();
        AthleteRecord written = unRecord();

        assertThat(written.getWrittenAt())
                .as("e' di adesso")
                .isAfterOrEqualTo(prima)
                .isBeforeOrEqualTo(Instant.now());
        assertThat(written.getAchievedOn())
                .as("e il giorno della prestazione resta quello che l'atleta ha scritto")
                .isEqualTo(LocalDate.of(2016, 5, 4));
    }

    @Test
    @DisplayName("corretto, dice quando e' stato corretto")
    void arewrittenRecordSaysWhenItWasChanged() throws InterruptedException {
        AthleteRecord written = unRecord();
        Instant scritto = written.getWrittenAt();

        Thread.sleep(5);
        written.rewrite(null, new BigDecimal("140"), null, null);

        assertThat(written.getWrittenAt())
                .as("la correzione sposta la data: senza, un record riscritto continuerebbe a dire"
                        + " il giorno in cui era stato scritto la prima volta")
                .isAfter(scritto);
    }

    /**
     * Il giorno è quello <b>dell'atleta</b>.
     *
     * <p>Un istante non è un giorno finché non gli si dà un fuso, e il fuso del server non è quello
     * di chi si allena: un record scritto alle 00:30 di Roma è ancora il giorno prima per chi sta a
     * New York. È la regola dell'orologio letto una volta per richiesta — la zona arriva dal
     * controller, non la si legge qui dentro.
     */
    @Test
    @DisplayName("l'istante diventa un giorno nel fuso dell'atleta, non in quello del server")
    void theDayIsTheAthletesDay() throws IOException {
        Instant meccanico = LocalDate.of(2026, 9, 23).atTime(0, 30)
                .atZone(ZoneId.of("Europe/Rome")).toInstant();

        assertThat(meccanico.atZone(ZoneId.of("Europe/Rome")).toLocalDate())
                .isEqualTo(LocalDate.of(2026, 9, 23));
        assertThat(meccanico.atZone(ZoneId.of("America/New_York")).toLocalDate())
                .as("lo stesso istante, un giorno prima: e' per questo che il fuso non e' un"
                        + " dettaglio")
                .isEqualTo(LocalDate.of(2026, 9, 22));

        String service = Files.readString(
                Path.of("src/main/java/app/hybrx/service/HistoryAndRecordsService.java"),
                StandardCharsets.UTF_8);
        assertThat(service)
                .as("la zona arriva da fuori, letta una volta per richiesta")
                .contains("records(UUID userId, java.time.ZoneId zone)")
                .as("e la conversione e' quella, in un posto solo")
                .contains("written.getWrittenAt().atZone(zone).toLocalDate()")
                .as("nessuna lettura dell'orologio qui dentro")
                .doesNotContain("ZoneId.systemDefault()");
    }
}
