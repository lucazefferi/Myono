package app.myono.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import app.myono.model.MacroCycleCard;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.repository.MacroCycleCardRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.TrainingPlanRepository;

/**
 * La scheda di una palestra che nasce fuori dal piano: la prossima delle schede dell'atleta, nell'ordine del piano.
 *
 * <p>Luca, 08/11, alla domanda del 07/11 («una palestra aggiunta dal coach, o nata da un test segnato a mano e sostituito,
 * prende la tua prossima scheda?»): <i>«Palestra aggiunta prende prossima seduta ora»</i>. Fino ad allora quelle palestre
 * nascevano con «Scheda: Nessuna» (DECISIONI 2026-11-07 (15)), anche con un piano fatto delle sue schede.
 *
 * <p>Quale: dal piano aperto le schede spuntate (V193), in ordine, senza quella del test di forza; si guarda l'ultima palestra
 * con una di loro prima di quel giorno, nelle {@value #WEEKS_BACK} settimane prima, e si prende quella dopo, ricominciando dalla
 * prima in fondo alla fila. Senza una palestra prima, la prima. Senza un piano aperto con delle schede, nessuna: la seduta
 * resta com'era. Una classe sua perché il servizio delle sedute non può chiedere al piano ({@link PlanCalendar} dipende da
 * lui) e la regola serve a due strade.
 */
@Component
public class NextCard {

    /** Quanto indietro si cerca l'ultima palestra con una scheda: due cicli di quattro settimane abbondano. */
    static final int WEEKS_BACK = 8;

    /** La scheda scelta, con il nome che la seduta porta nella nota, come quelle scritte dal piano. */
    public record Card(UUID id, String name) {
    }

    private final MacroCycleService cycles;
    private final MacroCycleCardRepository planCards;
    private final PlannedSessionRepository sessions;
    private final TrainingPlanRepository plans;
    private final ObjectProvider<StrengthTestCard> strengthTest;

    public NextCard(MacroCycleService cycles, MacroCycleCardRepository planCards, PlannedSessionRepository sessions,
            TrainingPlanRepository plans, ObjectProvider<StrengthTestCard> strengthTest) {
        this.cycles = cycles;
        this.planCards = planCards;
        this.sessions = sessions;
        this.plans = plans;
        this.strengthTest = strengthTest;
    }

    /** La scheda per una palestra in quel giorno, o niente. */
    public Optional<Card> forGymOn(UUID userId, LocalDate day) {
        if (userId == null || day == null) {
            return Optional.empty();
        }
        UUID planId = cycles.current(userId).map(app.myono.model.MacroCycle::getId).orElse(null);
        if (planId == null) {
            return Optional.empty();
        }
        StrengthTestCard test = strengthTest.getIfAvailable();
        UUID testCard = test == null ? null : test.existing(userId).orElse(null);
        List<MacroCycleCard> rows = planCards.ofPlan(userId, planId).stream().filter(row -> !row.getPlanId().equals(testCard)).toList();
        List<UUID> ids = rows.stream().map(MacroCycleCard::getPlanId).distinct().toList();
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        Map<UUID, TrainingPlan> existing = plans.findByUserIdAndIdIn(userId, ids).stream()
                .filter(card -> card.getSport() == null || card.getSport() == SportType.STRENGTH)
                .collect(Collectors.toMap(TrainingPlan::getId, Function.identity()));
        List<UUID> cards = ids.stream().filter(existing::containsKey).toList();
        if (cards.isEmpty()) {
            return Optional.empty();
        }
        // The card the athlete gave that weekday (29/12): the turn is for the days without one.
        UUID theirs = rows.stream().filter(row -> row.getWeekday() == day.getDayOfWeek() && existing.containsKey(row.getPlanId()))
                .map(MacroCycleCard::getPlanId).findFirst().orElse(null);
        if (theirs != null) {
            return Optional.of(new Card(theirs, existing.get(theirs).getName()));
        }
        Optional<UUID> last = sessions.between(userId, day.minusWeeks(WEEKS_BACK), day.minusDays(1)).stream()
                .filter(one -> one.getSport() == SportType.STRENGTH && cards.contains(one.getPlanId()))
                .max(Comparator.comparing(PlannedSession::getPlannedOn))
                .map(PlannedSession::getPlanId);
        UUID chosen = last.map(id -> cards.get((cards.indexOf(id) + 1) % cards.size())).orElse(cards.get(0));
        return Optional.of(new Card(chosen, existing.get(chosen).getName()));
    }
}
