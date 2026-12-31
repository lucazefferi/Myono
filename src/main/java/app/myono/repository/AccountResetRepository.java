package app.myono.repository;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Takes one athlete back to the day they signed up: everything recorded goes, and so does the profile; the account stays.
 *
 * <p>Deliberately not {@code deleteAll()} on ten Spring Data repositories. This is a destructive
 * operation whose whole value is that it misses nothing, and ten calls in ten places is ten chances
 * to forget one when a table is added. Here it is one list, in one file, in an order the foreign
 * keys accept — and the test that walks the schema is what keeps the list honest.
 *
 * <p><b>Quattro tabelle mancavano, e non per una decisione: erano nate dopo.</b> weight_entries,
 * planned_sessions, plan_proposals (tolta da V153) e diet_plans hanno tutte user_id e nessuna delle due liste le
 * nominava, quindi il pulsante che promette di cancellare quello che l'atleta ha registrato lasciava
 * in piedi l'intero storico del peso. Ora ci sono. La coerenza che decide e' questa: se se ne va la
 * scheda di palestra se ne va anche quella alimentare, e quello che e' stato pianificato o proposto
 * a partire da un allenamento non sopravvive all'allenamento.
 *
 * <p><b>Two things are deliberately not deleted, and each has a reason.</b>
 *
 * <ul>
 *   <li><b>{@code ai_calls}</b>, the spending ledger. It is what the daily cap is counted from, so
 *       clearing it would hand the athlete a fresh twenty-five interactions on demand — a reset
 *       button that is also a way around the limit. The ledger is a record of what was billed, not
 *       of what the athlete did, and a bill does not stop existing because the training was erased.
 *   <li><b>the account itself</b>: how the athlete signs in, their plan, what they agreed to, the language and the look,
 *       and the people they follow or have blocked ({@link #KEPT_COLUMNS}).
 * </ul>
 *
 * <p>Until 25/12 the profile, the photo, the goals and the disciplines stayed too; since then starting over begins from
 * the onboarding, so what the onboarding asks is erased with the rest.
 */
@Repository
public class AccountResetRepository {

    /**
     * The gates, cleared first by both erasures: the rows a job in flight holds from its first step.
     *
     * <p>Per primi i cancelli (taglio 9, 27/09; dal 25/10 anche quello delle analisi). Un caricamento dal telefono
     * aggiorna il suo consenso prima di scrivere (HealthConsentRepository.readUnderConsent), un'importazione .FIT prende la riga del suo lavoro
     * (ImportJobRepository.holdForImport): chi cancella li aspetta qui, senza tenere niente, e le cancellazioni
     * che seguono vedono quello che hanno scritto. Dopo, come erano prima nel reset, i passi di un caricamento a
     * meta' restavano sotto un consenso ritirato (critica al piano, E1), e le sedute cancellate prima dei lavori
     * erano un deadlock con l'importazione che ne chiude una (E6): un 500 su «Ricomincia da zero». <b>E la
     * cancellazione dell'account</b>, che cominciava da {@code DELETE FROM users}: prendeva la riga dell'atleta,
     * la cascata aspettava il cancello, e il lavoro, alla sua prima riga figlia di {@code users}, aspettava la
     * riga dell'atleta - un deadlock, e l'account restava (verifiche del taglio 9, 27/09). Anche lei passa da
     * {@link #takeTheGates} per prima cosa.
     */
    private static final String[] GATES = {
        "health_consents",
        "import_jobs",
        // Il consenso alle analisi (V174, 25/10): il salvataggio di un referto lo aggiorna per primo
        // (LabRepository.saveUnderConsent), come un caricamento dal telefono il suo.
        "lab_consents",
        // Il consenso ai referti medici (V237, 20/11): il salvataggio di un referto lo legge nella stessa istruzione
        // (MedicalReportRepository.saveUnderConsent).
        "report_consents",
    };

    /**
     * The tables after the gates, in the order they are cleared.
     *
     * <p>Every table here with a {@code user_id} of its own, children before parents where one
     * points at another ({@code telemetry_samples} before {@code activities}, {@code chat_messages}
     * before {@code chat_conversations}), so no row points at nothing for an instant. The tables
     * without a {@code user_id} - the plan's exercises and sets, a session's notes and set logs -
     * fall by {@code ON DELETE CASCADE} with their parent.
     *
     * <p>{@code import_jobs} is cleared explicitly rather than left to the {@code SET NULL} on its
     * activity: a job whose activity has gone is a row saying a file was once imported, pointing at
     * nothing. It is one of the {@link #GATES}, with the health consents.
     */
    private static final String[] TABLES = {
        // Poi le sedute pianificate, che puntano a righe qui sotto:
        // planned_sessions ha ON DELETE SET NULL verso training_plans e activities, quindi
        // cancellarle dopo lascerebbe per un istante righe che indicano il nulla. L'ordine costa
        // niente e toglie il dubbio.
        "planned_sessions",
        // Il Cestino (V242, 20/11): le copie di quello che l'atleta ha eliminato. Ricominciando da capo non resta
        // niente da ripristinare, o «Ripristina» rimetterebbe una seduta nell'account appena svuotato.
        "trash_items",
        // Cosa carica uno sport «Altro» per il nome scritto in una seduta (V233): se ne va con le sedute che lo
        // nominavano. Riscritto lo stesso nome, si rilegge.
        "named_sport_loads",
        // La registrazione dal vivo che il telefono ha detto di avere aperta (V234): un promemoria, e ricominciando da
        // capo non c'e' piu' niente da ricordare. La copia sul telefono resta sul telefono.
        "open_live_recordings",
        // Quali date prepara un piano (V128): se ne vanno con il piano e con la data, che qui sotto se ne
        // vanno tutti e due - nominata lo stesso, perche' l'elenco e' la risposta a «cosa cancella il
        // reset» e una tabella che c'e' solo per cascata e' una tabella che la prova non vede.
        "plan_events",
        // La settimana tipo di un piano di schede (V150): se ne va con il piano e con la scheda per CASCADE, ma porta
        // lo user_id, e l'elenco nomina ogni tabella dell'atleta prima delle madri.
        "macro_cycle_days",
        // Le schede dell'atleta dentro un piano scritto da Myono (V193): come la settimana tipo, se ne vanno con il piano e
        // con la scheda per CASCADE, e l'elenco le nomina prima delle madri.
        "macro_cycle_cards",
        // Il blocco di preparazione verso una gara. Dopo le sedute pianificate, che gli puntano con
        // ON DELETE SET NULL - la ragione per cui planned_sessions apre la lista. (Stava anche prima
        // di athlete_events per macro_cycles.event_id, tolta il 24/09 con V114: scan S-164.)
        //
        // Cancellato e non tenuto. E' un contratto con una data - "dodici settimane verso il 20
        // dicembre" - e "ricomincia da capo" non puo' lasciare aperta una preparazione verso una
        // gara di una stagione che non esiste piu'. Sarebbe anche l'unico modo di ritrovarsi con un
        // blocco attivo e nessuna seduta dentro, cioe' un'etichetta "settimana 4 di 12" sopra una
        // striscia vuota.
        "macro_cycles",
        // L'esito dei piani (V306, 26/12): la storia dei piani che non ci sono più, che se ne va con loro.
        "plan_outcomes",
        "telemetry_samples",
        "activity_sources",
        "activities",
        "workout_sessions",
        // I blocchi di una scheda (V149) e le loro serie (V157): se ne vanno con la scheda per CASCADE, ma portano lo
        // user_id e l'elenco nomina ogni tabella dell'atleta, prima della madre.
        "training_plan_block_sets",
        "training_plan_blocks",
        // La risposta ai carichi del test di forza (V197): se ne va con la scheda e con il risultato per CASCADE, ma porta lo
        // user_id, e l'elenco nomina ogni tabella dell'atleta prima delle madri.
        "test_load_answers",
        "training_plans",
        "diet_plans",
        // Gli alimenti di un pasto (V198): se ne vanno con il pasto per CASCADE, ma portano lo user_id, e l'elenco nomina
        // ogni tabella dell'atleta prima della madre.
        "nutrition_entry_items",
        // Il bilancio di ogni giorno (V271, 01/12): l'obiettivo e le attive del grafico «Deficit e surplus», che vive con i
        // pasti e se ne va con loro.
        "nutrition_day_balances",
        "nutrition_entries",
        "weight_entries",
        "daily_check_ins",
        // Le analisi (V174): cose successe, come le pesate. I valori prima dei referti, che li portano per CASCADE.
        "lab_values",
        "lab_reports",
        // I referti medici (V237, 20/11): cose successe, come le analisi.
        "medical_reports",
        "health_daily_steps",
        "health_sleep_nights",
        // Il battito a riposo e la HRV (V278, 09/12), come il sonno.
        "health_heart_days",
        // Il contesto di una risposta (V136): se ne andrebbe con chat_messages per CASCADE, ma l'elenco
        // nomina ogni tabella dell'atleta, e prima della risposta a cui e' legato.
        "chat_turn_contexts",
        // I segni dei messaggi che il coach scrive da solo (V206): con la chat se ne vanno anche loro, o i motivi di oggi
        // non si riscriverebbero nella chat nuova.
        "coach_nudges",
        "chat_messages",
        "chat_conversations",
        "ai_memory",
        "dashboard_comments",
        // Il controllo del mattino (V183): il racconto di giornate che con il reset non esistono piu'.
        "week_adaptations",
        // I bersagli congelati delle settimane passate. Cancellati e non tenuti: sono una
        // fotografia di allenamenti che con il reset non esistono piu', e tenerli farebbe giudicare
        // la prima settimana dopo il reset contro numeri di un atleta che ha appena azzerato tutto.
        // Le discipline correnti restano - sono una preferenza, non un dato registrato - ed e' la
        // ragione per cui quelle due tabelle stanno da due parti diverse di questo elenco.
        "week_targets",
        // Gli infortuni e i record scritti a mano. Cancellati, con la stessa regola di tutto il
        // resto di questo elenco: sono cose che sono SUCCESSE, non chi e' l'atleta. Un record
        // dichiarato e' il racconto di una prestazione; le discipline restano perche' sono una
        // preferenza. E chi preme "ricomincia da capo" con dentro un infortunio aperto lo
        // riscrive in dieci secondi - lasciarglielo vorrebbe dire un coach che continua a girare
        // intorno a una spalla che l'atleta ha appena dichiarato di voler dimenticare.
        "athlete_injuries",
        // I dolori detti alla chat (V143): come gli infortuni, cose successe, e una riga aperta lascerebbe il coach a
        // ridurre le sedute per un dolore di un atleta che ha appena ricominciato da capo.
        "pain_reports",
        // E i dolori detti passati (V256, 27/11): l'ora in cui un dolore se n'è andato, che senza i dolori non dice niente.
        "pains_passed",
        // I DOMS (V267, 30/11): come i dolori, cose successe.
        "doms_reports",
        "athlete_records",
        // La decisione "questo record non contarlo" riguarda numeri calcolati da attivita' e serie:
        // se quelle se ne vanno, la decisione non ha piu' niente da nascondere. Tenerla vorrebbe
        // dire un record che, riallenandosi, non ricompare - e nessuno saprebbe perche'.
        "athlete_hidden_records",
        // I risultati delle gare e dei test, PRIMA delle date a cui appartengono. Non per il
        // vincolo - quello e' ON DELETE SET NULL e non si lamenterebbe - ma per cio' che lascerebbe
        // indietro: righe con il tempo di una gara e nessuna gara dietro, cioe' lo storico di una
        // stagione che l'atleta ha appena dichiarato di voler dimenticare. Se se ne va il
        // calendario se ne vanno i tempi che ci stavano sopra.
        "athlete_results",
        // Le date che l'atleta ha segnato: una gara, un test, un rientro, un intervento. Cancellate
        // e non tenute, per la stessa ragione dei bersagli congelati - sono cose che sono successe,
        // non chi e' l'atleta, e "ricomincia da capo" non puo' lasciare in piedi il calendario di
        // una stagione che non esiste piu'.
        "athlete_events",
        // Who the athlete is and what they train for: asked again by the onboarding (25/12).
        "athlete_week_days",
        "athlete_weeks",
        "user_goals",
        "user_disciplines",
        "user_photos",
    };

    /** The columns of {@code users} that go back to the value of a new account, which is each column's own default. */
    private static final String[] PROFILE_COLUMNS = {
        "birth_date", "sex", "height_cm", "weight_kg", "target_weight_kg", "waist_cm", "neck_cm", "hip_cm", "max_hr",
        "lifestyle", "athlete_type", "training_place", "target_kcal", "target_protein_g", "target_carbs_g", "target_fat_g",
        "intake_intent", "intake_limitations", "intake_diet_conditions", "intake_no_diet_conditions", "intake_updated_at",
        "separate_run_and_gym", "alike_days_apart", "alike_asks", "never_train_days", "weight_reminder_days_mask",
        "coach_tone", "nutrition_tone",
        // Null opens the onboarding from its first screen, asks for the phone's consents again and shows the home's welcome.
        "onboarding_done_at", "plan_guide", "phone_reads_chosen_at", "phone_reads_seen", "welcome_done_at",
    };

    /**
     * The columns of {@code users} a reset leaves alone, for the test that compares both lists with the schema: a column
     * added next year must be put in one of the two.
     */
    public static final java.util.List<String> KEPT_COLUMNS = java.util.List.of(
            // How the athlete signs in, and the name and address the others know them by.
            "id", "email", "password_hash", "role", "display_name", "profile_code", "created_at", "updated_at",
            // What they agreed to.
            "health_consent_at", "consented_policy_version", "tester_terms_accepted_at", "tester_terms_version",
            "research_consent_at", "research_answered_at",
            // The plan, the trial and the coach's allowance: a reset must not buy them again.
            "account_status", "plan", "plan_since", "plan_anchor", "trial_ends_at", "trial_owed", "admin_lives_plan",
            "ai_allowance_from", "ai_allowance_until", "plan_nudge_tapped_at",
            // Language, look and phone.
            "preferred_language", "preferred_theme", "preferred_accent", "preferred_style", "anatomical_figure",
            "time_zone", "coach_push",
            // Who sees the workouts, and the notices already read.
            "workouts_hidden", "users_seen_until", "signup_phone", "news_consent_at", "followers_seen_at", "notices_seen_at", "report_notice_at", "welcome_was_member",
            // Work done once per account on notes that are gone, and when the app was last open.
            "notes_tidied_at", "notes_to_you_at", "last_seen_at", "last_seen_on",
            // When the athlete last started over: written by the reset itself (V304).
            "data_reset_at");

    /** The profile columns a reset clears, for the same test. */
    public static java.util.List<String> clearedColumns() {
        return java.util.List.of(PROFILE_COLUMNS);
    }

    /**
     * The list, for the test that checks it against the schema.
     *
     * <p>A constant like this is exactly the kind that rots: a table added next year is a table
     * this quietly stops clearing, and the athlete is told their data is gone when some of it is
     * not. Exposing it is what lets a test say "every table under users is either here or named as
     * deliberately kept".
     */
    public static java.util.List<String> clearedTables() {
        return java.util.stream.Stream.concat(java.util.Arrays.stream(GATES), java.util.Arrays.stream(TABLES))
                .toList();
    }

    private final JdbcTemplate jdbc;

    public AccountResetRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Lets the statements of this transaction run for ten minutes instead of the thirty seconds
     * every connection has ({@code spring.datasource.hikari.data-source-properties.options}, scan
     * S-135).
     *
     * <p>An erasure is one statement per table, and the telemetry of an athlete who trained for a
     * year is hundreds of thousands of rows: past thirty seconds the reset, or the deletion of the
     * account, would fail - and an athlete who cannot delete their account is the one failure this
     * application cannot have. {@code SET LOCAL}, so it ends with the transaction and never reaches
     * the next borrower of the connection; the caller's transaction is the one it lives in.
     */
    public void allowALongErasure() {
        jdbc.execute("SET LOCAL statement_timeout = '10min'");
    }

    /**
     * Clears the {@link #GATES} of this athlete, waiting for a job in flight that holds one: the first
     * thing of the reset and of the deletion of the account, in the caller's transaction.
     *
     * @return how many rows went
     */
    public int takeTheGates(UUID userId) {
        int removed = 0;
        for (String gate : GATES) {
            removed += jdbc.update("DELETE FROM " + gate + " WHERE user_id = ?", userId);
        }
        return removed;
    }

    /**
     * Deletes this athlete's data and takes the profile back to a new account's.
     *
     * <p>Every statement filters on the user id and nothing else is ever interpolated — the table
     * names come from the constant above, never from a caller.
     *
     * <p>Last, the time of the reset: an answer the model was asked for before it is not used
     * ({@link AiCallRepository#askedBeforeTheReset}). By this application's clock, as the calls' own times are.
     *
     * @return how many rows went, for the log line
     */
    public int deleteRecordedDataOf(UUID userId) {
        allowALongErasure();
        int removed = takeTheGates(userId);
        for (String table : TABLES) {
            removed += jdbc.update("DELETE FROM " + table + " WHERE user_id = ?", userId);
        }
        jdbc.update("UPDATE users SET " + String.join(" = DEFAULT, ", PROFILE_COLUMNS)
                + " = DEFAULT, updated_at = now(), data_reset_at = ? WHERE id = ?",
                java.sql.Timestamp.from(java.time.Instant.now()), userId);
        return removed;
    }
}
