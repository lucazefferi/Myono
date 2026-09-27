package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.repository.AccountResetRepository;

/**
 * Le frasi davanti a un'azione che non si annulla dicono quello che il codice fa (taglio 9, D7, 27/09).
 *
 * <p><b>Prima.</b> «Ricomincia da zero» diceva di cancellare «allenamenti, file caricati, sedute, schede
 * palestra, pasti, la chat e tutto ciò che il coach ricorda», e il reset cancellava anche le pesate, i
 * check-up, le gare e i loro risultati, gli infortuni, i record, i passi e le notti del telefono con il loro
 * consenso: chi leggeva la lista prima di premere pensava di tenere il suo storico del peso. «Mantenuti:
 * obiettivi» - e le gare e gli obiettivi con una data se ne andavano; la foto, che resta, non c'era. «Elimina
 * l'account» elencava attività, telemetria, memoria e file, senza i dati della salute (critica al piano,
 * E11). E «Elimina i dati importati» diceva «passi e allenamenti», e cancella anche le notti.
 *
 * <p><b>Come {@code NoteAgeingTest}</b>: la regola sta in due posti, l'elenco delle tabelle e la frase, e
 * questa prova li tiene insieme. Ogni tabella che il reset svuota ha la sua parola, nei due pacchetti; una
 * tabella nuova senza una voce qui fa rosso e chiede di aggiornare la frase. E le tabelle tenute di
 * proposito - lette da {@link AccountResetTest#DELIBERATELY_KEPT}, non riscritte - sono nella frase di
 * quello che resta.
 */
class TheResetSaysWhatItErasesTest {

    /** Ogni tabella che il reset svuota, e la parola che la nomina: in italiano e in inglese. */
    private static final Map<String, List<String>> GOES = new LinkedHashMap<>();

    static {
        GOES.put("health_consents", List.of("consenso", "consent"));
        GOES.put("import_jobs", List.of("file caricati", "uploaded files"));
        GOES.put("planned_sessions", List.of("attività programmate", "scheduled activities"));
        GOES.put("plan_proposals", List.of("settimane proposte", "proposed weeks"));
        GOES.put("macro_cycles", List.of("programmi", "programmes"));
        GOES.put("telemetry_samples", List.of("dettaglio", "detail"));
        GOES.put("activity_sources", List.of("allenamenti", "workouts"));
        GOES.put("activities", List.of("allenamenti", "workouts"));
        GOES.put("workout_sessions", List.of("sedute", "sessions"));
        GOES.put("training_plans", List.of("schede palestra", "gym schedules"));
        GOES.put("diet_plans", List.of("scheda alimentare", "eating plan"));
        GOES.put("nutrition_entries", List.of("pasti", "meals"));
        GOES.put("weight_entries", List.of("pesate", "weigh-ins"));
        GOES.put("daily_check_ins", List.of("check-up", "check-ups"));
        GOES.put("health_daily_steps", List.of("passi", "steps"));
        GOES.put("health_sleep_nights", List.of("notti", "nights"));
        GOES.put("chat_messages", List.of("chat", "chat"));
        GOES.put("chat_conversations", List.of("chat", "chat"));
        GOES.put("ai_memory", List.of("il coach ricorda", "the coach remembers"));
        GOES.put("dashboard_comments", List.of("commenti della home", "home's comments"));
        GOES.put("week_targets", List.of("bersagli delle settimane passate", "targets of past weeks"));
        GOES.put("athlete_injuries", List.of("infortuni", "injuries"));
        GOES.put("athlete_records", List.of("record scritti a mano", "hand-written records"));
        GOES.put("athlete_hidden_records", List.of("record nascosti", "hidden records"));
        GOES.put("athlete_results", List.of("risultati", "results"));
        GOES.put("athlete_events", List.of("gare, eventi e obiettivi con una data", "races, events and dated goals"));
    }

    /** Ogni tabella tenuta di proposito, e la parola che la nomina in quello che resta. */
    private static final Map<String, List<String>> STAYS = Map.of(
            "ai_calls", List.of("uso del coach", "coach use"),
            "health_request_limits", List.of("limiti del giorno", "day's limits"),
            "user_disciplines", List.of("discipline", "disciplines"),
            "user_goals", List.of("obiettivi", "goals"),
            "user_photos", List.of("foto", "photo"),
            "provider_connections", List.of("servizi collegati", "connected services"));

    @Test
    @DisplayName("ogni tabella che il reset svuota ha la sua parola in «cosa se ne va», nei due pacchetti")
    void everyTableIsNamed() throws IOException {
        String it = bundle("messages_it.properties").getProperty("reset.goes");
        String en = bundle("messages.properties").getProperty("reset.goes");

        for (String table : AccountResetRepository.clearedTables()) {
            assertThat(GOES).as("%s: il reset la svuota e la frase non la nomina - aggiungi la sua parola"
                    + " qui e in reset.goes, nei due pacchetti", table).containsKey(table);
            assertThat(it).as("reset.goes in italiano, per %s", table).contains(GOES.get(table).get(0));
            assertThat(en).as("reset.goes in inglese, per %s", table).contains(GOES.get(table).get(1));
        }
        assertThat(GOES.keySet()).as("e nessuna parola per una tabella che il reset non tocca piu'")
                .containsExactlyInAnyOrderElementsOf(AccountResetRepository.clearedTables());
    }

    @Test
    @DisplayName("e quello che resta di proposito è nella frase di quello che resta")
    void everyKeptTableIsNamed() throws IOException {
        String it = bundle("messages_it.properties").getProperty("reset.stays");
        String en = bundle("messages.properties").getProperty("reset.stays");

        for (String table : AccountResetTest.DELIBERATELY_KEPT) {
            assertThat(STAYS).as("%s resta, e la frase non lo dice", table).containsKey(table);
            assertThat(it).as("reset.stays in italiano, per %s", table).contains(STAYS.get(table).get(0));
            assertThat(en).as("reset.stays in inglese, per %s", table).contains(STAYS.get(table).get(1));
        }
    }

    @Test
    @DisplayName("«Elimina l'account» dice tutto, i dati della salute per nome")
    void theDeletionSaysEverything() throws IOException {
        assertThat(bundle("messages_it.properties").getProperty("privacy.delete.body"))
                .contains("tutti i tuoi dati", "passi", "notti", "consensi", "pesate", "Strava");
        assertThat(bundle("messages.properties").getProperty("privacy.delete.body"))
                .contains("all your data", "steps", "nights", "consents", "weigh-ins", "Strava");
    }

    @Test
    @DisplayName("«Elimina i dati importati» nomina le notti, che cancella")
    void thePhoneErasureNamesTheNights() throws IOException {
        Properties it = bundle("messages_it.properties");
        Properties en = bundle("messages.properties");
        for (String key : List.of("health.eraseConfirm", "health.deleted", "explain.health")) {
            assertThat(it.getProperty(key)).as(key).contains("notti");
            assertThat(en.getProperty(key)).as(key).contains("nights");
        }
    }

    private static Properties bundle(String name) throws IOException {
        Properties properties = new Properties();
        try (var in = TheResetSaysWhatItErasesTest.class.getClassLoader().getResourceAsStream(name)) {
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
