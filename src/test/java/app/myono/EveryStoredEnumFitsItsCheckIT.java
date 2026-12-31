package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.model.AccountStatus;
import app.myono.model.Accent;
import app.myono.model.AthletePlan;
import app.myono.model.AthleteType;
import app.myono.model.CoachTone;
import app.myono.model.DashboardBox;
import app.myono.model.Lifestyle;
import app.myono.model.MemorySource;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.repository.HealthConsentRepository;

/**
 * Ogni enum salvato come testo sta dentro il {@code CHECK} della sua colonna.
 *
 * <p>Il giro 3 dello scan li ha confrontati a mano, sedici, e uno non ci stava:
 * {@code SkipReason.MOVED} non è in {@code chk_planned_skip_reason} (S-191). Oggi nessuna strada lo
 * salva, ma un valore nuovo aggiunto all'enum e dimenticato nella migrazione è un 500 al commit, sul
 * primo atleta che lo sceglie - e la suite, che costruisce i servizi con i mock, non lo vede. Qui lo
 * schema è quello vero, letto dal catalogo di PostgreSQL dopo tutte le migrazioni.
 *
 * <p>Tre strade, perché un enum si salva in tre modi: un campo {@code @Enumerated}, letto per
 * riflessione; un {@code String} scritto da {@code X.id()} o da JDBC, che la riflessione non vede e
 * sta in {@link #WRITTEN_AS_TEXT}; un letterale nel SQL, in {@link #LITERALS} con il posto che lo
 * scrive; le definizioni le legge {@link CheckLists}. Il giro 4 ha trovato diciassette colonne della seconda e della terza specie che nessuno
 * confrontava - e una della prima, con il nome della colonna lasciato alla strategia di Spring -, mentre i documenti dicevano «ogni enum»: per questo {@code everyListIsLookedAt}
 * pretende che ogni {@code CHECK} a elenco del catalogo stia in una delle tre.
 */
@SpringBootTest
@RequiresDocker
class EveryStoredEnumFitsItsCheckIT extends DatabaseIntegrationTestBase {

    /** V149: una scheda e' di una disciplina programmabile, e chi la crea lo controlla con SportType.plannable(). */
    private static final String SCHEDULES_ARE_PLANNABLE =
            "una scheda e' di una disciplina programmabile: TrainingPlanService rifiuta le altre";

    /**
     * Valori che il {@code CHECK} non ammette apposta, con il perché: non si salvano mai, e il
     * modello lo fa rispettare prima del database.
     */
    private static final Map<String, String> NEVER_STORED = Map.of(
            "planned_sessions.skip_reason=MOVED",
            "una seduta spostata non e' saltata: PlannedSession.skip lo rifiuta",
            "training_plans.sport=CYCLING", SCHEDULES_ARE_PLANNABLE,
            "training_plans.sport=TRAINING", SCHEDULES_ARE_PLANNABLE,
            "training_plans.sport=OTHER", SCHEDULES_ARE_PLANNABLE,
            // Una seduta prende lo sport della sua scheda (WorkoutSessionService.start, V154): gli stessi valori. La bici
            // no: dal 10/10 la scrive la corsa dal vivo (LiveWorkoutService, V158), anche senza schede di bici. E nemmeno
            // «Altro sport», che dall'08/11 si registra a tempo con lo sport OTHER: qui c'era scritto «mai salvato», e ogni
            // salvataggio era un vincolo violato fino a V232 (15/11, il motocross di Luca).
            "workout_sessions.sport=TRAINING", SCHEDULES_ARE_PLANNABLE);

    /**
     * Le colonne {@code String} scritte da un enum che l'entità non annota: i valori che il codice
     * può scrivere, presi dall'enum stesso, così che una costante nuova entri qui da sola.
     */
    private static final Map<String, List<String>> WRITTEN_AS_TEXT = Map.ofEntries(
            Map.entry("users.sex", ids(Sex.values(), Sex::id)),
            // V255: il dispositivo dell'ultimo accesso, scritto da AppOpens con Device.name().
            Map.entry("users.last_seen_on", ids(app.myono.service.AppOpens.Device.values(), Enum::name)),
            // V311: il telefono detto all'iscrizione, scritto con name().
            Map.entry("users.signup_phone", ids(app.myono.model.SignupPhone.values(), Enum::name)),
            Map.entry("push_devices.platform", ids(app.myono.model.PushPlatform.values(), Enum::name)),
            // V293: da quanto si pratica una disciplina, scritto da UserDisciplineRepository con name().
            Map.entry("user_disciplines.experience", ids(app.myono.model.Experience.values(), Enum::name)),
            // V274: la marca di un allenamento del telefono, scritta da ActivitySourceRepository.writeBrands con id().
            Map.entry("activity_sources.device_brand",
                    ids(app.myono.model.DeviceBrand.values(), app.myono.model.DeviceBrand::id)),
            // Il controllo del mattino (V183): lo scrive MorningCheckRepository con name().
            Map.entry("week_adaptations.state", ids(app.myono.model.MorningCheckState.values(), Enum::name)),
            // I motivi dei messaggi del coach (V206): scritti da JDBC con name().
            Map.entry("coach_nudges.kind", ids(app.myono.service.CoachNudges.Kind.values(), Enum::name)),
            // I referti medici (V237): tipo, zona e lato scritti da MedicalReportRepository con name().
            Map.entry("medical_reports.kind", ids(app.myono.dto.MedicalReport.Kind.values(), Enum::name)),
            Map.entry("medical_reports.area", ids(app.myono.model.BodyArea.values(), Enum::name)),
            Map.entry("medical_reports.side", ids(app.myono.model.BodyArea.Side.values(), Enum::name)),
            // Il tipo di una riga del Cestino (V242): scritto da TrashRepository con name().
            Map.entry("trash_items.kind", ids(app.myono.service.TrashService.Kind.values(), Enum::name)),
            Map.entry("open_live_recordings.sport", app.myono.service.LiveWorkoutService.LIVE_SPORTS.stream()
                    .map(app.myono.model.SportType::id).toList()),
            // La lettura del nome di uno sport «Altro» (V233): la scrive NamedSportLoadRepository con name().
            Map.entry("named_sport_loads.lower_load", ids(app.myono.service.SessionLoads.Intensity.values(), Enum::name)),
            Map.entry("named_sport_loads.upper_load", ids(app.myono.service.SessionLoads.Intensity.values(), Enum::name)),
            Map.entry("named_sport_loads.core_load", ids(app.myono.service.SessionLoads.Intensity.values(), Enum::name)),
            Map.entry("named_sport_loads.effort", ids(app.myono.service.SportLoad.Effort.values(), Enum::name)),
            // Le card del percorso del test (V214): le scrive AgreementRepository con name().
            Map.entry("agreements.kind", ids(app.myono.service.TesterAgreements.Card.values(), Enum::name)),
            Map.entry("users.lifestyle", ids(Lifestyle.values(), Lifestyle::id)),
            // Il livello di CrossFit e OCR (V190): lo scrive UserDisciplineRepository con name().
            Map.entry("user_disciplines.skill_level", ids(app.myono.model.SkillLevel.values(), Enum::name)),
            Map.entry("users.athlete_type", ids(AthleteType.values(), AthleteType::id)),
            Map.entry("users.preferred_language", ids(SupportedLanguage.values(), SupportedLanguage::tag)),
            Map.entry("users.preferred_theme", ids(Theme.values(), Theme::id)),
            // Lo stile dell'interfaccia (V226): lo scrive UserAccount con id().
            Map.entry("users.preferred_style", ids(app.myono.model.LookStyle.values(), app.myono.model.LookStyle::id)),
            Map.entry("users.preferred_accent", ids(Accent.values(), Accent::id)),
            Map.entry("users.coach_tone", ids(CoachTone.values(), CoachTone::id)),
            Map.entry("users.nutrition_tone", ids(CoachTone.values(), CoachTone::id)),
            Map.entry("users.account_status", ids(AccountStatus.values(), AccountStatus::id)),
            Map.entry("users.plan", ids(AthletePlan.values(), AthletePlan::id)),
            Map.entry("ai_memory.source", ids(MemorySource.values(), MemorySource::name)),
            Map.entry("dashboard_comments.box", ids(DashboardBox.values(), DashboardBox::id)),
            // Scritta da JDBC, con name(), con le discipline che si sceglievano fino al 13/11 (V180): da V227 non la scrive
            // nessuno, e se ne va con il suo CHECK nel rilascio dopo (OPERAZIONI.md). Fino ad allora il CHECK sta in un elenco.
            Map.entry("athlete_week_days.sport", ids(app.myono.model.SportType.selectable().toArray(
                    new app.myono.model.SportType[0]), app.myono.model.SportType::name)),
            // Da JDBC, con name() (PainReportRepository).
            Map.entry("athlete_injuries.nature", ids(app.myono.model.InjuryNature.values(),
                    app.myono.model.InjuryNature::name)),
            Map.entry("pain_reports.area", ids(app.myono.model.BodyArea.values(), app.myono.model.BodyArea::name)),
            // Da JDBC, con name() (DomsRepository, V267).
            Map.entry("doms_reports.area", ids(app.myono.model.SorenessArea.values(), app.myono.model.SorenessArea::name)),
            Map.entry("pains_passed.area", ids(app.myono.model.BodyArea.values(), app.myono.model.BodyArea::name)),
            Map.entry("pain_reports.side", ids(app.myono.model.BodyArea.Side.values(),
                    app.myono.model.BodyArea.Side::name)),
            Map.entry("pains_passed.side", ids(app.myono.model.BodyArea.Side.values(),
                    app.myono.model.BodyArea.Side::name)),
            // Il dolore che ha alleggerito una seduta (V194): lo scrive PlannedSessionEaseRepository con name().
            Map.entry("planned_session_eases.pain_area", ids(app.myono.model.BodyArea.values(),
                    app.myono.model.BodyArea::name)),
            Map.entry("planned_session_eases.pain_side", ids(app.myono.model.BodyArea.Side.values(),
                    app.myono.model.BodyArea.Side::name)),
            // Il dolore che ha tolto una seduta (V196): lo scrive PlannedSessionEaseRepository.rememberDrop con name().
            Map.entry("planned_session_drops.pain_area", ids(app.myono.model.BodyArea.values(),
                    app.myono.model.BodyArea::name)),
            Map.entry("planned_session_drops.pain_side", ids(app.myono.model.BodyArea.Side.values(),
                    app.myono.model.BodyArea.Side::name)),
            Map.entry("health_consents.scope", List.of(HealthConsentRepository.STEPS, HealthConsentRepository.ENERGY,
                    HealthConsentRepository.WORKOUTS, HealthConsentRepository.SLEEP)),
            // I contatori anonimi della pagina «App» (V246): li scrive AppUsageRepository.addUses con name().
            Map.entry("feature_uses.feature", ids(app.myono.model.UsedFeature.values(), Enum::name)),
            // Da JDBC, con id() (HealthConsentRepository.switchTo, V172).
            Map.entry("phone_reads_off.what", ids(app.myono.model.PhoneRead.values(), app.myono.model.PhoneRead::id)));

    /** Le colonne con un {@code CHECK} a elenco che nessun enum scrive, con il posto che le scrive. */
    private static final Map<String, String> LITERALS = Map.ofEntries(
            // V246: cosa cambia una riga del registro dei cambi, scritto solo da AdminUsers (PLAN, STATUS).
            Map.entry("account_changes.what", "AdminUsers.PLAN e AdminUsers.STATUS"),
            Map.entry("health_daily_steps.provider", "il @Pattern di HealthStepsUpload"),
            Map.entry("health_sleep_nights.provider", "il @Pattern di HealthSleepUpload"),
            Map.entry("health_heart_days.provider", "il @Pattern di HealthHeartUpload"),
            Map.entry("user_photos.content_type", "ProfilePhotoService.STORED_TYPE"),
            Map.entry("lab_values.qualifier", "LabLine.qualifierOf e LabVisionService.parse"),
            // V197 (03/11): la risposta alla proposta del passo dal test, scritta solo da AthleteResult.decidePace.
            Map.entry("athlete_results.pace_decision", "AthleteResult.decidePace: APPLIED o KEPT"),
            // V261 (28/11): il CHECK nomina solo OTHER, per dire su quale riga sta sport_name; la colonna la scrive
            // UserDisciplineRepository con SportType.id(), e non è un elenco dei valori ammessi.
            Map.entry("user_disciplines.discipline", "UserDisciplineRepository.replaceAll, con SportType.id()"),
            // V306 (26/12): l'esito di un piano, scritto solo da PlanOutcomeRepository con m.status o 'DELETED', e m.kind.
            Map.entry("plan_outcomes.ending", "PlanOutcomeRepository: FINISHED, ABANDONED o DELETED"),
            Map.entry("plan_outcomes.kind", "PlanOutcomeRepository, da macro_cycles.kind"),
            // V179: il modo del recupero e' di ogni serie (training_plan_block_sets.recovery_mode), e questa colonna non la
            // scrive piu' nessuno; resta per il codice di prima durante il rilascio, e si toglie con la migrazione dopo.
            Map.entry("training_plan_blocks.recovery_mode", "nessuno dalla V179: si toglie nel rilascio dopo"));

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("ogni valore di un enum salvato come testo è ammesso dal CHECK della colonna")
    void everyValueFits() {
        Map<String, List<String>> written = new LinkedHashMap<>(enumeratedColumns());
        written.putAll(WRITTEN_AS_TEXT);
        Map<String, Set<String>> catalog = checkLists();
        List<String> outside = new ArrayList<>();
        int compared = 0;
        for (var column : written.entrySet()) {
            Set<String> allowed = catalog.getOrDefault(column.getKey(), Set.of());
            if (allowed.isEmpty()) {
                continue;
            }
            compared++;
            for (String value : column.getValue()) {
                String key = column.getKey() + "=" + value;
                if (!allowed.contains(value) && !NEVER_STORED.containsKey(key)) {
                    outside.add(key);
                }
            }
        }
        assertThat(compared).as("le colonne con un CHECK sono lette davvero").isGreaterThanOrEqualTo(25);
        assertThat(outside)
                .as("un valore dell'enum che il CHECK rifiuta: una migrazione nuova che lo ammette, o"
                        + " una voce in NEVER_STORED con il perche' e il punto che lo impedisce")
                .isEmpty();
    }

    /**
     * Ogni {@code CHECK} a elenco del catalogo è confrontato, o dichiarato letterale: una colonna
     * nuova con un elenco e un enum scritto come testo, dimenticata qui, è la prova verde su un 500.
     */
    @Test
    @DisplayName("ogni CHECK a elenco dello schema ha un enum confrontato o un letterale dichiarato")
    void everyListIsLookedAt() {
        Set<String> known = new TreeSet<>(enumeratedColumns().keySet());
        known.addAll(WRITTEN_AS_TEXT.keySet());
        known.addAll(LITERALS.keySet());
        Set<String> unlooked = new TreeSet<>(checkLists().keySet());
        unlooked.removeAll(known);
        assertThat(unlooked)
                .as("un CHECK a elenco su una colonna che nessuno confronta: il suo enum in"
                        + " WRITTEN_AS_TEXT, o la colonna in LITERALS con chi la scrive")
                .isEmpty();
    }

    /** I campi {@code @Enumerated(STRING)} delle entità, per {@code tabella.colonna}. */
    private static Map<String, List<String>> enumeratedColumns() {
        Map<String, List<String>> columns = new LinkedHashMap<>();
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        for (var candidate : scanner.findCandidateComponents("app.myono.model")) {
            Class<?> entity = load(candidate.getBeanClassName());
            Table table = entity.getAnnotation(Table.class);
            if (table == null) {
                continue;
            }
            for (Field field : entity.getDeclaredFields()) {
                Enumerated enumerated = field.getAnnotation(Enumerated.class);
                if (enumerated == null || enumerated.value() != EnumType.STRING) {
                    continue;
                }
                // Senza name() la colonna è quella della strategia di Spring, il campo in
                // snake_case: saltarla lasciava fuori athlete_hidden_records.area (giro 4).
                Column column = field.getAnnotation(Column.class);
                String name = column != null && !column.name().isEmpty() ? column.name()
                        : CheckLists.column(field.getName());
                columns.put(table.name() + "." + name,
                        ids((Enum<?>[]) field.getType().getEnumConstants(), Enum::name));
            }
        }
        return columns;
    }

    private static <E> List<String> ids(E[] values, Function<E, String> id) {
        return Arrays.stream(values).map(id).toList();
    }

    /**
     * Ogni {@code CHECK} a elenco dello schema, per {@code tabella.colonna}, con i valori che ammette:
     * letti da {@link CheckLists}, che vede le tre grafie di PostgreSQL e dà a ogni colonna i suoi.
     */
    private Map<String, Set<String>> checkLists() {
        Map<String, Set<String>> lists = new java.util.TreeMap<>();
        for (var row : jdbc.queryForList("""
                SELECT t.relname AS tab, pg_get_constraintdef(c.oid) AS def
                  FROM pg_constraint c JOIN pg_class t ON t.oid = c.conrelid
                  JOIN pg_namespace n ON n.oid = t.relnamespace
                 WHERE c.contype = 'c' AND n.nspname = current_schema()""")) {
            CheckLists.read((String) row.get("def")).forEach((column, values) -> lists
                    .computeIfAbsent(row.get("tab") + "." + column, key -> new LinkedHashSet<>())
                    .addAll(values));
        }
        return lists;
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(name, e);
        }
    }
}
