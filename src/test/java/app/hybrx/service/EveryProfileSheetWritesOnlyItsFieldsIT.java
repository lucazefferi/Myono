package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.controller.ProfileSheet;
import app.hybrx.dto.ProfileForm;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserPrincipal;

/**
 * Ogni foglio del profilo scrive le sue colonne e nessun'altra: dal modulo vero, attraverso il controller e il
 * servizio veri, su PostgreSQL (verifiche del taglio 9, 27/09).
 *
 * <p><b>Prima</b> la regola era provata solo per il peso: {@code TwoProfileSheetsBothLandIT} manda ogni foglio con
 * il modulo intero e i valori già salvati, e {@code EveryProfileSheetWritesOnlyItsFieldsTest} ha il servizio finto.
 * Un servizio che scriveva «Quanto ti muovi» da ogni foglio passava tutto, e nel codice vero il controller costruisce
 * un {@code ProfileForm} vuoto con i soli campi del foglio: salvare «Peso e altezza» avrebbe cancellato l'attività,
 * e lo stesso il nome, il sesso, la lingua.
 *
 * <p>Qui un'atleta con <b>tutti</b> i campi pieni; per ogni foglio un invio con i soli suoi campi, come lo manda la
 * pagina, e dopo cambiate solo le sue colonne. E ogni nome di {@link ProfileForm#FIELDS} ha la sua colonna e il suo
 * foglio: i nomi dei campi stanno in quattro posti - il modulo, i fogli, il servizio, il controller - e un nome
 * sbagliato in uno di loro è un campo che non si salva più, in silenzio (lo schema di {@code NoteAgeingTest}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class EveryProfileSheetWritesOnlyItsFieldsIT extends DatabaseIntegrationTestBase {

    /** La colonna di ogni campo del modulo. */
    private static final Map<String, String> COLUMN = Map.ofEntries(
            Map.entry("displayName", "display_name"), Map.entry("birthDate", "birth_date"),
            Map.entry("weightKg", "weight_kg"), Map.entry("heightCm", "height_cm"), Map.entry("maxHr", "max_hr"),
            Map.entry("sex", "sex"), Map.entry("lifestyle", "lifestyle"), Map.entry("athleteTypes", "athlete_types"),
            Map.entry("waistCm", "waist_cm"), Map.entry("neckCm", "neck_cm"), Map.entry("hipCm", "hip_cm"),
            Map.entry("preferredLanguage", "preferred_language"));

    /** Un valore nuovo per ogni campo, scritto come lo scrive l'atleta nel foglio. */
    private static final Map<String, String> TYPED = Map.ofEntries(
            Map.entry("displayName", "Giulia Nuova"), Map.entry("birthDate", "1990-05-05"),
            Map.entry("weightKg", "63,5"), Map.entry("heightCm", "170"), Map.entry("maxHr", "181"),
            Map.entry("sex", "male"), Map.entry("lifestyle", "sedentary"), Map.entry("athleteTypes", "runner"),
            Map.entry("waistCm", "81,5"), Map.entry("neckCm", "34"), Map.entry("hipCm", "96"),
            Map.entry("preferredLanguage", "en"));

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("ogni nome del modulo ha la sua colonna e sta in un foglio solo")
    void everyFieldHasAColumnAndOneSheet() {
        assertThat(COLUMN.keySet()).containsExactlyInAnyOrderElementsOf(ProfileForm.FIELDS);
        assertThat(TYPED.keySet()).containsExactlyInAnyOrderElementsOf(ProfileForm.FIELDS);
        Set<String> seen = new HashSet<>();
        for (ProfileSheet sheet : ProfileSheet.values()) {
            for (String field : sheet.fields()) {
                assertThat(seen.add(field)).as("%s in due fogli", field).isTrue();
            }
        }
        assertThat(seen).as("ogni campo del modulo ha il suo foglio").containsExactlyInAnyOrderElementsOf(ProfileForm.FIELDS);
    }

    @Test
    @DisplayName("un foglio salvato cambia le sue colonne, e le altre restano dove sono")
    void aSheetWritesOnlyItsColumns() throws Exception {
        for (ProfileSheet sheet : ProfileSheet.values()) {
            UUID athlete = anAthleteWithEverything();
            Map<String, Object> before = columns(athlete);

            MockHttpServletRequestBuilder send = post("/profile/" + sheet.id()).with(user(principal(athlete)))
                    .with(csrf());
            for (String field : sheet.fields()) {
                send = send.param(field, TYPED.get(field));
            }
            mvc.perform(send).andExpect(redirectedUrl("/profile"));

            Map<String, Object> after = columns(athlete);
            for (String field : ProfileForm.FIELDS) {
                String column = COLUMN.get(field);
                if (sheet.fields().contains(field)) {
                    assertThat(after.get(column)).as("%s: la sua colonna %s, scritta", sheet, column)
                            .isNotEqualTo(before.get(column));
                } else {
                    assertThat(after.get(column)).as("%s non tocca %s", sheet, column)
                            .isEqualTo(before.get(column));
                }
            }
        }
    }

    /** Un'atleta con ogni campo del profilo pieno, e la guida finita: il salvataggio torna al profilo. */
    private UUID anAthleteWithEverything() {
        UUID athlete = ItUsers.insert(jdbc, "ogni-foglio");
        jdbc.update("""
                UPDATE users SET display_name = 'Giulia', birth_date = DATE '1993-04-12', weight_kg = 62,
                       height_cm = 168, max_hr = 190, sex = 'female', lifestyle = 'active', athlete_types = '{hybrid}',
                       waist_cm = 80, neck_cm = 32, hip_cm = 94, preferred_language = 'it',
                       time_zone = 'Europe/Rome', onboarding_done_at = now()
                 WHERE id = ?""", athlete);
        return athlete;
    }

    private Map<String, Object> columns(UUID athlete) {
        // Come testo: un array torna come un oggetto del driver, e due letture dello stesso array non sono uguali.
        List<String> names = COLUMN.values().stream().map(column -> column + "::text AS " + column).toList();
        Map<String, Object> row = jdbc.queryForMap("SELECT " + String.join(", ", names)
                + " FROM users WHERE id = ?", athlete);
        return new LinkedHashMap<>(row);
    }

    private CurrentUserPrincipal principal(UUID athlete) {
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        return new CurrentUserPrincipal(new CurrentUser(athlete, email, "Giulia", Role.USER), "x", app.hybrx.model.AccountStatus.ACTIVE);
    }
}
