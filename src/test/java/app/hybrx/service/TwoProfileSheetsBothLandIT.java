package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.controller.ProfileSheet;
import app.hybrx.dto.ProfileForm;
import app.hybrx.model.Lifestyle;

/**
 * Due fogli del profilo salvati da due schede: tutti e due restano, e il peso vecchio non torna (taglio 9,
 * D4 e J2, 27/09), su PostgreSQL.
 *
 * <p><b>Prima.</b> Il profilo era un modulo solo che scriveva tutte le colonne. Aperto in due schede, salvo il
 * peso nuovo nella prima; nella seconda, aperta prima, cambio l'attività della settimana e salvo: il modulo
 * della seconda porta ancora il peso di quando l'ho aperta, e lo riscriveva - e lo registrava come pesata di
 * oggi, sopra quella appena fatta. Ora ogni foglio scrive i suoi campi ({@link ProfileSheet#fields()}).
 *
 * <p>La seconda prova intreccia davvero le due transazioni: con {@code @DynamicUpdate} sull'account ciascuna
 * scrive le colonne che ha cambiato, e nessuna riscrive la riga intera. Costruita per non bloccarsi: la prima
 * chiude quando la seconda aspetta sul lucchetto ({@code pg_stat_activity}) o ha già finito.
 */
@SpringBootTest
@RequiresDocker
class TwoProfileSheetsBothLandIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private UserService users;

    @Test
    @DisplayName("la scheda aperta prima salva l'attività, e il peso salvato nell'altra resta, anche come pesata")
    void aStaleTabDoesNotBringTheWeightBack() {
        UUID athlete = anAthleteAt62();

        ProfileForm firstTab = thePageAsOpened();
        firstTab.setWeightKg(new BigDecimal("64"));
        users.updateProfile(athlete, firstTab, ProfileSheet.CORPO.fields());

        ProfileForm secondTab = thePageAsOpened();
        secondTab.setLifestyle("sedentary");
        users.updateProfile(athlete, secondTab, ProfileSheet.ATTIVITA.fields());

        var profile = users.getProfile(athlete);
        assertThat(profile.weightKg()).as("il peso della prima scheda").isEqualByComparingTo("64");
        assertThat(profile.lifestyle()).isEqualTo(Lifestyle.SEDENTARY);
        assertThat(weighIns(athlete)).as("una pesata oggi, quella vera").containsExactly(new BigDecimal("64.00"));
    }

    @Test
    @DisplayName("due fogli salvati nello stesso istante: il peso e l'attività, tutti e due")
    void twoSheetsAtOnce() throws Exception {
        UUID athlete = anAthleteAt62();

        CountDownLatch bodyWritten = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> body = threads.submit(() -> transactions.executeWithoutResult(status -> {
                ProfileForm form = thePageAsOpened();
                form.setWeightKg(new BigDecimal("64"));
                users.updateProfile(athlete, form, ProfileSheet.CORPO.fields());
                bodyWritten.countDown();
                await(release);
            }));
            assertThat(bodyWritten.await(20, TimeUnit.SECONDS)).as("il peso è scritto, non chiuso").isTrue();
            Future<?> week = threads.submit(() -> {
                ProfileForm form = thePageAsOpened();
                form.setLifestyle("sedentary");
                users.updateProfile(athlete, form, ProfileSheet.ATTIVITA.fields());
            });
            long until = System.currentTimeMillis() + 20_000;
            while (!week.isDone() && !aTransactionWaitsOnALock() && System.currentTimeMillis() < until) {
                Thread.sleep(20);
            }
            release.countDown();
            body.get(20, TimeUnit.SECONDS);
            week.get(20, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            threads.shutdownNow();
        }

        var profile = users.getProfile(athlete);
        assertThat(profile.weightKg()).isEqualByComparingTo("64");
        assertThat(profile.lifestyle()).isEqualTo(Lifestyle.SEDENTARY);
    }

    /** Un'atleta di 62 kg, attiva, ibrida, con la sua pesata. */
    private UUID anAthleteAt62() {
        UUID athlete = ItUsers.insert(jdbc, "due-fogli");
        users.updateProfile(athlete, thePageAsOpened(), ProfileForm.FIELDS);
        return athlete;
    }

    /** Il modulo di tutta la pagina com'era aperta: quello che una scheda vecchia manderebbe. */
    private static ProfileForm thePageAsOpened() {
        ProfileForm form = new ProfileForm();
        form.setDisplayName("Atleta");
        form.setBirthDate(LocalDate.of(1993, 4, 12));
        form.setWeightKg(new BigDecimal("62"));
        form.setHeightCm(new BigDecimal("168"));
        form.setSex("female");
        form.setLifestyle("active");
        form.setAthleteTypes("hybrid");
        form.setPreferredLanguage("it");
        return form;
    }

    private List<BigDecimal> weighIns(UUID athlete) {
        return jdbc.queryForList(
                "SELECT weight_kg FROM weight_entries WHERE user_id = ? ORDER BY weighed_on",
                BigDecimal.class, athlete);
    }

    private boolean aTransactionWaitsOnALock() {
        Integer waiting = jdbc.queryForObject("""
                SELECT count(*) FROM pg_stat_activity
                WHERE wait_event_type = 'Lock' AND datname = current_database()
                """, Integer.class);
        return waiting != null && waiting > 0;
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(20, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
