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
 * «Stile di vita e orari» (30/09, docs/lavoro/DA-FARE.md §26): una griglia per settimana, le settimane salvate riconoscibili e che si
 * aprono con i loro blocchi, il salva che in «Sempre uguali» copia sulla durata scelta, e un modulo che si rifiuta intero.
 */
class LifestyleServiceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Mercoledi' 30 settembre 2026: la settimana comincia lunedi' 28, nel mese prima di quella dopo. */
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 30);
    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 28);
    private static final LocalDate HORIZON = MONDAY.plusWeeks(LifestyleService.WEEKS_AHEAD);

    private final LifestyleRepository repository = mock(LifestyleRepository.class);
    private final LifestyleService service = new LifestyleService(repository);

    private static Map<String, String> form(String mode, String week) {
        Map<String, String> form = new HashMap<>();
        form.put("modo", mode);
        form.put("settimana", week);
        return form;
    }

    private static LifestyleGrid grid(int day, int slot, char value) {
        char[] cells = ".".repeat(LifestyleGrid.SIZE).toCharArray();
        cells[LifestyleGrid.index(day, slot)] = value;
        return new LifestyleGrid(new String(cells));
    }

    @Test
    @DisplayName("il mese e' fatto di settimane intere, e quelle con delle fasce salvate si riconoscono")
    void theMonthIsMadeOfWholeWeeks() {
        when(repository.settings(ATHLETE)).thenReturn(Optional.empty());
        when(repository.weeks(eq(ATHLETE), any(), any())).thenReturn(Map.of(MONDAY, grid(0, 9, 'A')));

        LifestyleService.Page page = service.page(ATHLETE, TODAY, YearMonth.of(2026, 9), null, false);

        assertThat(page.rows()).hasSize(5);
        assertThat(page.rows().get(0).start()).isEqualTo(LocalDate.of(2026, 8, 31));
        assertThat(page.rows().get(0).days().get(0).inMonth()).as("il 31 agosto e' del mese prima").isFalse();
        LifestyleService.WeekRow last = page.rows().get(4);
        assertThat(last.days().get(6).date()).as("la settimana si prende intera, fino al 4 ottobre").isEqualTo(LocalDate.of(2026, 10, 4));
        assertThat(last.saved()).as("la settimana con le fasce salvate").isTrue();
        assertThat(last.open()).as("e aperta, di partenza").isTrue();
        assertThat(page.rows().get(3).saved()).isFalse();
        assertThat(page.rows().get(0).past()).as("le settimane passate non si toccano").isTrue();
        assertThat(page.previous()).as("non si torna prima di questo mese").isNull();
        assertThat(page.grid()).as("la griglia e' quella della settimana aperta").isEqualTo(grid(0, 9, 'A'));
    }

    @Test
    @DisplayName("aprire una settimana mostra i suoi blocchi; una riga di prima senza griglia mostra la settimana tipo")
    void openingAWeekShowsItsBlocks() {
        LocalDate october = LocalDate.of(2026, 10, 5);
        Map<LocalDate, LifestyleGrid> weeks = new LinkedHashMap<>();
        weeks.put(MONDAY, null);
        weeks.put(october, grid(4, 11, 'L'));
        when(repository.settings(ATHLETE)).thenReturn(Optional.of(new LifestyleRepository.Settings("TIPO", grid(2, 5, 'A'))));
        when(repository.weeks(eq(ATHLETE), any(), any())).thenReturn(weeks);

        LifestyleService.Page opened = service.page(ATHLETE, TODAY, null, october, false);
        assertThat(opened.grid()).isEqualTo(grid(4, 11, 'L'));
        assertThat(opened.month()).as("il mese della settimana aperta").isEqualTo(YearMonth.of(2026, 10));

        LifestyleService.Page old = service.page(ATHLETE, TODAY, null, MONDAY, false);
        assertThat(old.grid()).isEqualTo(grid(2, 5, 'A'));
        assertThat(old.rows().get(old.rows().size() - 1).saved()).isTrue();
    }

    @Test
    @DisplayName("«Tre mesi»: le settimane dalla aperta che cominciano prima di tre mesi, e la pagina lo riconosce")
    void threeMonthsAreRecognised() {
        List<LocalDate> weeks = LifestyleService.spanWeeks(MONDAY, 3, HORIZON);
        assertThat(weeks.get(0)).isEqualTo(MONDAY);
        assertThat(weeks.get(weeks.size() - 1)).isBefore(LocalDate.of(2026, 12, 28)).isAfter(LocalDate.of(2026, 12, 14));

        Map<LocalDate, LifestyleGrid> stored = new LinkedHashMap<>();
        weeks.forEach(w -> stored.put(w, grid(0, 9, 'A')));
        when(repository.settings(ATHLETE)).thenReturn(Optional.empty());
        when(repository.weeks(eq(ATHLETE), any(), any())).thenReturn(stored);
        assertThat(service.page(ATHLETE, TODAY, null, null, false).span()).isEqualTo(3);
    }

    @Test
    @DisplayName("il salva di «Sempre uguali» con una durata copia la griglia aperta su ogni settimana della durata, e la tiene come tipo")
    @SuppressWarnings("unchecked")
    void aSpanCopiesTheGrid() {
        Map<String, String> form = form("TIPO", "2026-10-05");
        form.put("w" + LifestyleGrid.index(0, 9), "A");
        form.put("w" + LifestyleGrid.index(1, 4), "L");
        form.put("per", "1");

        assertThat(service.save(ATHLETE, TODAY, form)).contains("TIPO");

        ArgumentCaptor<Collection<LocalDate>> weeks = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<LifestyleGrid> grid = ArgumentCaptor.forClass(LifestyleGrid.class);
        verify(repository).saveWeeks(eq(ATHLETE), weeks.capture(), grid.capture());
        assertThat(weeks.getValue()).as("dalla settimana aperta, per un mese")
                .containsExactlyElementsOf(LifestyleService.spanWeeks(LocalDate.of(2026, 10, 5), 1, HORIZON));
        assertThat(grid.getValue().at(LifestyleGrid.index(0, 9))).isEqualTo("A");
        verify(repository).saveSettings(ATHLETE, "TIPO", grid.getValue());
    }

    @Test
    @DisplayName("senza durata, e nei turni, si salva la sola settimana aperta")
    @SuppressWarnings("unchecked")
    void withoutASpanOnlyTheOpenWeek() {
        for (String mode : List.of("TIPO", "TURNI")) {
            LifestyleRepository repo = mock(LifestyleRepository.class);
            Map<String, String> form = form(mode, "2026-10-05");
            form.put("w" + LifestyleGrid.index(4, 11), "L");
            if (mode.equals("TURNI")) {
                form.put("per", "12");
            }

            assertThat(new LifestyleService(repo).save(ATHLETE, TODAY, form)).contains(mode);

            ArgumentCaptor<Collection<LocalDate>> weeks = ArgumentCaptor.forClass(Collection.class);
            verify(repo).saveWeeks(eq(ATHLETE), weeks.capture(), any());
            assertThat(weeks.getValue()).as(mode).containsExactly(LocalDate.of(2026, 10, 5));
        }
    }

    @Test
    @DisplayName("passare a un'altra settimana o a un altro mese salva la settimana aperta, e non la copia sulla durata")
    @SuppressWarnings("unchecked")
    void navigatingSavesOnlyTheOpenWeek() {
        Map<String, String> form = form("TIPO", "2026-09-28");
        form.put("w3", "A");
        form.put("per", "12");
        form.put("vai", "settimana:2026-10-05");

        assertThat(service.save(ATHLETE, TODAY, form)).isPresent();

        ArgumentCaptor<Collection<LocalDate>> weeks = ArgumentCaptor.forClass(Collection.class);
        verify(repository).saveWeeks(eq(ATHLETE), weeks.capture(), any());
        assertThat(weeks.getValue()).containsExactly(MONDAY);
        verify(repository).saveMode(ATHLETE, "TIPO");
        verify(repository, never()).saveSettings(any(), anyString(), any());
    }

    @Test
    @DisplayName("un valore che non e' uno dei tre, un giorno che non e' lunedi', una settimana passata, una durata sbagliata: niente")
    void aBadFormWritesNothing() {
        Map<String, String> badCell = form("TIPO", "2026-09-28");
        badCell.put("w3", "X");
        Map<String, String> badSpan = form("TIPO", "2026-09-28");
        badSpan.put("per", "7");

        for (Map<String, String> form : List.of(badCell, badSpan, form("TURNI", "2026-10-06"), form("TURNI", "2026-09-21"),
                form("TIPO", "2028-01-03"), form("ALTRO", "2026-09-28"), form("TIPO", "non-una-data"))) {
            assertThat(service.save(ATHLETE, TODAY, form)).as(form.toString()).isEmpty();
        }
        verify(repository, never()).saveWeeks(any(), any(), any());
        verify(repository, never()).saveSettings(any(), anyString(), any());
        verify(repository, never()).saveMode(any(), anyString());
    }

    @Test
    @DisplayName("la griglia e' 84 caratteri fra . A L, come la colonna")
    void theGridIsTheColumn() {
        assertThat(LifestyleGrid.empty().cells()).hasSize(84).matches("\\.{84}");
        assertThat(LifestyleGrid.fromForm(Map.of("w0", "A", "w83", "L"), "w").orElseThrow().cells())
                .startsWith("A").endsWith("L");
        assertThat(LifestyleGrid.fromForm(Map.of("w0", "a"), "w")).isEmpty();
        assertThat(new LifestyleGrid("L" + ".".repeat(83)).dayHasAny(0)).isTrue();
        assertThat(new LifestyleGrid("L" + ".".repeat(83)).dayHasAny(1)).isFalse();
    }
}
