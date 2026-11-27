package app.myono.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import app.myono.dto.AthleteNow;
import app.myono.dto.PlannedSessionView;
import app.myono.model.MorningCheckState;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.MorningCheckRepository;
import app.myono.repository.PainReportRepository;

/**
 * Cosa dicono le regole di Java di ogni seduta di oggi e di domani - tenerla, alleggerirla o annullarla - per i coach che ne
 * parlano (27/11).
 *
 * <p>Segnalato così: <i>«consiglia in alcuni posti di annullare sedute, in altri le considera da fare»</i>. Il controllo del
 * mattino (la carta della Home) decideva con le regole di Java, il buongiorno e la buonasera ognuno per conto suo dal modello.
 * Deciso dall'atleta lo stesso giorno: <i>i messaggi della giornata seguono le regole della carta della Home</i>. Le regole sono
 * quelle che ci sono, non una nuova: la stanchezza delle zone e i dolori segnati per oggi ({@link MorningCheck}, cioè
 * {@link WeekAdaptation}), e i dolori con il numero per oggi e domani ({@link PainAdaptation}, dalla settimana di
 * {@link WeekRearrangementService#forPain}). Per domani la stanchezza non decide ancora: la decide il controllo di domani.
 *
 * <p>E una seduta che l'atleta ha tenuto - «No» alla proposta di annullarla, o «Lascia com'è» sulla carta - resta tenuta finché
 * non cambia niente (confermato dall'atleta il 27/11). «Cambiato» lo dicono gli stessi dati delle regole: il numero che decide
 * (il dolore, o la stanchezza con il sonno e la condizione) più alto di quello del «No», o per la carta un'impronta nuova.
 * Il «No» si segna in {@code coach_nudges}, con quel numero ({@link #onCancelRefused}).
 */
@Service
public class SessionVerdicts {

    private static final Logger log = LoggerFactory.getLogger(SessionVerdicts.class);

    /** Cosa dicono le regole di una seduta. */
    public enum Verdict { KEEP, EASE, CANCEL }

    /**
     * Una seduta di oggi o di domani, con cosa dicono le regole.
     *
     * @param intensity il numero che ha deciso, da 0 (niente) a 10: un dolore, o la stanchezza come un dolore
     * @param keptAt    il numero di quando l'atleta l'ha tenuta con «No», o -1 se non l'ha tenuta
     * @param keptOnTheCard tenuta con «Lascia com'è» sulla carta del mattino, che non è cambiata
     */
    public record One(UUID sessionId, LocalDate day, SportType sport, SessionKind kind, Verdict verdict, int intensity,
            int keptAt, boolean keptOnTheCard) {

        /** Tenuta dall'atleta, e da allora i dati delle regole non sono saliti. */
        public boolean keptAndUnchanged() {
            return keptOnTheCard || keptAt >= 0 && intensity <= keptAt;
        }

        /** Le regole dicono di annullarla, e l'atleta non l'ha già tenuta con gli stessi dati. */
        public boolean mayCancel() {
            return verdict == Verdict.CANCEL && !keptAndUnchanged();
        }

        /** Le regole dicono di alleggerirla, o di annullarla (che la alleggerisce del tutto), e non è tenuta. */
        public boolean mayEase() {
            return verdict != Verdict.KEEP && !keptAndUnchanged();
        }
    }

    /**
     * La carta del controllo del mattino di oggi, per i prompt (27/11, «assolutamente sì»): cosa propone e cosa ha fatto
     * l'atleta.
     *
     * @param changes una riga per seduta, con gli enum e la parola dell'azione: niente parole dell'atleta
     * @param state   la scelta dell'atleta, o null: la carta non è ancora stata mostrata
     */
    public record MorningCard(List<String> changes, MorningCheckState state) {

        public MorningCard {
            changes = changes == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(changes));
        }
    }

    /** Il soggetto in {@code coach_nudges} di una seduta tenuta con «No», e quello con il numero di allora. */
    static final String KEPT = "kept:";
    static final String KEPT_AT = "kept-at:";

    private final PlannedSessionService planned;
    private final MorningCheck morning;
    private final MorningCheckRepository cards;
    private final PainReportRepository pains;
    private final WeekRearrangementService rearrangements;
    private final CoachNudgeRepository claims;
    private final AthleteClock clock;

    public SessionVerdicts(PlannedSessionService planned, MorningCheck morning, MorningCheckRepository cards,
            PainReportRepository pains, WeekRearrangementService rearrangements, CoachNudgeRepository claims,
            AthleteClock clock) {
        this.planned = planned;
        this.morning = morning;
        this.cards = cards;
        this.pains = pains;
        this.rearrangements = rearrangements;
        this.claims = claims;
        this.clock = clock;
    }

    /** Cosa può il piano dell'atleta: la settimana che si adatta è da Pro in su, come la carta del mattino. */
    private PlanFeatures features = PlanFeatures.everything();

    @org.springframework.beans.factory.annotation.Autowired
    public void setPlanFeatures(PlanFeatures features) {
        this.features = features;
    }

    /** Le sedute di oggi e di domani ancora da fare, ognuna con cosa dicono le regole. */
    public List<One> of(UUID userId, AthleteNow now) {
        LocalDate today = now.today();
        List<PlannedSessionView> days = planned.plannedBetween(userId, today, today.plusDays(1)).stream()
                .filter(session -> session.isOpen() && !session.isFinal(today)).toList();
        Map<UUID, Verdict> verdicts = new LinkedHashMap<>();
        Map<UUID, Integer> intensities = new LinkedHashMap<>();
        days.forEach(session -> {
            verdicts.put(session.id(), Verdict.KEEP);
            intensities.put(session.id(), 0);
        });
        Set<UUID> keptOnTheCard = new java.util.HashSet<>();
        if (features.allows(userId, PlanFeatures.Feature.ADAPTIVE_WEEK)) {
            Optional<MorningCheck.Facts> facts = morning.facts(userId, now);
            facts.ifPresent(found -> {
                for (WeekAdaptation.Decision decision : found.decisions()) {
                    stronger(verdicts, intensities, decision.session().id(),
                            decision.action() == WeekAdaptation.Action.SKIP ? Verdict.CANCEL : Verdict.EASE,
                            decision.intensity());
                }
                cards.of(userId, today).filter(card -> card.state() == MorningCheckState.KEPT
                        && card.fingerprint().equals(found.fingerprint()))
                        .ifPresent(card -> found.decisions().forEach(d -> keptOnTheCard.add(d.session().id())));
            });
            for (PainReportRepository.PainReport pain : pains.openFor(userId)) {
                if (PainAdaptation.Band.of(pain.intensity()) == PainAdaptation.Band.MILD) {
                    continue;
                }
                PainAdaptation.Week week = rearrangements.forPain(userId, pain.area(), pain.intensity(), today);
                for (PainAdaptation.Row row : week.rows()) {
                    stronger(verdicts, intensities, row.session().id(),
                            row.drop() != null ? Verdict.CANCEL : Verdict.EASE, pain.intensity());
                }
                for (PlannedSessionView session : days) {
                    if (session.sport() == SportType.STRENGTH && week.gymDays().contains(session.plannedOn())) {
                        stronger(verdicts, intensities, session.id(), Verdict.EASE, pain.intensity());
                    }
                }
            }
        }
        Map<UUID, Integer> keptAt = keptAt(userId, days.stream().map(PlannedSessionView::id).toList());
        List<One> all = new ArrayList<>();
        for (PlannedSessionView session : days) {
            all.add(new One(session.id(), session.plannedOn(), session.sport(), session.kind(),
                    verdicts.get(session.id()), intensities.get(session.id()),
                    keptAt.getOrDefault(session.id(), -1), keptOnTheCard.contains(session.id())));
        }
        return all;
    }

    /** La decisione più forte vince: annullare su alleggerire su tenere; a parità, il numero più alto. */
    private static void stronger(Map<UUID, Verdict> verdicts, Map<UUID, Integer> intensities, UUID id, Verdict verdict,
            int intensity) {
        Verdict before = verdicts.get(id);
        if (before == null) {
            return;
        }
        if (verdict.ordinal() > before.ordinal()) {
            verdicts.put(id, verdict);
        }
        if (verdict.ordinal() >= before.ordinal()) {
            intensities.put(id, Math.max(intensities.get(id), intensity));
        }
    }

    /** Il numero di quando ogni seduta è stata tenuta con «No», dalle righe di {@code coach_nudges}: due letture. */
    private Map<UUID, Integer> keptAt(UUID userId, List<UUID> ids) {
        Map<UUID, Integer> at = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return at;
        }
        String kind = CoachNudges.Kind.DAY_OPEN.name();
        Set<String> kept = claims.takenAmong(userId, kind, ids.stream().map(id -> KEPT + id).toList());
        List<String> numbers = new ArrayList<>();
        for (UUID id : ids) {
            if (kept.contains(KEPT + id)) {
                for (int n = 0; n <= 10; n++) {
                    numbers.add(KEPT_AT + id + ":" + n);
                }
            }
        }
        Set<String> taken = numbers.isEmpty() ? Set.of() : claims.takenAmong(userId, kind, numbers);
        for (UUID id : ids) {
            if (kept.contains(KEPT + id)) {
                int highest = 0;
                for (int n = 0; n <= 10; n++) {
                    if (taken.contains(KEPT_AT + id + ":" + n)) {
                        highest = n;
                    }
                }
                at.put(id, highest);
            }
        }
        return at;
    }

    /**
     * «No» alla proposta di annullare una seduta (27/11): la seduta è tenuta, con il numero che le regole davano allora. Si
     * segna dopo il commit del «No», e un errore qui non lo disfa.
     */
    @org.springframework.transaction.event.TransactionalEventListener(fallbackExecution = true)
    public void onCancelRefused(CoachOperations.CancelRefused refused) {
        if (refused == null || refused.userId() == null || refused.sessionIds().isEmpty()) {
            return;
        }
        UUID userId = refused.userId();
        try {
            Map<UUID, Integer> now = of(userId, clock.now(userId)).stream()
                    .collect(Collectors.toMap(One::sessionId, One::intensity, (a, b) -> a));
            String kind = CoachNudges.Kind.DAY_OPEN.name();
            for (UUID id : refused.sessionIds()) {
                claims.claim(userId, kind, KEPT + id);
                claims.claim(userId, kind, KEPT_AT + id + ":" + now.getOrDefault(id, 0));
            }
        } catch (RuntimeException failed) {
            log.warn("A refused cancel was not remembered: {}", failed.toString());
        }
    }

    /**
     * La carta del controllo del mattino di oggi, o vuoto: niente da proporre, o il piano non ha la settimana che si adatta.
     * Le proposte ricalcolate da Java (le stesse della carta), la scelta dell'atleta dalla tabella; dopo «Applica» le sedute
     * sono già cambiate e la proposta non ha più righe: resta la scelta.
     */
    public Optional<MorningCard> morningCard(UUID userId, AthleteNow now) {
        if (!features.allows(userId, PlanFeatures.Feature.ADAPTIVE_WEEK)) {
            return Optional.empty();
        }
        Optional<MorningCheckRepository.Stored> stored = cards.of(userId, now.today());
        List<String> changes = new ArrayList<>();
        morning.facts(userId, now).ifPresent(facts -> facts.decisions().forEach(decision -> changes.add(
                described(decision.session().day(), decision.session().sport(), decision.session().kind(), now.today())
                        + ": " + (decision.action() == WeekAdaptation.Action.SKIP ? "skip it" : "20% less"))));
        if (changes.isEmpty() && stored.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new MorningCard(changes, stored.map(MorningCheckRepository.Stored::state).orElse(null)));
    }

    /** «today, STRENGTH, STRENGTH»: il giorno in parole, la disciplina e il tipo dagli enum. */
    static String described(LocalDate day, SportType sport, SessionKind kind, LocalDate today) {
        String when = day.equals(today) ? "today" : day.equals(today.plusDays(1)) ? "tomorrow" : day.toString();
        return when + ", " + sport.name() + (kind == null ? "" : ", " + kind.name());
    }

    /** Per le prove: le parole dei verdetti, in un posto. */
    static final Map<Verdict, String> WORDS = new EnumMap<>(Map.of(Verdict.KEEP, "keep it as planned",
            Verdict.EASE, "make it lighter", Verdict.CANCEL, "cancel it"));
}
