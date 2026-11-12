package app.myono.service;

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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlanNudgeRepository;

/**
 * La query dell'avviso «Imposta il tuo piano» (V192) su PostgreSQL: «ha un piano» è la stessa regola degli «Aperti» di
 * «Piani di allenamento» ({@link PlanBookService#isOpen}), su ogni forma di piano, oppure una seduta scritta a mano ancora
 * da fare da oggi in poi (02/11); e il tocco è dell'atleta che l'ha fatto.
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

    /**
     * Le sedute scritte a mano contano come piano (Luca, 02/11: <i>«Le sedute scritte a mano devono contare come piano»</i>):
     * una seduta da fare, da oggi in poi, che nessun piano ha scritto ({@code macro_cycle_id} nullo). Il bordo è oggi; una
     * passata, una fatta, una di un piano chiuso e una di un altro atleta non contano.
     */
    @Test
    @DisplayName("una seduta scritta a mano da fare da oggi in poi è un piano; passata, fatta, d'un piano o d'altri no")
    void aHandWrittenSessionIsAPlan() {
        record Session(String name, int inDays, String status, boolean fromAPlan, boolean counts) {
        }
        List<Session> sessions = List.of(
                new Session("a mano, domani", 1, "PLANNED", false, true),
                new Session("a mano, fra tre settimane", 21, "PLANNED", false, true),
                new Session("a mano, oggi", 0, "PLANNED", false, true),
                new Session("a mano, ieri", -1, "PLANNED", false, false),
                new Session("a mano, oggi ma già fatta", 0, "DONE", false, false),
                new Session("a mano, domani ma saltata", 1, "SKIPPED", false, false),
                new Session("di un piano chiuso, domani", 1, "PLANNED", true, false));
        List<UUID> athletes = new ArrayList<>();
        for (Session session : sessions) {
            UUID athlete = ItUsers.insert(jdbc, "avviso-mano");
            athletes.add(athlete);
            UUID plan = null;
            if (session.fromAPlan()) {
                plan = UUID.randomUUID();
                jdbc.update("""
                        INSERT INTO macro_cycles (id, user_id, race_on, started_on, status)
                        VALUES (?, ?, ?, ?, 'ABANDONED')
                        """, plan, athlete, java.sql.Date.valueOf(TODAY.plusDays(30)),
                        java.sql.Date.valueOf(TODAY.minusDays(30)));
            }
            handWritten(athlete, TODAY.plusDays(session.inDays()), session.status(), plan);

            assertThat(nudges.of(athlete, TODAY).orElseThrow().hasPlan()).as(session.name()).isEqualTo(session.counts());
        }

        UUID mine = ItUsers.insert(jdbc, "avviso-mano-mio");
        UUID theirs = ItUsers.insert(jdbc, "avviso-mano-altrui");
        athletes.add(mine);
        athletes.add(theirs);
        handWritten(theirs, TODAY.plusDays(2), "PLANNED", null);
        assertThat(nudges.of(mine, TODAY).orElseThrow().hasPlan()).as("la seduta di un altro non è il mio piano")
                .isFalse();
        assertThat(nudges.of(theirs, TODAY).orElseThrow().hasPlan()).as("la sua sì").isTrue();

        for (UUID athlete : athletes) {
            jdbc.update("DELETE FROM users WHERE id = ?", athlete);
        }
    }

    private void handWritten(UUID athlete, LocalDate on, String status, UUID plan) {
        jdbc.update("""
                INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, macro_cycle_id)
                VALUES (?, ?, 'RUNNING', ?, ?, ?)
                """, UUID.randomUUID(), athlete, java.sql.Date.valueOf(on), status, plan);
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
