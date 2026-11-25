package app.myono.service;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.CatalogWorkout;
import app.myono.model.Sex;
import app.myono.model.SkillLevel;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.UserAccount;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * <b>Le schede delle sedute che il piano prende dal catalogo degli allenamenti</b> (24/11, DA-FARE §108, lotto 4).
 *
 * <p>Una seduta di Hyrox o di CrossFit di un piano è un allenamento del catalogo ({@link CatalogSessions}), e si esegue
 * con «Esegui» come ogni scheda: qui l'allenamento diventa la scheda dell'atleta - la versione del suo livello, i suoi
 * passi, i chili del suo sesso ({@link ScheduleTemplates#written}) - scritta dalla strada di ogni scheda a blocchi
 * ({@link TrainingPlanService#createBlocks}), con le sue regole e il suo tetto. Nessuna chiamata al modello.
 *
 * <p><b>Una per allenamento e livello, riusata</b>, riconosciuta dal segno di V252 e non dal nome - come la scheda del
 * test di forza ({@link StrengthTestCard}). Lo stesso allenamento torna più volte in un piano e nel piano dopo: la prima
 * seduta scrive la scheda, le altre la ritrovano, anche se l'atleta l'ha cambiata - è sua, e i numeri che ha corretto
 * restano. Una scheda buttata nel Cestino non si trova più, e la seduta dopo ne scrive una nuova.
 *
 * <p><b>Non consumano il tetto delle schede dell'atleta, e non lo sentono</b> ({@code countByUserIdAndFromWorkoutIsNull},
 * {@link TrainingPlanService#createFromTheCatalogue}): un piano di Hyrox e CrossFit ne scrive anche trenta, e il loro limite
 * è il catalogo - una per allenamento e livello. Chi è al tetto con le sue schede ha lo stesso il suo piano con le sue
 * sedute eseguibili (Luca, 25/11: <i>«il piano si deve scrivere lo stesso, ma usando eventualmente le schede che ha già
 * l'utente»</i>): quelle che ha già dal catalogo si riusano, le altre si scrivono. La scelta guarda dove si allena
 * l'atleta (V253, {@link CatalogSessions.Where}). Se una non si scrive lo stesso - un
 * rifiuto del salvataggio - la seduta resta la riga generica di prima.
 */
@Service
public class CatalogCards {

    private final WorkoutCatalog workouts;
    private final ScheduleTemplates templates;
    private final TrainingPlanService cards;
    private final TrainingPlanRepository plans;
    private final UserDisciplineRepository disciplines;
    private final UserAccountRepository accounts;
    private final app.myono.repository.PlannedSessionRepository sessions;

    public CatalogCards(WorkoutCatalog workouts, ScheduleTemplates templates, TrainingPlanService cards,
            TrainingPlanRepository plans, UserDisciplineRepository disciplines, UserAccountRepository accounts,
            app.myono.repository.PlannedSessionRepository sessions) {
        this.sessions = sessions;
        this.workouts = workouts;
        this.templates = templates;
        this.cards = cards;
        this.plans = plans;
        this.disciplines = disciplines;
        this.accounts = accounts;
    }

    /**
     * Una seduta presa dal catalogo: l'allenamento, la versione dell'atleta, la scheda con cui si esegue, se è una
     * settimana di scarico o di avvicinamento alla gara, e il volume del piano.
     *
     * @param volume il volume del blocco verso una gara, che «Meno volume» e «Più volume» spostano
     *               ({@code MacroCycle#nudgeVolume}, da 0,5 a 1,5); 1 per ogni altro piano. Prima le sedute del catalogo non
     *               lo sentivano, e i due bottoni sembravano non fare niente (Luca, 25/11: <i>«Perche sparisce meno volume e
     *               più volume?»</i>).
     */
    public record Chosen(CatalogWorkout workout, CatalogWorkout.Version version, UUID cardId, boolean eased,
            float volume) {

        public Chosen(CatalogWorkout workout, CatalogWorkout.Version version, UUID cardId, boolean eased) {
            this(workout, version, cardId, eased, 1f);
        }

        /** La stessa seduta con il volume di un blocco. */
        public Chosen withVolume(java.math.BigDecimal factor) {
            return new Chosen(workout, version, cardId, eased, factor == null ? 1f : factor.floatValue());
        }

        /** Quanto della versione si fa: due terzi in scarico (Luca, 25/11: <i>«Scarico a 2/3 del carico»</i>), per il volume. */
        public float share() {
            return (eased ? EASED : 1f) * volume;
        }

        /** Se la seduta non è la versione intera: la nota lo dice, perché la scheda resta quella. */
        public boolean shortened() {
            return Math.abs(share() - 1f) > 0.001f;
        }

        /**
         * I minuti della seduta: quelli della versione per {@link #share}, ai cinque minuti, mai sotto il quarto d'ora. Lo
         * scarico è lo stesso allenamento con meno volume, come per ogni altra seduta del piano; la scheda resta intera, e la
         * nota dice quanto farne.
         */
        public int minutes() {
            return shortened() ? Math.max(15, Math.round(version.minutes() * share() / 5f) * 5) : version.minutes();
        }

        /**
         * I chilometri della seduta, con un decimale, o null senza metri: la corsa e le stazioni della versione
         * ({@link CatalogWorkout.Version#metres}), per {@link #share}. Li contano la settimana e i totali del piano come
         * quelli di ogni altra seduta.
         */
        public java.math.BigDecimal km() {
            return km(version.metres());
        }

        /**
         * I chilometri di corsa della seduta, o null senza corsa ({@link CatalogWorkout.Version#runMetres}): fatta la
         * seduta, contano nei chilometri di corsa della settimana.
         */
        public java.math.BigDecimal runKm() {
            return km(version.runMetres());
        }

        private java.math.BigDecimal km(int whole) {
            double metres = whole * share();
            return metres < 50 ? null
                    : java.math.BigDecimal.valueOf(metres).divide(java.math.BigDecimal.valueOf(1000), 1,
                            java.math.RoundingMode.HALF_UP);
        }
    }

    /** Quanto resta di una seduta in una settimana di scarico: due terzi (Luca, 25/11). */
    static final float EASED = 2f / 3f;

    /**
     * Gli allenamenti delle giornate di un blocco verso una gara di Hyrox, per giorno, come stanno sul calendario: le
     * sedute di quelle settimane con una scheda scritta dal catalogo ({@code from_workout}). La pagina del programma li
     * nomina da qui, e non rifacendo la scelta: il calendario ha il test d'inizio, i giorni passati, quelli presi da un
     * altro piano e il luogo del giorno in cui è stato scritto, e una seconda scelta li sbagliava (la revisione del
     * 25/11). Con la versione della scheda, lo scarico della settimana e il volume di adesso: la pagina ne dice i minuti e
     * i chilometri, che «Meno volume» e «Più volume» spostano subito come quelli delle altre giornate (Luca, 25/11:
     * <i>«Perche sparisce meno volume e più volume?»</i>). Vuoto per ogni altra gara. Due query: le sedute delle
     * settimane, e le loro schede.
     */
    public Map<java.time.LocalDate, Chosen> ofTheBlock(UUID userId, app.myono.model.RaceGoal goal,
            List<app.myono.dto.WeekProgramme> weeks, java.math.BigDecimal volume) {
        Map<java.time.LocalDate, Chosen> named = new HashMap<>();
        if (goal != app.myono.model.RaceGoal.HYROX || weeks == null || weeks.isEmpty() || userId == null) {
            return named;
        }
        List<app.myono.model.PlannedSession> rows = sessions.between(userId, weeks.get(0).week().monday(),
                weeks.get(weeks.size() - 1).week().sunday()).stream()
                .filter(row -> row.getPlanId() != null && row.getMacroCycleId() != null).toList();
        if (rows.isEmpty()) {
            return named;
        }
        Map<UUID, Chosen> byCard = new HashMap<>();
        for (TrainingPlan card : plans.findByUserIdAndIdIn(userId,
                rows.stream().map(app.myono.model.PlannedSession::getPlanId).collect(java.util.stream.Collectors.toSet()))) {
            String from = card.getFromWorkout();
            int colon = from == null ? -1 : from.indexOf(':');
            if (colon > 0) {
                SkillLevel level = levelOf(from.substring(colon + 1));
                workouts.find(from.substring(0, colon)).ifPresent(one -> byCard.put(card.getId(),
                        new Chosen(one, one.versions().get(level), card.getId(), false)));
            }
        }
        rows.forEach(row -> {
            Chosen one = byCard.get(row.getPlanId());
            if (one == null || one.version() == null) {
                return;
            }
            boolean eased = weeks.stream().filter(week -> !row.getPlannedOn().isBefore(week.week().monday())
                    && !row.getPlannedOn().isAfter(week.week().sunday())).anyMatch(week -> easy(week.week()));
            named.putIfAbsent(row.getPlannedOn(),
                    new Chosen(one.workout(), one.version(), one.cardId(), eased).withVolume(volume));
        });
        return named;
    }

    /** Il livello scritto dopo i due punti di {@code from_workout}; uno sconosciuto vale principiante. */
    private static SkillLevel levelOf(String name) {
        try {
            return SkillLevel.valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return SkillLevel.BEGINNER;
        }
    }

    /** Se una settimana di un blocco è di scarico o di avvicinamento alla gara. */
    static boolean easy(app.myono.dto.CycleWeek week) {
        return week.deload() || week.phase() == app.myono.model.CyclePhase.TAPER;
    }

    /**
     * Le sedute di un piano che si sta scrivendo, per un atleta: quello che serve a tutte - le discipline, il sesso, le
     * schede che ha già - si legge una volta, la prima che lo chiede, e un piano senza Hyrox né CrossFit non legge niente.
     */
    public Writing writing(UUID userId, Locale locale) {
        return new Writing(userId, locale);
    }

    /** Vedi {@link #writing}: vive quanto la scrittura di un piano, nella sua transazione. */
    public final class Writing {

        private final UUID userId;
        private final Locale locale;
        private List<AthleteDiscipline> mine;
        private Sex sex;
        /** Dove si allena l'atleta (V253), per la scelta: letto con il resto, la prima volta che serve. */
        private CatalogSessions.Where where = CatalogSessions.Where.EVERYTHING;
        private Map<String, UUID> written;
        /** Se una scheda non si è potuta scrivere: non si riprova per ogni seduta dello stesso piano. */
        private boolean full;
        /** L'ultimo allenamento scelto per ogni seduta di ogni disciplina: non torna due volte di fila. */
        private final Map<String, String> last = new HashMap<>();

        private Writing(UUID userId, Locale locale) {
            this.userId = userId;
            this.locale = locale;
        }

        /**
         * La seduta dal catalogo, o vuoto: una seduta che non viene dal catalogo ({@link CatalogSessions#stimuliOf}), o
         * una scheda che non si è potuta scrivere. Chi chiama scrive allora la riga di prima.
         *
         * @param easyWeek una settimana di scarico o di avvicinamento alla gara: lo stesso giro, senza simulazioni, e la
         *                 seduta accorciata ({@link Chosen#minutes})
         */
        public Optional<Chosen> sessionFor(SportType sport, PlanWriter.Workout workout, int week, int total,
                boolean easyWeek) {
            if (sport == null || workout == null) {
                return Optional.empty();
            }
            if (CatalogSessions.stimuliOf(sport, workout).isEmpty()) {
                return Optional.empty();
            }
            read();
            String turn = sport.name() + ' ' + workout.name();
            Optional<CatalogWorkout> picked = CatalogSessions.pick(workouts.all(), sport, workout, week, total,
                    last.get(turn), easyWeek, where);
            if (picked.isEmpty()) {
                return Optional.empty();
            }
            SkillLevel level = ScheduleTemplates.levelOf(mine, sport);
            CatalogWorkout chosen = picked.get();
            Optional<UUID> card = cardOf(sport, chosen, level);
            card.ifPresent(id -> last.put(turn, chosen.id()));
            return card.map(id -> new Chosen(chosen, chosen.versions().get(level), id, easyWeek));
        }

        private void read() {
            if (mine != null) {
                return;
            }
            mine = disciplines.findFor(userId);
            Optional<UserAccount> account = accounts.findById(userId);
            sex = account.map(UserAccount::getSex).orElse(null);
            where = CatalogSessions.Where.at(account.map(UserAccount::getTrainingPlace).orElse(null), workouts);
            written = new HashMap<>();
            for (TrainingPlan card : plans.findByUserIdAndFromWorkoutIsNotNullOrderByCreatedAtAsc(userId)) {
                written.putIfAbsent(card.getFromWorkout(), card.getId());
            }
        }

        /** La scheda di questo allenamento a questo livello: quella che c'è, o una nuova. */
        private Optional<UUID> cardOf(SportType sport, CatalogWorkout workout, SkillLevel level) {
            String key = workout.id() + ':' + level.name();
            UUID known = written.get(key);
            if (known != null) {
                return Optional.of(known);
            }
            if (full) {
                return Optional.empty();
            }
            UUID born = cards.createFromTheCatalogue(userId, templates.written(mine, sex, sport, workout, locale))
                    .planId();
            if (born == null) {
                full = true;
                return Optional.empty();
            }
            return plans.findByIdAndUserId(born, userId).map(card -> {
                card.writtenFrom(key);
                written.put(key, plans.save(card).getId());
                return born;
            });
        }
    }
}
