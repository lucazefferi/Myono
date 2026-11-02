package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.repository.MacroCycleRepository;
import app.hybrx.repository.PlanNudgeRepository;

/**
 * La query dell'avviso «Imposta il tuo piano» (V192) su PostgreSQL: «ha un piano» è la stessa regola degli «Aperti» di
 * «Piani di allenamento» ({@link PlanBookService#isOpen}), su ogni forma di piano; e il tocco è dell'atleta che l'ha fatto.
 */
@SpringBootTest
@RequiresDocker
class ThePlanNudgeIT extends DatabaseIntegrationTestBase {

    /** Il giorno della prova, fissato: le date dei piani si contano da qui e non dall'orologio vero. */
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 2);

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlanNudgeRepository nudges;

    @Autowired
    private MacroCycleRepository plans;

    /** Una forma di piano: lo stato, la gara del generatore, senza fine, il tipo, e la fine in giorni da oggi. */
    private record Shape(String name, String status, String goal, boolean openEnded, String kind, int endsIn) {
    }

    @Test
    @DisplayName("«ha un piano» dice quello che dice la pagina dei piani, per ogni forma di piano")
    void hasAPlanIsWhatThePlansPageCallsOpen() {
        List<Shape> shapes = List.of(
                new Shape("in corso, finisce fra un mese", "ACTIVE", null, false, "GENERATED", 30),
                new Shape("in corso, finisce oggi", "ACTIVE", null, false, "GENERATED", 0),
                new Shape("in corso, finito ieri", "ACTIVE", null, false, "GENERATED", -1),
                new Shape("blocco verso una gara già corsa", "ACTIVE", "MARATHON", false, "GENERATED", -10),
                new Shape("senza fine", "ACTIVE", null, true, "SCHEDULES", -5),
                new Shape("di schede in pausa", "PAUSED", null, false, "SCHEDULES", -5),
                new Shape("finito", "FINISHED", null, false, "GENERATED", 30),
                new Shape("abbandonato", "ABANDONED", "HYROX", false, "GENERATED", 30),
                new Shape("fuso in un altro", "MERGED", null, false, "GENERATED", 30));
        List<UUID> athletes = new ArrayList<>();
        int open = 0;
        for (Shape shape : shapes) {
            UUID athlete = ItUsers.insert(jdbc, "avviso-piano");
            athletes.add(athlete);
            UUID plan = UUID.randomUUID();
            LocalDate end = TODAY.plusDays(shape.endsIn());
            jdbc.update("""
                    INSERT INTO macro_cycles (id, user_id, goal, race_on, started_on, status, open_ended, kind)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, plan, athlete, shape.goal(), java.sql.Date.valueOf(end),
                    java.sql.Date.valueOf(end.minusDays(60)), shape.status(), shape.openEnded(), shape.kind());

            boolean thePage = PlanBookService.isOpen(plans.findByIdAndUserId(plan, athlete).orElseThrow(), TODAY);
            boolean theQuery = nudges.of(athlete, TODAY).orElseThrow().hasPlan();
            assertThat(theQuery).as(shape.name()).isEqualTo(thePage);
            open += thePage ? 1 : 0;
        }
        // La prova non vale niente se tutte le forme cadono dalla stessa parte.
        assertThat(open).as("aperti").isEqualTo(5);

        UUID none = ItUsers.insert(jdbc, "avviso-senza");
        athletes.add(none);
        assertThat(nudges.of(none, TODAY).orElseThrow()).isEqualTo(new PlanNudgeRepository.Seen(null, false));
        assertThat(nudges.of(UUID.randomUUID(), TODAY)).as("un account che non c'è").isEmpty();

        for (UUID athlete : athletes) {
            jdbc.update("DELETE FROM users WHERE id = ?", athlete);
        }
    }

    @Test
    @DisplayName("il tocco si scrive sull'atleta che l'ha fatto, e il piano di un altro non conta per me")
    void theTapAndThePlanAreTheAthletesOwn() {
        UUID mine = ItUsers.insert(jdbc, "avviso-mio");
        UUID theirs = ItUsers.insert(jdbc, "avviso-altrui");
        jdbc.update("""
                INSERT INTO macro_cycles (id, user_id, race_on, started_on, open_ended)
                VALUES (?, ?, ?, ?, true)
                """, UUID.randomUUID(), theirs, java.sql.Date.valueOf(TODAY.plusDays(30)), java.sql.Date.valueOf(TODAY));
        Instant tapped = Instant.parse("2026-10-30T18:21:00Z");

        nudges.tapped(theirs, tapped);

        assertThat(nudges.of(mine, TODAY).orElseThrow()).as("io: nessun tocco, nessun piano")
                .isEqualTo(new PlanNudgeRepository.Seen(null, false));
        assertThat(nudges.of(theirs, TODAY).orElseThrow()).as("l'altro: il suo tocco, il suo piano")
                .isEqualTo(new PlanNudgeRepository.Seen(tapped, true));

        Instant again = tapped.plusSeconds(7 * 24 * 3600);
        nudges.tapped(mine, again);
        assertThat(nudges.of(mine, TODAY).orElseThrow().tappedAt()).isEqualTo(again);
        assertThat(nudges.of(theirs, TODAY).orElseThrow().tappedAt()).as("il mio tocco non sposta il suo")
                .isEqualTo(tapped);

        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", mine, theirs);
    }
}
