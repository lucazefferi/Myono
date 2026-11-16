package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;

/**
 * Calorie e carico di un «Altro» ricalcolati dalla lettura del suo nome, su un PostgreSQL vero (15/11, Luca: <i>«Se sport
 * è riconosciuto stima»</i>).
 *
 * <p>Un «Motocross» scritto per la prima volta si salva con il ripiego, 6 MET, perché il nome non è ancora letto. Quando
 * la lettura arriva, gli allenamenti con quel nome si ricalcolano: due istruzioni, non una per riga, con l'atleta in tutte
 * e due, e la riga dell'osservazione accanto ({@code activity_sources}) con gli stessi numeri, o una fonte tolta li
 * riporterebbe al ripiego.
 */
@SpringBootTest
@RequiresDocker
class ANamedWorkoutIsRepricedIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;

    private UUID workout(UUID athlete, String source, String sport, String title, Integer kcal) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, title,
                                        duration_s, moving_time_s, calories, training_load)
                VALUES (?, ?, ?, ?, now() - interval '1 hour', ?, ?, 3900, 3600, ?, 120.0)
                """, id, athlete, source, id.toString(), sport, title, kcal);
        return id;
    }

    private void observed(UUID athlete, UUID activity, String provider) {
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id, start_time, sport_type,
                                              title, duration_s, moving_time_s, calories, training_load, data_quality)
                VALUES (?, ?, ?, ?, ?, now() - interval '1 hour', 'OTHER', 'Motocross', 3900, 3600, 900, 120.0, 20)
                """, UUID.randomUUID(), athlete, activity, provider, activity.toString());
    }

    private Integer caloriesOf(UUID activity) {
        return jdbc.queryForObject("SELECT calories FROM activities WHERE id = ?", Integer.class, activity);
    }

    private BigDecimal loadOf(UUID activity) {
        return jdbc.queryForObject("SELECT training_load FROM activities WHERE id = ?", BigDecimal.class, activity);
    }

    @Test
    @DisplayName("solo gli «Altro» scritti dall'atleta si ricalcolano, insieme, e solo i suoi; con la loro osservazione")
    void onlyTheAthletesNamedWorkoutsAreRepriced() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "calorie-nome");
        UUID stranger = app.myono.ItUsers.insert(jdbc, "calorie-altro");

        UUID byHand = workout(athlete, "MANUAL", "OTHER", "Motocross", 900);
        UUID live = workout(athlete, "IN_APP", "OTHER", "MOTOCROSS 🏍", 900);
        observed(athlete, live, "IN_APP");
        UUID noWeight = workout(athlete, "MANUAL", "OTHER", "Motocross", null);
        UUID fromAWatch = workout(athlete, "GARMIN", "OTHER", "Motocross", null);
        UUID aRun = workout(athlete, "MANUAL", "RUNNING", "Corsa", 700);
        UUID theirs = workout(stranger, "MANUAL", "OTHER", "Motocross", 900);
        // Un motocross dal vivo a cui si è unito il Garmin (revisione del 15/11): la riga resta IN_APP, ma calorie e carico
        // sono dell'orologio, e il ricalcolo non li tocca.
        UUID withAWatch = workout(athlete, "IN_APP", "OTHER", "Motocross", 777);
        observed(athlete, withAWatch, "IN_APP");
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id, start_time, sport_type,
                                              duration_s, moving_time_s, calories, training_load, data_quality)
                VALUES (?, ?, ?, 'GARMIN', ?, now() - interval '1 hour', 'MOTOCROSS', 3900, 3600, 777, 150.0, 80)
                """, UUID.randomUUID(), athlete, withAWatch, "garmin-" + withAWatch);

        assertThat(activities.namedByTheAthlete(athlete))
                .extracting(ActivityQueryRepository.Named::id)
                .as("a mano o dal vivo, «Altro», dell'atleta").containsExactlyInAnyOrder(byHand, live, noWeight);
        assertThat(activities.namedByTheAthlete(athlete))
                .filteredOn(row -> row.id().equals(live)).singleElement()
                .extracting(ActivityQueryRepository.Named::seconds).as("il tempo in movimento").isEqualTo(3600);

        Map<UUID, ActivityQueryRepository.Priced> priced = new LinkedHashMap<>();
        priced.put(byHand, new ActivityQueryRepository.Priced(712, new BigDecimal("98.4")));
        priced.put(live, new ActivityQueryRepository.Priced(356, new BigDecimal("49.2")));
        priced.put(noWeight, new ActivityQueryRepository.Priced(null, new BigDecimal("98.4")));
        priced.put(fromAWatch, new ActivityQueryRepository.Priced(1, BigDecimal.ONE));
        priced.put(aRun, new ActivityQueryRepository.Priced(1, BigDecimal.ONE));
        priced.put(theirs, new ActivityQueryRepository.Priced(999, BigDecimal.TEN));
        priced.put(withAWatch, new ActivityQueryRepository.Priced(5, BigDecimal.ONE));
        assertThat(activities.repriceNamed(athlete, priced)).as("tre righe, in un'istruzione").isEqualTo(3);

        assertThat(caloriesOf(byHand)).isEqualTo(712);
        assertThat(loadOf(byHand)).isEqualByComparingTo("98.4");
        assertThat(caloriesOf(live)).isEqualTo(356);
        assertThat(caloriesOf(noWeight)).as("senza peso le calorie restano vuote, il carico si rifà").isNull();
        assertThat(loadOf(noWeight)).isEqualByComparingTo("98.4");
        assertThat(caloriesOf(theirs)).as("l'id di un altro atleta non si scrive").isEqualTo(900);
        assertThat(loadOf(theirs)).isEqualByComparingTo("120.0");
        assertThat(caloriesOf(fromAWatch)).as("un'attività importata non è un nome dell'atleta").isNull();
        assertThat(caloriesOf(aRun)).as("e una corsa non è «Altro»").isEqualTo(700);
        assertThat(caloriesOf(withAWatch)).as("con l'orologio unito i numeri sono suoi").isEqualTo(777);
        assertThat(loadOf(withAWatch)).isEqualByComparingTo("120.0");
        assertThat(jdbc.queryForMap("SELECT calories, training_load FROM activity_sources WHERE activity_id = ?", live))
                .as("e l'osservazione dal vivo, da cui l'allenamento si ricostruisce")
                .containsEntry("calories", 356).containsEntry("training_load", new BigDecimal("49.2"));
    }

    /**
     * <b>Il nome scritto, anche con l'orologio arrivato prima</b> (revisione del 15/11, Luca: <i>«Il titolo della carta deve
     * sempre dire lo sport inserito dall'utente o il nome inserito dall'utente»</i>). Quando il Garmin è arrivato prima della
     * registrazione dal vivo, la riga tiene la fonte dell'orologio, e la carta di «Attività recenti» diceva «Altro». Il nome
     * si legge dall'osservazione dell'atleta, nella query della carta.
     */
    @Test
    @DisplayName("la carta legge il nome scritto dall'osservazione dell'atleta, anche su una riga dell'orologio")
    void theNameIsTheAthletesEvenOnAWatchRow() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "nome-scritto");
        UUID watchFirst = workout(athlete, "GARMIN", "OTHER", "Motocross", 700);
        observed(athlete, watchFirst, "IN_APP");
        UUID byHand = workout(athlete, "MANUAL", "OTHER", "Zxq", 300);
        UUID imported = workout(athlete, "GARMIN", "OTHER", "Allenamento mattutino", 400);
        UUID aRun = workout(athlete, "MANUAL", "RUNNING", "Corsa", 500);

        Map<UUID, String> names = new LinkedHashMap<>();
        activities.since(athlete, java.time.Instant.now().minusSeconds(86_400), 20)
                .forEach(row -> names.put(row.id(), row.ownName()));
        assertThat(names.get(watchFirst)).as("l'orologio prima, poi la registrazione dal vivo").isEqualTo("Motocross");
        assertThat(names.get(byHand)).isEqualTo("Zxq");
        assertThat(names.get(imported)).as("solo importata: il titolo è del fornitore").isNull();
        assertThat(names.get(aRun)).as("uno sport noto si dice con il suo nome").isNull();
    }
}
