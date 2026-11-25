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
 * <b>Le schede delle sedute che il piano prende dal catalogo degli allenamenti</b> (24/11, DA-FARE §104, lotto 4).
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
 * <p><b>Non consumano il tetto delle schede dell'atleta</b> ({@code countByUserIdAndFromWorkoutIsNull}): un piano di Hyrox
 * e CrossFit ne scrive anche trenta, e il loro limite è il catalogo - una per allenamento e livello. Chi è già al tetto
 * con le sue non ne riceve: la seduta resta la riga generica di prima, e il piano si scrive lo stesso.
 */
@Service
public class CatalogCards {

    private final WorkoutCatalog workouts;
    private final ScheduleTemplates templates;
    private final TrainingPlanService cards;
    private final TrainingPlanRepository plans;
    private final UserDisciplineRepository disciplines;
    private final UserAccountRepository accounts;

    public CatalogCards(WorkoutCatalog workouts, ScheduleTemplates templates, TrainingPlanService cards,
            TrainingPlanRepository plans, UserDisciplineRepository disciplines, UserAccountRepository accounts) {
        this.workouts = workouts;
        this.templates = templates;
        this.cards = cards;
        this.plans = plans;
        this.disciplines = disciplines;
        this.accounts = accounts;
    }

    /** Una seduta presa dal catalogo: l'allenamento, la versione dell'atleta, e la scheda con cui si esegue. */
    public record Chosen(CatalogWorkout workout, CatalogWorkout.Version version, UUID cardId) {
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
        private Map<String, UUID> written;
        /** Se una scheda non si è potuta scrivere: la libreria non si svuota a metà scrittura, e non si riprova. */
        private boolean full;
        /** L'ultimo allenamento scelto per ogni seduta di ogni disciplina: non torna due volte di fila. */
        private final Map<String, String> last = new HashMap<>();

        private Writing(UUID userId, Locale locale) {
            this.userId = userId;
            this.locale = locale;
        }

        /**
         * La seduta dal catalogo, o vuoto: una seduta che non viene dal catalogo ({@link CatalogSessions#stimuliOf}),
         * una settimana di scarico, o una scheda che non si è potuta scrivere. Chi chiama scrive allora la riga di prima.
         *
         * @param easyWeek una settimana di scarico o di avvicinamento alla gara: resta la riga generica accorciata
         */
        public Optional<Chosen> sessionFor(SportType sport, PlanWriter.Workout workout, int week, int total,
                boolean easyWeek) {
            if (easyWeek || sport == null || workout == null) {
                return Optional.empty();
            }
            String turn = sport.name() + ' ' + workout.name();
            Optional<CatalogWorkout> picked = CatalogSessions.pick(workouts.all(), sport, workout, week, total,
                    last.get(turn));
            if (picked.isEmpty()) {
                return Optional.empty();
            }
            read();
            SkillLevel level = ScheduleTemplates.levelOf(mine, sport);
            CatalogWorkout chosen = picked.get();
            Optional<UUID> card = cardOf(sport, chosen, level);
            card.ifPresent(id -> last.put(turn, chosen.id()));
            return card.map(id -> new Chosen(chosen, chosen.versions().get(level), id));
        }

        private void read() {
            if (mine != null) {
                return;
            }
            mine = disciplines.findFor(userId);
            sex = accounts.findById(userId).map(UserAccount::getSex).orElse(null);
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
            UUID born = cards.createBlocks(userId, templates.written(mine, sex, sport, workout, locale), null).planId();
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
