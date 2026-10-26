package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.hybrx.dto.LabLine;
import app.hybrx.dto.LabReading;
import app.hybrx.repository.LabRepository;
import app.hybrx.util.IdGenerator;

/**
 * Il foglio «Controlla i valori» è un modulo, e il server ricontrolla tutto quello che manda (25/10): si salva solo
 * quello che l'atleta ha tenuto, ogni numero si rilegge, la data non è nel futuro, la chiave la decide il server, e
 * senza il consenso non si scrive niente.
 */
class WhatTheAthleteConfirmsIsSavedTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 25);
    private static final Instant NOW = Instant.parse("2026-10-25T10:00:00Z");

    private final LabRepository labs = mock(LabRepository.class);
    private final LabService service = new LabService(labs, new IdGenerator());

    private static LabService.Row row(String key, String read, String name, String value, String low, String high,
            boolean dropped) {
        return new LabService.Row(key, read, name, value, "ng/mL", low, high, dropped);
    }

    @SuppressWarnings("unchecked")
    private List<LabLine> saved() {
        ArgumentCaptor<List<LabLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(labs).insert(any(), eq(ATHLETE), eq("Check-up autunno"), eq(LocalDate.of(2026, 10, 21)),
                eq("Analisi Verona"), anyList(), lines.capture());
        return lines.getValue();
    }

    @Test
    @DisplayName("si salva quello che è tenuto, con i numeri riletti, e una riga tolta non si guarda nemmeno")
    void whatIsKeptIsSaved() {
        when(labs.saveUnderConsent(ATHLETE, NOW)).thenReturn(true);
        LabService.Saved saved = service.save(ATHLETE, "Check-up autunno", "2026-10-21", " Analisi Verona ", List.of(
                row("ferritin", "Ferritina", "Ferritina", "28", "30", "400", false),
                row("", "Emoglobina", "Emoglobina", "14,2", "13,5", "17,5", false),
                row("", "Bilirubina", "Bilirubina", "non leggibile", "", "", true)), TODAY, NOW);

        assertThat(saved.errorKey()).isNull();
        assertThat(saved.reportId()).isNotNull();
        assertThat(saved()).extracting(LabLine::key).containsExactly("ferritin", "hemoglobin");
        assertThat(saved().get(1).value()).isEqualByComparingTo("14.2");
        assertThat(saved().get(1).refLow()).isEqualByComparingTo("13.5");
    }

    @Test
    @DisplayName("la chiave nascosta vale solo se il nome è ancora quello letto, e solo se è del catalogo")
    void theHiddenKeyIsTheServersToJudge() {
        when(labs.saveUnderConsent(ATHLETE, NOW)).thenReturn(true);
        service.save(ATHLETE, "Check-up autunno", "2026-10-21", "Analisi Verona", List.of(
                // Un nome che Java non riconosce e il modello sì, e l'atleta non l'ha cambiato: vale la chiave del modello,
                // che è del catalogo.
                row("ferritin", "Ferritinemia", "Ferritinemia", "28", "", "", false),
                // L'atleta ha corretto il nome: la chiave del modello non vale più.
                row("ferritin", "Omocisteina?", "Omocisteina", "11", "", "", false),
                // Una chiave che non è del catalogo, scritta a mano nel modulo, non entra.
                row("x-' OR 1=1", "Esame strano", "Esame strano", "3", "", "", false)), TODAY, NOW);

        assertThat(saved()).extracting(LabLine::key).containsExactly("ferritin", "x-omocisteina", "x-esame-strano");
    }

    @Test
    @DisplayName("una data nel futuro, un valore che non è un numero, un riferimento rovesciato: niente si scrive")
    void whatIsWrongIsRefused() {
        var ferritin = row("", "Ferritina", "Ferritina", "28", "30", "400", false);
        assertThat(service.save(ATHLETE, "Check-up autunno", "2026-10-26", "", List.of(ferritin), TODAY, NOW).errorKey())
                .isEqualTo("labs.save.error.date");
        assertThat(service.save(ATHLETE, "Check-up autunno", "21/10/2026", "", List.of(ferritin), TODAY, NOW).errorKey())
                .isEqualTo("labs.save.error.date");
        assertThat(service.save(ATHLETE, "Check-up autunno", "2026-10-21", "",
                List.of(row("", "Ferritina", "Ferritina", "ventotto", "", "", false)), TODAY, NOW).errorKey())
                .isEqualTo("labs.save.error.value");
        assertThat(service.save(ATHLETE, "Check-up autunno", "2026-10-21", "",
                List.of(row("", "Ferritina", "Ferritina", "28", "400", "30", false)), TODAY, NOW).errorKey())
                .isEqualTo("labs.save.error.range");
        assertThat(service.save(ATHLETE, "Check-up autunno", "2026-10-21", "",
                List.of(row("", "Ferritina", "Ferritina", "28", "trenta", "", false)), TODAY, NOW).errorKey())
                .isEqualTo("labs.save.error.range");
        assertThat(service.save(ATHLETE, "Check-up autunno", "2026-10-21", "",
                List.of(row("", "", "  ", "28", "", "", false)), TODAY, NOW).errorKey()).isEqualTo("labs.save.error.name");
        assertThat(service.save(ATHLETE, "   ", "2026-10-21", "", List.of(ferritin), TODAY, NOW).errorKey())
                .as("il nome della voce si propone, ma vuoto non si salva").isEqualTo("labs.save.error.reportName");
        assertThat(service.save(ATHLETE, "Check-up autunno", "2026-10-21", "",
                List.of(row("", "Ferritina", "Ferritina", "28", "", "", true)), TODAY, NOW).errorKey())
                .isEqualTo("labs.save.error.none");
        verify(labs, never()).saveUnderConsent(any(), any());
        verify(labs, never()).insert(any(), any(), any(), any(), any(), anyList(), anyList());
    }

    @Test
    @DisplayName("senza il consenso il salvataggio si ferma al cancello, e non scrive niente")
    void withoutTheConsentNothingIsWritten() {
        when(labs.saveUnderConsent(ATHLETE, NOW)).thenReturn(false);
        assertThat(service.save(ATHLETE, "Check-up autunno", "2026-10-21", "",
                List.of(row("", "Ferritina", "Ferritina", "28", "", "", false)), TODAY, NOW).errorKey())
                .isEqualTo("labs.consent.missing");
        verify(labs, never()).insert(any(), any(), any(), any(), any(), anyList(), anyList());
    }

    @Test
    @DisplayName("il consenso alla lettura: c'era, o si scrive con la casella, e senza casella non si legge")
    void theConsentToReadIsAskedOnce() {
        when(labs.consent(ATHLETE)).thenReturn(java.util.Optional.empty());
        assertThat(service.consentToRead(ATHLETE, false, NOW)).isFalse();
        verify(labs, never()).grant(any(), any());
        assertThat(service.consentToRead(ATHLETE, true, NOW)).isTrue();
        verify(labs).grant(ATHLETE, NOW);

        when(labs.consent(ATHLETE)).thenReturn(java.util.Optional.of(new LabRepository.Consent(NOW, null)));
        assertThat(service.consentToRead(ATHLETE, false, NOW)).as("dato una volta, vale").isTrue();
    }

    /**
     * «+ Integra referto» (25/10): i valori si aggiungono alla voce che c'è, ricontrollati come al primo salvataggio; le
     * righe mai toccate del foglio scritto a mano non contano, e senza consenso o con una voce non sua non si scrive.
     */
    @Test
    @DisplayName("aggiungere a una voce: le righe vuote non contano, il cancello e la voce dell'atleta decidono")
    @SuppressWarnings("unchecked")
    void valuesAreAddedToAnEntry() {
        java.util.UUID report = java.util.UUID.randomUUID();
        when(labs.saveUnderConsent(ATHLETE, NOW)).thenReturn(true);
        when(labs.append(eq(report), eq(ATHLETE), anyList(), anyList())).thenReturn(true);
        LabService.Saved saved = service.add(ATHLETE, report, List.of(
                row("", "", "Ferritina", "31", "30", "400", false),
                LabService.Row.empty(), LabService.Row.empty()), NOW);
        assertThat(saved.errorKey()).isNull();
        ArgumentCaptor<List<LabLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(labs).append(eq(report), eq(ATHLETE), anyList(), lines.capture());
        assertThat(lines.getValue()).extracting(LabLine::key).containsExactly("ferritin");

        assertThat(service.add(ATHLETE, report, List.of(LabService.Row.empty()), NOW).errorKey())
                .as("tutte vuote: niente da aggiungere").isEqualTo("labs.save.error.none");

        java.util.UUID theirs = java.util.UUID.randomUUID();
        when(labs.append(eq(theirs), eq(ATHLETE), anyList(), anyList())).thenReturn(false);
        assertThat(service.add(ATHLETE, theirs, List.of(row("", "", "Ferritina", "31", "", "", false)), NOW)
                .errorKey()).isEqualTo("labs.report.missing");

        when(labs.saveUnderConsent(ATHLETE, NOW)).thenReturn(false);
        assertThat(service.add(ATHLETE, report, List.of(row("", "", "Ferritina", "31", "", "", false)), NOW)
                .errorKey()).isEqualTo("labs.consent.missing");
    }

    @Test
    @DisplayName("il foglio scritto a mano: tre righe vuote, una in più a ogni tocco, fino al tetto")
    void theHandWrittenSheetGrows() {
        java.util.UUID report = java.util.UUID.randomUUID();
        LabService.Sheet sheet = LabService.Sheet.blank(report);
        assertThat(sheet.rows()).hasSize(3).allMatch(LabService.Row::untouched);
        assertThat(sheet.adds()).isTrue();
        assertThat(sheet.withOneMoreRow().rows()).hasSize(4);
        LabService.Sheet full = new LabService.Sheet("", "", "", java.util.Collections.nCopies(
                LabService.Sheet.MOST_ROWS, LabService.Row.empty()), 0, report);
        assertThat(full.withOneMoreRow().rows()).hasSize(LabService.Sheet.MOST_ROWS);
        assertThat(new LabService.Row("", "", "Ferritina sierica", "", "", "", "", false).resolvedKey())
                .isEqualTo("ferritin");
    }

    @Test
    @DisplayName("«Modifica» di una voce: nome, data, laboratorio e appunti; vuoto o nel futuro no, e nullo resta")
    void anEntryIsEdited() {
        java.util.UUID report = java.util.UUID.randomUUID();
        java.time.LocalDate today = java.time.LocalDate.of(2026, 10, 25);
        assertThat(service.edit(ATHLETE, report, "  Ferro dopo la maratona ", "2025-05-26", " Lab ",
                "  Dopo la maratona.\nStanco. ", today)).isNull();
        verify(labs).edit(ATHLETE, report, "Ferro dopo la maratona", java.time.LocalDate.of(2025, 5, 26), true, "Lab", true,
                "Dopo la maratona.\nStanco.");
        assertThat(service.edit(ATHLETE, report, "Check-up", null, null, null, today)).as("il modulo di prima: solo il nome")
                .isNull();
        verify(labs).edit(ATHLETE, report, "Check-up", null, false, null, false, null);
        assertThat(service.edit(ATHLETE, report, " ", "2025-05-26", "", "", today)).isEqualTo("labs.save.error.reportName");
        assertThat(service.edit(ATHLETE, report, "Check-up", "2026-10-26", "", "", today)).isEqualTo("labs.save.error.date");
        assertThat(service.edit(ATHLETE, report, "Check-up", "", "", "", today)).isEqualTo("labs.save.error.date");
        verify(labs, never()).edit(ATHLETE, report, " ", java.time.LocalDate.of(2025, 5, 26), true, null, true, null);
        assertThat(service.edit(ATHLETE, report, "Lunghi", null, null, "a".repeat(5000), today)).isNull();
        verify(labs).edit(ATHLETE, report, "Lunghi", null, false, null, true, "a".repeat(app.hybrx.dto.TextLimits.LAB_NOTES));
        assertThat(service.edit(ATHLETE, report, "Svuotati", null, null, " \n ", today)).as("un campo svuotato li toglie")
                .isNull();
        verify(labs).edit(ATHLETE, report, "Svuotati", null, false, null, true, null);
    }

    @Test
    @DisplayName("un valore si corregge dalla sua penna: la chiave resta finché il nome resta, e un numero storto no")
    void aValueIsEdited() {
        java.util.UUID report = java.util.UUID.randomUUID();
        java.util.UUID value = java.util.UUID.randomUUID();
        LabReading saved = new LabReading(report, java.time.LocalDate.of(2026, 9, 29), null, new LabLine("vitamin-d",
                "Vitamina D3 (25 OH)", new BigDecimal("14.4"), "ng/mL", null, new BigDecimal("20")), value);
        when(labs.updateValue(eq(ATHLETE), eq(report), eq(value), any())).thenReturn(true);
        assertThat(service.editValue(ATHLETE, report, saved,
                new LabService.Row("", "", "Vitamina D3 (25 OH)", "14,4", "ng/mL", "30", "100", false))).isNull();
        org.mockito.ArgumentCaptor<LabLine> line = org.mockito.ArgumentCaptor.forClass(LabLine.class);
        verify(labs).updateValue(eq(ATHLETE), eq(report), eq(value), line.capture());
        assertThat(line.getValue().key()).isEqualTo("vitamin-d");
        assertThat(line.getValue().refLow()).isEqualByComparingTo("30");
        assertThat(line.getValue().flag()).as("con la fascia giusta è bassa").isEqualTo(LabLine.Flag.LOW);
        assertThat(service.editValue(ATHLETE, report, saved,
                new LabService.Row("", "", "Vitamina D3 (25 OH)", "quattordici", "ng/mL", "", "", false)))
                .isEqualTo("labs.save.error.value");
    }

    @Test
    @DisplayName("un esame sensibile scritto a mano non si salva: torna nel foglio con la frase")
    void aSensitiveTestIsNotSaved() {
        java.util.UUID report = java.util.UUID.randomUUID();
        assertThat(service.add(ATHLETE, report, List.of(
                new LabService.Row("", "", "Ferritina", "28", "ng/mL", "", "", false),
                new LabService.Row("", "", "HIV 1-2 Ab/Ag", "0,2", "", "", "", false)), Instant.now()).errorKey())
                .isEqualTo("labs.save.error.leftOut");
        verify(labs, never()).append(any(), any(), anyList(), anyList());
        assertThat(service.add(ATHLETE, report, List.of(
                new LabService.Row("", "", "HIV 1-2 Ab/Ag", "0,2", "", "", "", true)), Instant.now()).errorKey())
                .as("tolta con la X, non conta").isEqualTo("labs.save.error.none");
    }

    /**
     * Scorrendo la pagina di un esame si passa al prossimo e al precedente (26/10, Luca: «scorrendo la pagina a dx e sx si
     * passa da un valore al successivo/precedente»), nell'ordine della pagina di una voce: i gruppi, poi il catalogo, poi
     * il nome.
     */
    @Test
    @DisplayName("l'esame prima e quello dopo, nell'ordine della voce: gruppi, catalogo, nome")
    void anAnalyteHasItsNeighbours() {
        java.util.Map<String, String> names = new java.util.LinkedHashMap<>();
        names.put("urine-hemoglobin", "Emoglobina");
        names.put("x-omocisteina", "Omocisteina");
        names.put("hematocrit", "Ematocrito (HCT)");
        names.put("ferritin", "Ferritina");
        names.put("hemoglobin", "Emoglobina (Hb)");
        names.put("glucose", "Glucosio");
        when(labs.latestNames(ATHLETE)).thenReturn(names);

        LabService.Steps hb = service.steps(ATHLETE, "hemoglobin");
        assertThat(hb.previous().key()).as("il ferro viene prima dell'emocromo").isEqualTo("ferritin");
        assertThat(hb.next().key()).isEqualTo("hematocrit");
        assertThat(hb.next().name()).isEqualTo("Ematocrito (HCT)");
        assertThat(service.steps(ATHLETE, "ferritin").previous()).as("il primo non ha un prima").isNull();
        assertThat(service.steps(ATHLETE, "urine-hemoglobin").next().key())
                .as("come nella voce: le urine, poi gli esami che il catalogo non ha").isEqualTo("x-omocisteina");
        assertThat(service.steps(ATHLETE, "x-omocisteina").next()).isNull();
        assertThat(service.steps(ATHLETE, "assente").previous()).isNull();
        assertThat(service.steps(ATHLETE, "assente").next()).isNull();
    }

    @Test
    @DisplayName("troppi valori per un referto: si rifiuta, invece di tagliare in silenzio")
    void tooManyValuesAreRefused() {
        List<LabService.Row> many = java.util.stream.IntStream.range(0, LabService.MAX_VALUES + 1)
                .mapToObj(i -> row("", "Esame " + i, "Esame " + i, "1", "", "", false)).toList();
        assertThat(service.save(ATHLETE, "Check-up autunno", "2026-10-21", "", many, TODAY, NOW).errorKey())
                .isEqualTo("labs.save.error.tooMany");
    }
}
