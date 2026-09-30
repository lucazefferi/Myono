package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.hybrx.dto.LifestyleGrid;
import app.hybrx.repository.LifestyleRepository;

/**
 * «Stile di vita e orari» (30/09, docs/lavoro/DA-FARE.md §26): le settimane a blocchi, la durata della settimana tipo, i turni, e un
 * modulo che si rifiuta intero.
 */
class LifestyleServiceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Mercoledi' 30 settembre 2026: la settimana comincia lunedi' 28, nel mese prima di quella dopo. */
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 30);

    private final LifestyleRepository repository = mock(LifestyleRepository.class);
    private final LifestyleService service = new LifestyleService(repository);

    private static Map<String, String> form(String mode) {
        Map<String, String> form = new HashMap<>();
        form.put("modo", mode);
        return form;
    }

    @Test
    @DisplayName("il mese e' fatto di settimane intere: la prima prende gli ultimi giorni di agosto, l'ultima i primi di ottobre")
    void theMonthIsMadeOfWholeWeeks() {
        when(repository.settings(ATHLETE)).thenReturn(Optional.empty());
        when(repository.weeks(eq(ATHLETE), any(), any())).thenReturn(Map.of());

        LifestyleService.Page page = service.page(ATHLETE, TODAY, YearMonth.of(2026, 9), null, false);

        assertThat(page.rows()).hasSize(5);
        assertThat(page.rows().get(0).start()).isEqualTo(LocalDate.of(2026, 8, 31));
        assertThat(page.rows().get(0).days().get(0).inMonth()).as("il 31 agosto e' del mese prima").isFalse();
        LifestyleService.WeekRow last = page.rows().get(4);
        assertThat(last.start()).isEqualTo(LocalDate.of(2026, 9, 28));
        assertThat(last.days().get(6).date()).as("la settimana si prende intera, fino al 4 ottobre").isEqualTo(LocalDate.of(2026, 10, 4));
        assertThat(last.days().get(2).today()).isTrue();
        assertThat(page.rows().get(0).past()).as("le settimane passate non si toccano").isTrue();
        assertThat(page.previous()).as("non si torna prima di questo mese").isNull();
        assertThat(page.editing()).isEqualTo(LocalDate.of(2026, 9, 28));
    }

    @Test
    @DisplayName("«Tre mesi» sono le settimane da questa in poi che cominciano prima di tre mesi da oggi, e la pagina lo riconosce")
    void threeMonthsAreTheWeeksThatStartBeforeThem() {
        List<LocalDate> weeks = LifestyleService.spanWeeks(TODAY, 3);
        assertThat(weeks.get(0)).isEqualTo(LocalDate.of(2026, 9, 28));
        assertThat(weeks.get(weeks.size() - 1)).isBefore(LocalDate.of(2026, 12, 30)).isAfter(LocalDate.of(2026, 12, 20));

        Map<LocalDate, LifestyleGrid> stored = new LinkedHashMap<>();
        weeks.forEach(w -> stored.put(w, null));
        when(repository.settings(ATHLETE)).thenReturn(Optional.empty());
        when(repository.weeks(eq(ATHLETE), any(), any())).thenReturn(stored);
        assertThat(service.page(ATHLETE, TODAY, null, null, false).span()).isEqualTo(3);
    }

    @Test
    @DisplayName("«Sempre uguali» con una durata scrive la settimana tipo e le settimane che la durata copre")
    @SuppressWarnings("unchecked")
    void aSpanWritesItsWeeks() {
        Map<String, String> form = form("TIPO");
        form.put("t" + LifestyleGrid.index(0, 9), "A");
        form.put("t" + LifestyleGrid.index(1, 4), "L");
        form.put("per", "1");

        assertThat(service.save(ATHLETE, TODAY, form, List.of())).contains("TIPO");

        ArgumentCaptor<LifestyleGrid> typical = ArgumentCaptor.forClass(LifestyleGrid.class);
        verify(repository).saveSettings(eq(ATHLETE), eq("TIPO"), typical.capture());
        assertThat(typical.getValue().at(LifestyleGrid.index(0, 9))).isEqualTo("A");
        assertThat(typical.getValue().at(LifestyleGrid.index(1, 4))).isEqualTo("L");
        ArgumentCaptor<Collection<LocalDate>> weeks = ArgumentCaptor.forClass(Collection.class);
        verify(repository).replaceRepeatedWeeks(eq(ATHLETE), eq(LocalDate.of(2026, 9, 28)), weeks.capture());
        assertThat(weeks.getValue()).containsExactlyElementsOf(LifestyleService.spanWeeks(TODAY, 1));
    }

    @Test
    @DisplayName("le settimane toccate a mano: quelle passate o oltre l'anno non si scrivono")
    @SuppressWarnings("unchecked")
    void chosenWeeksStayInsideTheYear() {
        assertThat(service.save(ATHLETE, TODAY, form("TIPO"),
                List.of("2026-09-21", "2026-10-05", "2028-01-03"))).isPresent();

        ArgumentCaptor<Collection<LocalDate>> weeks = ArgumentCaptor.forClass(Collection.class);
        verify(repository).replaceRepeatedWeeks(eq(ATHLETE), any(), weeks.capture());
        assertThat(weeks.getValue()).containsExactly(LocalDate.of(2026, 10, 5));
    }

    @Test
    @DisplayName("«Turni che cambiano» scrive la griglia della settimana che si sta compilando")
    void aShiftWeekIsWritten() {
        Map<String, String> form = form("TURNI");
        form.put("settimana", "2026-10-05");
        form.put("w" + LifestyleGrid.index(4, 11), "L");

        assertThat(service.save(ATHLETE, TODAY, form, List.of())).contains("TURNI");

        ArgumentCaptor<LifestyleGrid> grid = ArgumentCaptor.forClass(LifestyleGrid.class);
        verify(repository).saveShiftWeek(eq(ATHLETE), eq(LocalDate.of(2026, 9, 28)), eq(LocalDate.of(2026, 10, 5)), grid.capture());
        assertThat(grid.getValue().at(LifestyleGrid.index(4, 11))).isEqualTo("L");
    }

    @Test
    @DisplayName("un valore che non e' uno dei tre, un giorno che non e' lunedi', un modo sconosciuto: non si scrive niente")
    void aBadFormWritesNothing() {
        Map<String, String> badCell = form("TIPO");
        badCell.put("t3", "X");
        Map<String, String> notMonday = form("TURNI");
        notMonday.put("settimana", "2026-10-06");
        Map<String, String> badSpan = form("TIPO");
        badSpan.put("per", "7");

        for (Map<String, String> form : List.of(badCell, notMonday, badSpan, form("ALTRO"))) {
            assertThat(service.save(ATHLETE, TODAY, form, List.of())).as(form.toString()).isEmpty();
        }
        assertThat(service.save(ATHLETE, TODAY, form("TIPO"), List.of("non-una-data"))).isEmpty();
        verify(repository, never()).replaceRepeatedWeeks(any(), any(), any());
        verify(repository, never()).saveShiftWeek(any(), any(), any(), any());
        verify(repository, never()).saveSettings(any(), anyString(), any());
    }

    @Test
    @DisplayName("la griglia e' 84 caratteri fra . A L, come la colonna")
    void theGridIsTheColumn() {
        assertThat(LifestyleGrid.empty().cells()).hasSize(84).matches("\\.{84}");
        assertThat(LifestyleGrid.fromForm(Map.of("t0", "A", "t83", "L"), "t").orElseThrow().cells())
                .startsWith("A").endsWith("L");
        assertThat(LifestyleGrid.fromForm(Map.of("t0", "a"), "t")).isEmpty();
        assertThat(new LifestyleGrid("L" + ".".repeat(83)).dayHasAny(0)).isTrue();
        assertThat(new LifestyleGrid("L" + ".".repeat(83)).dayHasAny(1)).isFalse();
    }
}
