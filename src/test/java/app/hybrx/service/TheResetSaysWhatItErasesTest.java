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
        GOES.put("macro_cycles", List.of("programmi", "programmes"));
        // Le date che un piano prepara (V128): se ne vanno con i piani, e la parola e' la loro.
        GOES.put("plan_events", List.of("programmi", "programmes"));
        GOES.put("macro_cycle_days", List.of("programmi", "programmes"));
        GOES.put("telemetry_samples", List.of("dettaglio", "detail"));
        GOES.put("activity_sources", List.of("allenamenti", "workouts"));
        GOES.put("activities", List.of("allenamenti", "workouts"));
        GOES.put("workout_sessions", List.of("sedute", "sessions"));
        GOES.put("training_plans", List.of("schede di allenamento", "training schedules"));
        GOES.put("training_plan_blocks", List.of("schede di allenamento", "training schedules"));
        GOES.put("training_plan_block_sets", List.of("schede di allenamento", "training schedules"));
        GOES.put("diet_plans", List.of("scheda alimentare", "eating plan"));
        GOES.put("nutrition_entries", List.of("pasti", "meals"));
        GOES.put("weight_entries", List.of("pesate", "weigh-ins"));
        GOES.put("daily_check_ins", List.of("check-up", "check-ups"));
        GOES.put("health_daily_steps", List.of("passi", "steps"));
        GOES.put("health_sleep_nights", List.of("notti", "nights"));
        GOES.put("chat_messages", List.of("chat", "chat"));
        // Il contesto di una risposta (V136) e' della chat: la frase che dice «la chat» lo copre.
        GOES.put("chat_turn_contexts", List.of("chat", "chat"));
        GOES.put("chat_conversations", List.of("chat", "chat"));
        GOES.put("ai_memory", List.of("il coach ricorda", "the coach remembers"));
        GOES.put("dashboard_comments", List.of("commenti della home", "home's comments"));
        GOES.put("week_targets", List.of("bersagli delle settimane passate", "targets of past weeks"));
        GOES.put("athlete_injuries", List.of("infortuni", "injuries"));
        GOES.put("pain_reports", List.of("dolori segnalati", "reported pains"));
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
            "athlete_lifestyle", List.of("orari", "hours"),
            "athlete_lifestyle_weeks", List.of("orari", "hours"),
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

    /**
     * «Strava riporta la sua cronologia alla prossima sincronizzazione» era falso (verifiche del taglio 9, 27/09).
     * Il reset tiene la connessione, e con lei il suo cursore ({@code last_synced_at}, provato su PostgreSQL in
     * {@code TheResetKeepsWhatItPromisesIT}); la sincronizzazione chiede a Strava solo quello che è arrivato dopo
     * il cursore: gli allenamenti Strava cancellati non tornano, arrivano quelli nuovi. La frase dice questo, e
     * non promette una cronologia che non arriva. Riportarli indietro (il cursore azzerato: trenta giorni) è una
     * domanda per Luca (DA-FARE §23).
     */
    @Test
    @DisplayName("Strava resta collegato, e la frase non promette che gli allenamenti cancellati tornino")
    void stravaDoesNotBringTheErasedWorkoutsBack() throws IOException {
        assertThat(AccountResetRepository.clearedTables()).as("la connessione resta, con il suo cursore")
                .doesNotContain("provider_connections");
        String it = bundle("messages_it.properties").getProperty("reset.stays");
        String en = bundle("messages.properties").getProperty("reset.stays");

        assertThat(it).doesNotContain("cronologia").contains("Strava resta collegato")
                .contains("gli allenamenti Strava cancellati non tornano");
        assertThat(en).doesNotContain("history").contains("Strava stays connected")
                .contains("the Strava workouts erased do not come back");
    }

    /**
     * «Elimina l'account» dice tutto quello che se ne va, con le parole del reset, e quello che resta (verifiche
     * del taglio 9, 27/09). Diceva «tutti i tuoi dati» e poi un elenco più corto di quello del reset: mancavano gli
     * obiettivi e le discipline, le attività programmate e i programmi, la scheda alimentare, i commenti della home,
     * i bersagli delle settimane, i conteggi del coach, il profilo - letto come elenco, sembrava che restassero. E non
     * diceva cosa resta: le copie di sicurezza del database fatte prima (OPERAZIONI §4), senza un numero di giorni
     * perché OPERAZIONI non lo scrive (una domanda per Luca, DA-FARE §23).
     */
    @Test
    @DisplayName("«Elimina l'account» dice tutto, con le parole del reset, e cosa resta")
    void theDeletionSaysEverything() throws IOException {
        Properties it = bundle("messages_it.properties");
        Properties en = bundle("messages.properties");
        String goesIt = it.getProperty("privacy.delete.goes");
        String goesEn = en.getProperty("privacy.delete.goes");
        for (String table : AccountResetRepository.clearedTables()) {
            assertThat(goesIt).as("privacy.delete.goes in italiano, per %s", table).contains(GOES.get(table).get(0));
            assertThat(goesEn).as("privacy.delete.goes in inglese, per %s", table).contains(GOES.get(table).get(1));
        }
        for (String table : AccountResetTest.DELIBERATELY_KEPT) {
            if (!"provider_connections".equals(table)) {
                assertThat(goesIt).as("privacy.delete.goes in italiano, per %s", table).contains(STAYS.get(table).get(0));
                assertThat(goesEn).as("privacy.delete.goes in inglese, per %s", table).contains(STAYS.get(table).get(1));
            }
        }
        assertThat(goesIt).contains("l'account e il profilo", "Strava viene scollegato", "impostazioni di Strava");
        assertThat(goesEn).contains("your account and profile", "Strava is disconnected", "Strava's settings");
        assertThat(it.getProperty("privacy.delete.stays")).contains("copie di sicurezza").doesNotContainPattern("[0-9]");
        // E il reset: diceva «non ne resta una copia», e le copie di sicurezza fatte prima la tengono.
        assertThat(it.getProperty("reset.exportFirst")).contains("copie di sicurezza").doesNotContain("non ne resta una copia");
        assertThat(en.getProperty("reset.exportFirst")).contains("backups").doesNotContain("there is no copy");
        assertThat(en.getProperty("privacy.delete.stays")).contains("backups").doesNotContainPattern("[0-9]");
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
