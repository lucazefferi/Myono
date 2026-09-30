package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.LifestyleGrid;
import app.hybrx.repository.LifestyleRepository;
import app.hybrx.service.LifestyleService;

/**
 * «Stile di vita e orari» resa intera, con il layout (30/09): due griglie da 84 fasce ciascuna nel modulo - la settimana tipo e quella
 * dei turni -, il colore salvato sulla sua casella, le settimane del mese intere, e ogni comando che manda il modulo. La pagina resa
 * finisce anche in {@code target/orari/}, per guardarla.
 */
class TheLifestylePageRendersTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 30);

    static String render(boolean night) throws Exception {
        LifestyleRepository repository = mock(LifestyleRepository.class);
        char[] saved = ".".repeat(LifestyleGrid.SIZE).toCharArray();
        saved[LifestyleGrid.index(0, 9)] = 'A';
        saved[LifestyleGrid.index(1, 4)] = 'L';
        when(repository.settings(ATHLETE)).thenReturn(Optional.empty());
        Map<LocalDate, LifestyleGrid> weeks = new LinkedHashMap<>();
        weeks.put(LocalDate.of(2026, 9, 28), new LifestyleGrid(new String(saved)));
        when(repository.weeks(eq(ATHLETE), any(), any())).thenReturn(weeks);

        Map<String, Object> model = new HashMap<>();
        model.put("lifestyle", new LifestyleService(repository).page(ATHLETE, TODAY, YearMonth.of(2026, 9), null, night));
        model.put("daySlots", LifestyleGrid.DAY_SLOTS);
        model.put("nightSlots", LifestyleGrid.NIGHT_SLOTS);
        model.put("todayCol", 2);
        model.put("currentPath", "/orari");
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        String page = LayoutPages.render("user/lifestyle", model, true);
        Files.createDirectories(Path.of("target/orari"));
        Files.writeString(Path.of("target/orari/orari" + (night ? "-notte" : "") + ".html"), page);
        return page;
    }

    @Test
    @DisplayName("la pagina si rende intera, con la griglia della settimana aperta, il colore salvato e le settimane del mese")
    void thePageRenders() throws Exception {
        String page = render(false);

        assertThat(page.trim()).endsWith("</html>");
        assertThat(page).doesNotContain("??");
        assertThat(Pattern.compile("<select name=\"w\\d+\"").matcher(page).results().count()).as("una griglia, quella della settimana aperta")
                .isEqualTo(84);
        assertThat(page).containsPattern("class=\"ls-cell ls-day is-train\" data-d=\"0\" data-r=\"5\">\\s*<select name=\"w9\"")
                .containsPattern("class=\"ls-cell ls-day is-work\" data-d=\"1\" data-r=\"0\">\\s*<select name=\"w16\"");
        assertThat(page).as("il salva sta in cima al modulo, fermo sotto la barra")
                .containsPattern("<form id=\"lifestyle-form\"(?s:.*?)class=\"ls-save-bar\"(?s:.*?)class=\"card ls-card\"");
        assertThat(page).as("la settimana salvata e' cerchiata, e aperta; ogni settimana e' un bottone che la apre")
                .containsPattern("class=\"ls-week is-saved is-open\s*\"[^>]*value=\"settimana:2026-09-28\"|value=\"settimana:2026-09-28\"[^>]*class=\"ls-week is-saved is-open")
                .containsPattern("value=\"settimana:2026-09-21\"[^>]*\\sdisabled");
        assertThat(page).as("il mese dopo si raggiunge dal modulo").contains("value=\"mese:2026-10\"");
        assertThat(page).as("l'interruttore spento: ore diurne").containsPattern("id=\"ls-night\"[^>]*>")
                .doesNotContainPattern("id=\"ls-night\"[^>]*\\schecked");
        assertThat(render(true)).as("e acceso: ore notturne").containsPattern("id=\"ls-night\"[^>]*\\schecked");
    }

    @Test
    @DisplayName("il cassetto porta alla pagina, in «I miei piani», e si accende")
    void theDrawerLeadsHere() throws Exception {
        assertThat(render(false)).containsPattern("href=\"/orari\"\\s+aria-current=\"page\"");
    }
}
