package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.NewActivity;
import app.myono.model.SportType;
import app.myono.service.ActivityService;

/**
 * Il segno del telefono «già nelle attive del mio giorno» (V243, Davide 20/11: «Alimentazione e home devono mostrare il
 * totale delle attive della giornata + allenamenti fatti»): scritto sull'osservazione del telefono, letto dalla query delle
 * calorie, e un'app di prima, che non lo manda, non cancella quello che c'è.
 */
@SpringBootTest
@RequiresDocker
class ThePhoneSaysWhatIsInItsDayIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityService activities;
    @Autowired private ActivityQueryRepository energy;

    @Test
    @DisplayName("il segno si scrive, si legge, e un segno assente non lo cancella")
    void theSignIsWrittenAndRead() {
        UUID athlete = ItUsers.insert(jdbc, "giorno-del-telefono");
        Instant start = Instant.now().minusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        activities.createWithResult(athlete, new NewActivity(start, SportType.STRENGTH.id(), 3000, null, null, null, null,
                null, null, null, null, null, 472, null, "hk-palestra", "HEALTHKIT"), "Palestra");

        assertThat(energy.energySince(athlete, start.minusSeconds(60))).singleElement()
                .satisfies(row -> assertThat(row.fromPhone()).isTrue())
                .satisfies(row -> assertThat(row.inThePhoneDay()).as("senza segno si somma").isFalse());

        activities.markThePhoneDay(athlete, "HEALTHKIT", "hk-palestra", true);
        assertThat(energy.energySince(athlete, start.minusSeconds(60))).singleElement()
                .satisfies(row -> assertThat(row.inThePhoneDay()).isTrue());

        activities.markThePhoneDay(athlete, "HEALTHKIT", "hk-palestra", null);
        assertThat(energy.energySince(athlete, start.minusSeconds(60))).singleElement()
                .satisfies(row -> assertThat(row.inThePhoneDay()).as("un'app di prima non lo toglie").isTrue());

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }
}
