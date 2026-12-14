package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.Notice;
import app.myono.dto.NoticeCounts;
import app.myono.dto.Person;
import app.myono.service.NoticeService.NoticesPage;
import app.myono.view.LayoutPages;
import app.myono.view.TemplatePages;

/**
 * «Notifiche» (14/12) with the real template: a flame says who gave it to which discipline and opens that workout, a follow
 * says who and offers «Ricambia», the new ones above the seen ones, and how long ago in words. And the top bar's flame turns
 * all red, with no dot, when something is new.
 */
class TheNoticesRenderTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final Instant NOW = Instant.parse("2026-12-14T17:00:00Z");
    private static final UUID RUN = UUID.fromString("00000000-0000-0000-0000-0000000000b1");

    private static Person person(String name, String code, boolean iFollow) {
        return new Person(UUID.randomUUID(), code, name, iFollow, false, false, null, null, 0);
    }

    private static Map<String, Object> model(List<Notice> rows) {
        Map<String, Object> model = new HashMap<>();
        model.put("noticesPage", new NoticesPage(rows, 0, false));
        model.put("notices", NoticeCounts.NONE);
        model.put("noticeNow", AthleteNow.at(ROME, NOW));
        model.put("when", new AthleteTimeFormat(ROME));
        return model;
    }

    @Test
    @DisplayName("un flame nuovo e un follow già visto: le frasi, dove porta il tocco, «Ricambia» e quanto tempo fa")
    void theRows() {
        Notice flame = new Notice(Notice.Kind.FLAME, person("Anna Bianchi", "0123456789aa", true), RUN, "RUNNING",
                NOW.minusSeconds(2 * 3600), true);
        Notice follow = new Notice(Notice.Kind.FOLLOW, person("Marco Rossi", "0123456789bb", false), null, null,
                Instant.parse("2026-12-13T09:00:00Z"), false);

        String page = TemplatePages.main("notices/index", model(List.of(flame, follow)));

        assertThat(page).contains("Anna Bianchi ha assegnato un flame alla tua attività di corsa")
                .contains("/activities/" + RUN).contains("2 ore fa");
        assertThat(page).contains("Marco Rossi ha iniziato a seguirti").contains("/persone/p/0123456789bb/segui")
                .contains("Ricambia").contains("ieri");
        assertThat(page.indexOf("Nuove")).as("le nuove sopra").isLessThan(page.indexOf("Prima"));
        assertThat(page.indexOf("Anna Bianchi")).isLessThan(page.indexOf("Marco Rossi"));
        assertThat(page.split("notif-row is-new", -1)).as("solo il flame è nuovo").hasSize(2);
    }

    @Test
    @DisplayName("senza notifiche, «Trova chi seguire»")
    void theEmptyPage() {
        String page = TemplatePages.main("notices/index", model(List.of()));

        assertThat(page).contains("/persone").contains("Trova chi seguire").doesNotContain("notif-row");
    }

    @Test
    @DisplayName("qualcosa di nuovo accende tutta la fiamma in alto, senza pallino; niente di nuovo, la fiamma resta spenta")
    void theFlameLightsUp() {
        Map<String, Object> lit = model(List.of());
        lit.put("notices", new NoticeCounts(3, 2));
        String page = LayoutPages.render("notices/index", lit, true);
        String quiet = LayoutPages.render("notices/index", model(List.of()), true);

        assertThat(page).containsPattern("class=\"rbtn notif-btn is-lit\"").contains("notif-bubble")
                .doesNotContain("notif-dot");
        assertThat(quiet).contains("class=\"rbtn notif-btn\"").doesNotContain("is-lit").doesNotContain("notif-bubble");
    }
}
