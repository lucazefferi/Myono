package app.myono.service;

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

import app.myono.repository.AccountResetRepository;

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
        // Il Cestino (V242, 20/11): le copie di quello che l'atleta ha eliminato.
        GOES.put("trash_items", List.of("il cestino", "the bin"));
        // La lettura del nome di uno sport «Altro» (V233) è delle sedute che lo nominano: la stessa frase.
        GOES.put("named_sport_loads", List.of("attività programmate", "scheduled activities"));
        // Il promemoria di una registrazione dal vivo aperta sul telefono (V234): e' degli allenamenti.
        GOES.put("open_live_recordings", List.of("allenamenti", "workouts"));
        GOES.put("macro_cycles", List.of("programmi", "programmes"));
        // Le date che un piano prepara (V128): se ne vanno con i piani, e la parola e' la loro.
        GOES.put("plan_events", List.of("programmi", "programmes"));
        GOES.put("macro_cycle_days", List.of("programmi", "programmes"));
        GOES.put("macro_cycle_cards", List.of("programmi", "programmes"));
        // L'esito di ogni piano (V306, 26/12): com'è andato, e se ne va con i programmi.
        GOES.put("plan_outcomes", List.of("il loro esito", "their outcome"));
        GOES.put("telemetry_samples", List.of("dettaglio", "detail"));
        GOES.put("activity_sources", List.of("allenamenti", "workouts"));
        GOES.put("activities", List.of("allenamenti", "workouts"));
        GOES.put("workout_sessions", List.of("sedute", "sessions"));
        GOES.put("training_plans", List.of("schede di allenamento", "training schedules"));
        // La risposta ai carichi del test di forza (V197) va con le schede: la frase le nomina già.
        GOES.put("test_load_answers", List.of("schede di allenamento", "training schedules"));
        GOES.put("training_plan_blocks", List.of("schede di allenamento", "training schedules"));
        GOES.put("training_plan_block_sets", List.of("schede di allenamento", "training schedules"));
        GOES.put("diet_plans", List.of("scheda alimentare", "eating plan"));
        // Gli alimenti di un pasto (V198) sono il pasto detto a pezzi: la parola e' la sua.
        GOES.put("nutrition_entry_items", List.of("pasti", "meals"));
        GOES.put("nutrition_entries", List.of("pasti", "meals"));
        // Il bilancio di ogni giorno (V271) è del grafico dei pasti: la stessa parola.
        GOES.put("nutrition_day_balances", List.of("pasti", "meals"));
        GOES.put("weight_entries", List.of("pesate", "weigh-ins"));
        GOES.put("daily_check_ins", List.of("check-up", "check-ups"));
        // Le analisi (V174): i referti, i loro valori e il consenso, con una parola sola.
        GOES.put("lab_consents", List.of("le analisi, con il loro consenso", "lab results, with their consent"));
        GOES.put("lab_reports", List.of("analisi", "lab results"));
        GOES.put("report_consents", List.of("i referti, con il loro consenso", "medical reports, with their consent"));
        GOES.put("medical_reports", List.of("i referti", "medical reports"));
        GOES.put("lab_values", List.of("analisi", "lab results"));
        GOES.put("health_daily_steps", List.of("passi", "steps"));
        GOES.put("health_sleep_nights", List.of("notti", "nights"));
        GOES.put("health_heart_days", List.of("battito a riposo", "resting heart rate"));
        GOES.put("chat_messages", List.of("chat", "chat"));
        // Il contesto di una risposta (V136) e' della chat: la frase che dice «la chat» lo copre.
        GOES.put("chat_turn_contexts", List.of("chat", "chat"));
        GOES.put("chat_conversations", List.of("chat", "chat"));
        // I messaggi che il coach scrive da solo (V206) sono della chat: la stessa frase.
        GOES.put("coach_nudges", List.of("chat", "chat"));
        GOES.put("ai_memory", List.of("il coach ricorda", "the coach remembers"));
        GOES.put("dashboard_comments", List.of("commenti della home", "home's comments"));
        // Il controllo del mattino (V183): la carta della home con il perché e la scelta.
        GOES.put("week_adaptations", List.of("controlli del mattino", "morning checks"));
        GOES.put("week_targets", List.of("bersagli delle settimane passate", "targets of past weeks"));
        GOES.put("athlete_injuries", List.of("infortuni", "injuries"));
        GOES.put("pain_reports", List.of("dolori segnalati", "reported pains"));
        GOES.put("pains_passed", List.of("dolori passati", "pains that have passed"));
        GOES.put("doms_reports", List.of("muscoli indolenziti", "sore muscles"));
        GOES.put("athlete_records", List.of("record scritti a mano", "hand-written records"));
        GOES.put("athlete_hidden_records", List.of("record nascosti", "hidden records"));
        GOES.put("athlete_results", List.of("risultati", "results"));
        GOES.put("athlete_events", List.of("gare, eventi e obiettivi con una data", "races, events and dated goals"));
        // Since 25/12 starting over begins from the onboarding: what it asks goes too.
        GOES.put("user_disciplines", List.of("le discipline", "disciplines"));
        GOES.put("user_goals", List.of("gli obiettivi", "your goals"));
        GOES.put("user_photos", List.of("la foto", "your photo"));
        GOES.put("athlete_weeks", List.of("Riorganizza la settimana", "Rearrange the week"));
        GOES.put("athlete_week_days", List.of("Riorganizza la settimana", "Rearrange the week"));
    }

    /** Ogni tabella tenuta di proposito, e la parola che la nomina in quello che resta. */
    private static final Map<String, List<String>> STAYS = Map.ofEntries(
            Map.entry("ai_calls", List.of("uso del coach", "coach use")),
            Map.entry("health_request_limits", List.of("limiti del giorno", "day's limits")),
            // Le letture spente da «I tuoi consensi» (V172): una scelta, come i giorni toccati in «Riorganizza».
            Map.entry("phone_reads_off", List.of("letture spente", "readings switched off")),
            // Quello che ha accettato entrando (V214, 07/11): un accordo detto resta detto.
            Map.entry("agreements", List.of("accordo del test", "test agreement")),
            // Le aperture dell'app e i cambi di piano (V246): conti dell'uso, come quelli del coach.
            Map.entry("app_opens", List.of("aperture dell'app", "app openings")),
            Map.entry("account_changes", List.of("cambi di piano", "plan changes")),
            // I telefoni delle notifiche (V258, 27/11): un collegamento del telefono, come la sessione.
            Map.entry("push_devices", List.of("telefoni delle notifiche", "notification phones")),
            // Chi segue e chi ha bloccato (V286, 13/12): persone, come il profilo.
            Map.entry("follows", List.of("chi segui", "who you follow")),
            Map.entry("follow_blocks", List.of("chi hai bloccato", "who you blocked")),
            Map.entry("workout_fires", List.of("i flame che hai dato", "the flames you gave")));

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
            if (table.equals("agreements")) {
                // La prova degli accordi del test resta anche dopo l'account (V214, 07/11, Luca: «devono rimanere anche a
                // noi disponibili per tutelarci»): la dice quello che resta, non quello che se ne va.
                assertThat(it.getProperty("privacy.delete.stays")).contains("accordo del test").contains("dieci anni");
                assertThat(en.getProperty("privacy.delete.stays")).contains("test agreement").contains("ten years");
                assertThat(goesIt).doesNotContain("accordo del test");
                continue;
            }
            assertThat(goesIt).as("privacy.delete.goes in italiano, per %s", table).contains(STAYS.get(table).get(0));
            assertThat(goesEn).as("privacy.delete.goes in inglese, per %s", table).contains(STAYS.get(table).get(1));
        }
        assertThat(goesIt).contains("l'account e il profilo");
        assertThat(goesEn).contains("your account and profile");
        assertThat(it.getProperty("privacy.delete.stays")).contains("copie di sicurezza").doesNotContainPattern("[0-9]");
        // E il reset: diceva «non ne resta una copia», e le copie di sicurezza fatte prima la tengono.
        assertThat(it.getProperty("reset.exportFirst")).contains("copie di sicurezza").doesNotContain("non ne resta una copia");
        assertThat(en.getProperty("reset.exportFirst")).contains("backups").doesNotContain("there is no copy");
        assertThat(en.getProperty("privacy.delete.stays")).contains("backups").doesNotContainPattern("[0-9]");
    }

    @Test
    @DisplayName("«Elimina i dati importati» nomina le notti e i file .FIT, che cancella, e quello che resta")
    void thePhoneErasureNamesTheNights() throws IOException {
        Properties it = bundle("messages_it.properties");
        Properties en = bundle("messages.properties");
        for (String key : List.of("health.erase.goes", "health.deleted", "explain.health")) {
            assertThat(it.getProperty(key)).as(key).contains("notti").contains(".FIT");
            assertThat(en.getProperty(key)).as(key).contains("nights").contains(".FIT");
        }
        assertThat(it.getProperty("health.erase.stays")).contains("registrati con Myono").contains("scritti a mano");
        assertThat(it.getProperty("health.erase.note")).as("un .FIT non ha una copia").contains("caricati di nuovo");
    }

    private static Properties bundle(String name) throws IOException {
        Properties properties = new Properties();
        try (var in = TheResetSaysWhatItErasesTest.class.getClassLoader().getResourceAsStream(name)) {
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
