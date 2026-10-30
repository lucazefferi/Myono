package app.hybrx.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.ConditionToday;
import app.hybrx.dto.ConditionToday.Reason;
import app.hybrx.dto.ConditionToday.Source;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.GymCoachReply;
import app.hybrx.dto.MorningCard;
import app.hybrx.model.BodyArea;
import app.hybrx.model.MorningCheckState;
import app.hybrx.model.SportType;
import app.hybrx.repository.DailyCheckInRepository;
import app.hybrx.repository.MorningCheckRepository;
import app.hybrx.repository.PainReportRepository;
import app.hybrx.repository.PainReportRepository.PainReport;
import app.hybrx.repository.RecentTrainingRepository;
import app.hybrx.service.WeekAdaptation.Action;
import app.hybrx.service.WeekAdaptation.Decision;
import app.hybrx.service.WeekAdaptation.Worked;

/**
 * Il controllo del mattino della settimana adattiva (fase C, docs/lavoro/SETTIMANA-ADATTIVA.md §5): alla prima apertura
 * della home del giorno guarda le sedute di oggi con quello che è stato allenato ieri e l'altro ieri, la condizione e i
 * dolori, e se qualcosa cambia lo propone in una carta con il perché, «Approva» e «Lascia com'è». Luca, 29/10: «Fai B e C».
 *
 * <p><b>Decide Java, il modello racconta</b> (§5.4). Le sedute che cambiano e come le decide {@link WeekAdaptation}; le righe
 * di «Cosa ho guardato» le scrive Java dai fatti, senza soglie né regole (§5.3, Luca: <i>«deve spiegare a parole perché [...]
 * non logico»</i>); il modello scrive solo il paragrafo del perché, dagli stessi fatti, passato dai controlli di ogni sua
 * risposta ({@link OneShotCoach}), e se non risponde c'è la frase fissa di Java. La proposta non dipende dal modello.
 *
 * <p><b>Quanto costa</b> (§5.5): il calcolo Java è a ogni apertura della home, ed è qualche lettura limitata a due giorni;
 * il modello al più una volta al giorno per atleta, e solo per chi ha qualcosa da proporre. Una giornata che non cambia non
 * costa niente. La carta arriva dopo la pagina (una richiesta sua), così la home non aspetta né conta queste letture.
 */
@Service
public class MorningCheck {

    /** Le zone del corpo che, tutte insieme, si dicono «le gambe». */
    private static final Set<BodyArea> LEGS = EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS,
            BodyArea.HAMSTRINGS, BodyArea.KNEE, BodyArea.CALF, BodyArea.ANKLE_FOOT);

    /** La corsia del modello, sotto i consigli che l'atleta non ha chiesto ({@code advice:week-adaptation}). */
    static final String FEATURE = "week-adaptation";

    private static final OneShotCoach.ErrorKeys ERRORS = OneShotCoach.ErrorKeys.under("morning.coach");

    /**
     * Cosa scrive il modello, e cosa no. Il perché come un allenatore (colloquiale) o in termini tecnici, mai come una regola:
     * la scelta di Luca del 29/10 sul primo mock.
     */
    static final String RULES = """
            You are Hybrx, the coach in the Hybrx app. Every morning the app looks at today's planned sessions
            and changes some of them; the change is already decided and listed below with the facts behind it.
            Write WHY, for the athlete, in two or three short sentences, in the second person: like a coach
            talking to them, or in plain technical terms. Mention only the facts below that matter for this
            change - what they trained and which muscles, sleep, condition, check-up, pain, meals, steps - and
            never one that is not there.

            Never mention a rule, a threshold, a band, "equivalent pain", a percentage of the condition or any
            number that is not in the facts. Do not propose any other change, and do not tell them what to eat.
            No heading, no list, no greeting.
            """;

    private final DashboardService dashboard;
    private final WeekRearrangementService rearrangement;
    private final RecentTrainingRepository recent;
    private final ExerciseCatalog catalog;
    private final DailyCheckInRepository checkIns;
    private final PainReportRepository pains;
    private final GymPain gymPain;
    private final MorningCheckRepository store;
    private final OneShotCoach coach;
    private final PlanCalendar calendar;
    private final MessageSource messages;

    public MorningCheck(DashboardService dashboard, WeekRearrangementService rearrangement,
            RecentTrainingRepository recent, ExerciseCatalog catalog, DailyCheckInRepository checkIns,
            PainReportRepository pains, GymPain gymPain, MorningCheckRepository store, OneShotCoach coach,
            PlanCalendar calendar, MessageSource messages) {
        this.calendar = calendar;
        this.dashboard = dashboard;
        this.rearrangement = rearrangement;
        this.recent = recent;
        this.catalog = catalog;
        this.checkIns = checkIns;
        this.pains = pains;
        this.gymPain = gymPain;
        this.store = store;
        this.coach = coach;
        this.messages = messages;
    }

    /** Quello che è stato allenato, giorno per giorno: le discipline e gli esercizi, per le parole del carico. */
    record Done(List<SportType> sports, List<String> exercises) {

        boolean any() {
            return !sports.isEmpty() || !exercises.isEmpty();
        }
    }

    /** Tutti i fatti di stamattina, letti una volta: la decisione, la carta e il modello li leggono da qui. */
    record Facts(LocalDate today, int condition, ConditionToday conditionToday, Worked worked, Done yesterday,
            Done dayBefore, List<PainReport> pains, List<Decision> decisions) {

        /**
         * I passi proposti e le zone che li hanno decisi, in breve. La condizione no: risale ora per ora col riposo, e una
         * carta lasciata com'è alle otto tornava alle undici con la stessa proposta, o «Approva» toccato dopo il cambio di
         * fascia era rifiutato. Quando la condizione cambia la decisione, cambiano i passi, e l'impronta con loro.
         */
        String fingerprint() {
            String what = decisions.stream().map(d -> d.step().toString()).collect(Collectors.joining("|"))
                    + "#" + new java.util.TreeSet<>(worked.yesterday()) + "#"
                    + new java.util.TreeSet<>(worked.dayBefore());
            return Integer.toHexString(what.hashCode());
        }
    }

    // ---------- i fatti ----------

    /** I fatti di stamattina, o vuoto quando non c'è un carico da cui partire: l'anello senza storia non ha un numero. */
    Optional<Facts> facts(UUID userId, AthleteNow now) {
        DashboardSummary summary = dashboard.summaryFor(userId);
        Integer condition = summary.readiness();
        if (condition == null) {
            return Optional.empty();
        }
        LocalDate today = now.today();
        LocalDate yesterday = today.minusDays(1);
        Set<BodyArea> workedYesterday = EnumSet.noneOf(BodyArea.class);
        Set<BodyArea> workedBefore = EnumSet.noneOf(BodyArea.class);
        List<SportType> sportsYesterday = new ArrayList<>();
        List<SportType> sportsBefore = new ArrayList<>();
        for (RecentTrainingRepository.Done done : recent.workouts(userId, today.minusDays(2), yesterday, now.zone())) {
            SportType sport = SportType.normalize(done.sport());
            boolean wasYesterday = done.day().equals(yesterday);
            (wasYesterday ? workedYesterday : workedBefore).addAll(PainAdaptation.loadedBy(sport));
            List<SportType> into = wasYesterday ? sportsYesterday : sportsBefore;
            if (!into.contains(sport)) {
                into.add(sport);
            }
        }
        List<String> gymYesterday = new ArrayList<>();
        List<String> gymBefore = new ArrayList<>();
        for (RecentTrainingRepository.Exercise exercise
                : recent.gymExercises(userId, today.minusDays(2), yesterday, now.zone())) {
            boolean wasYesterday = exercise.day().equals(yesterday);
            catalog.find(exercise.catalogId()).or(() -> catalog.named(exercise.name()))
                    .flatMap(PainAdaptation::loadedBy)
                    .ifPresent(zones -> (wasYesterday ? workedYesterday : workedBefore).addAll(zones));
            List<String> into = wasYesterday ? gymYesterday : gymBefore;
            if (exercise.name() != null && !into.contains(exercise.name())) {
                into.add(exercise.name());
            }
        }
        // I DOMS del check-up contano come zona lavorata (§3.1): sono la stanchezza che l'atleta sente, detta da lui.
        PainAdaptation.Sore.of(checkIns.findLatestByUserId(userId), Instant.now())
                .ifPresent(sore -> workedYesterday.addAll(sore.parts()));
        Worked worked = new Worked(workedYesterday, workedBefore);

        List<PainReport> open = pains.openFor(userId);
        List<PainAdaptation.Planned> planned = rearrangement.fromAPlanOn(userId, today);
        List<Decision> decisions = WeekAdaptation.today(today, condition, worked, open, planned,
                gymZones(userId, planned, worked));
        return Optional.of(new Facts(today, condition, summary.condition(), worked,
                new Done(sportsYesterday, gymYesterday), new Done(sportsBefore, gymBefore), open, decisions));
    }

    /** Le zone stanche che le schede di oggi caricano: una lettura per zona, e le zone stanche sono poche. */
    private Map<UUID, Set<BodyArea>> gymZones(UUID userId, List<PainAdaptation.Planned> planned, Worked worked) {
        Set<UUID> plans = planned.stream().filter(s -> s.sport() == SportType.STRENGTH && s.planId() != null)
                .map(PainAdaptation.Planned::planId).collect(Collectors.toSet());
        Map<UUID, Set<BodyArea>> zones = new HashMap<>();
        if (plans.isEmpty()) {
            return zones;
        }
        Set<BodyArea> tired = EnumSet.noneOf(BodyArea.class);
        tired.addAll(worked.yesterday());
        tired.addAll(worked.dayBefore());
        for (BodyArea area : tired) {
            gymPain.plansLoading(userId, plans, area).forEach((plan, loads) -> {
                if (Boolean.TRUE.equals(loads)) {
                    zones.computeIfAbsent(plan, p -> EnumSet.noneOf(BodyArea.class)).add(area);
                }
            });
        }
        return zones;
    }

    // ---------- la carta ----------

    /**
     * La carta di stamattina, o vuoto: niente da cambiare, o l'atleta ha già scelto. La prima volta del giorno che c'è
     * qualcosa da proporre il perché lo scrive il modello; se i fatti cambiano durante il giorno, la proposta nuova ha la
     * frase di Java - il modello al più una volta al giorno (§5.1).
     */
    public Optional<MorningCard> card(UUID userId, AthleteNow now, Locale locale) {
        Facts facts = facts(userId, now).orElse(null);
        if (facts == null || facts.decisions().isEmpty()) {
            return Optional.empty();
        }
        String fingerprint = facts.fingerprint();
        Optional<MorningCheckRepository.Stored> stored = store.of(userId, facts.today());
        String why;
        if (stored.isPresent() && stored.get().fingerprint().equals(fingerprint)) {
            if (stored.get().state() != MorningCheckState.PROPOSED) {
                return Optional.empty();
            }
            why = stored.get().why();
        } else {
            why = stored.isPresent() ? fallback(facts, locale) : written(userId, facts, locale);
            store.propose(userId, facts.today(), fingerprint, why);
        }
        MorningCard card = card(facts, why, fingerprint, locale);
        return Optional.of(conflictOf(userId, facts)
                .map(conflict -> new MorningCard(card.condition(), card.heading(), card.whyHtml(), card.changes(),
                        card.looked(), card.fingerprint(), PlanReconciliation.conflict(conflict.key(), conflict.asks(),
                                conflict.without(), conflict.solutions(), messages, locale)))
                .orElse(card));
    }

    // ---------- il piano non torna ----------

    /**
     * La seduta chiave che oggi salta, con le soluzioni e i chilometri della settimana (fase B2, §3.8).
     *
     * @param planId il piano della seduta, per ripianificare
     */
    record Conflict(WeekRearranger.Session key, UUID planId, List<PlanReconciliation.Solution> solutions,
            java.math.BigDecimal asks, java.math.BigDecimal without) {
    }

    /**
     * «Il piano non torna», quando una decisione di oggi fa saltare il lungo o le ripetute di un piano: spostarli a un giorno
     * della settimana con il tempo, farli oggi a metà, accettare la settimana più leggera, o ripianificare il blocco. La
     * settimana la legge {@link WeekRearrangementService#forTheWeek}, la stessa della pagina degli orari: i minuti, i riposi,
     * le sedute intorno. Solo in quel caso: una giornata senza una seduta chiave che salta non legge la settimana.
     */
    private Optional<Conflict> conflictOf(UUID userId, Facts facts) {
        Decision skipped = facts.decisions().stream()
                .filter(d -> d.action() == Action.SKIP && (d.session().kind() == app.hybrx.model.SessionKind.LONG_RUN
                        || d.session().kind() == app.hybrx.model.SessionKind.QUALITY))
                .findFirst().orElse(null);
        if (skipped == null) {
            return Optional.empty();
        }
        LocalDate monday = TrainingWeek.containing(facts.today()).monday();
        WeekRearrangementService.ForTheWeek week = rearrangement.forTheWeek(userId, monday);
        WeekRearranger.Session key = week.sessions().stream().filter(s -> s.id().equals(skipped.session().id()))
                .findFirst().orElse(null);
        UUID planId = week.planOf(skipped.session().id());
        if (key == null || planId == null) {
            return Optional.empty();
        }
        List<WeekRearranger.Session> after = week.sessions().stream().filter(s -> !s.id().equals(key.id())).toList();
        java.math.BigDecimal asks = PlanReconciliation.runKm(week.sessions().stream()
                .filter(s -> week.ofAPlan(s.id()) && !s.day().isBefore(monday)).toList());
        java.math.BigDecimal without = asks.subtract(key.sport() == SportType.RUNNING && key.km() != null ? key.km()
                : java.math.BigDecimal.ZERO);
        List<PlanReconciliation.Solution> solutions = PlanReconciliation.solutions(key, after, week.minutes(),
                facts.today().plusDays(1), monday.plusDays(6), true, calendar.canReplan(userId, planId, monday),
                week.races());
        return Optional.of(new Conflict(key, planId, solutions, asks, without));
    }

    /**
     * «Approva»: i passi ricalcolati, se sono quelli che la carta mostrava, tutti o nessuno, e la proposta chiusa nella
     * stessa transazione. Con «Il piano non torna», la soluzione scelta ({@code choice}) al posto del salto; «Ripianificare»
     * riscrive le settimane del piano dal lunedì dopo.
     *
     * @return la chiave del rifiuto, o null quando è fatto
     */
    @org.springframework.transaction.annotation.Transactional
    public String approve(UUID userId, AthleteNow now, String seen, String choice, Locale locale) {
        Facts facts = facts(userId, now).orElse(null);
        if (facts == null || facts.decisions().isEmpty() || !facts.fingerprint().equals(seen)) {
            return "morning.error.changed";
        }
        List<WeekRearrangementService.Step> steps = new java.util.ArrayList<>(
                facts.decisions().stream().map(Decision::step).toList());
        // Con «Il piano non torna» la soluzione scelta prende il posto del salto: un codice dell'elenco che si ricalcola qui.
        Conflict conflict = conflictOf(userId, facts).orElse(null);
        PlanReconciliation.Solution solution = null;
        if (conflict != null) {
            solution = PlanReconciliation.chosen(conflict.solutions(), choice).orElse(null);
            if (solution == null) {
                return "morning.error.changed";
            }
            UUID key = conflict.key().id();
            steps.removeIf(step -> key.equals(step.sessionId()));
            steps.addAll(PlanReconciliation.stepsOf(conflict.key(), solution));
        }
        if (rearrangement.apply(userId, steps).problem() != null) {
            return "morning.error.changed";
        }
        // Applicati e chiusa insieme, o niente: una proposta che non è più quella in tabella (un altro tocco, un'altra
        // scheda) rimette a posto anche i passi appena scritti.
        if (!store.close(userId, facts.today(), seen, MorningCheckState.APPROVED)) {
            org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus()
                    .setRollbackOnly();
            return "morning.error.changed";
        }
        if (solution != null && solution.kind() == PlanReconciliation.Kind.REPLAN) {
            calendar.replanFrom(userId, conflict.planId(), TrainingWeek.containing(now.today()).monday().plusWeeks(1),
                    locale);
        }
        return null;
    }

    /** «Lascia com'è»: la giornata resta com'era, e la carta non torna finché i fatti non cambiano. */
    public String keep(UUID userId, AthleteNow now, String seen) {
        return store.close(userId, now.today(), seen == null ? "" : seen, MorningCheckState.KEPT) ? null
                : "morning.error.changed";
    }

    // ---------- le parole ----------

    /** Il perché dal modello, o la frase fissa quando il modello non risponde: la proposta non dipende da lui. */
    private String written(UUID userId, Facts facts, Locale locale) {
        GymCoachReply reply = coach.askForAdvice(userId, FEATURE, RULES, forTheModel(facts, locale), ERRORS);
        return reply.isAnswered() && !reply.safeHtml().isBlank() ? reply.safeHtml() : fallback(facts, locale);
    }

    /** I fatti per il modello, in righe: quelli che ha la carta, e niente di più. */
    String forTheModel(Facts facts, Locale locale) {
        StringBuilder text = new StringBuilder();
        text.append("Today: ").append(facts.today().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH))
                .append(".\nCondition today: ").append(facts.condition()).append(" out of 100.\n");
        text.append("Trained yesterday: ").append(doneInWords(facts.yesterday(), Locale.ENGLISH)).append(".\n");
        text.append("Trained the day before: ").append(doneInWords(facts.dayBefore(), Locale.ENGLISH)).append(".\n");
        // I fatti della condizione senza i punti tolti: il modello non deve poter scrivere la regola (§5.3).
        List<String> felt = facts.conditionToday().reasons().stream().map(MorningCheck::inEnglish).toList();
        if (!felt.isEmpty()) {
            text.append("What else weighs today: ").append(String.join(", ", felt)).append(".\n");
        }
        if (!facts.conditionToday().missing().isEmpty()) {
            text.append("Not known today: ").append(facts.conditionToday().missingInOrder().stream()
                    .map(source -> source.name().toLowerCase(Locale.ROOT).replace('_', '-'))
                    .collect(Collectors.joining(", "))).append(".\n");
        }
        if (!facts.pains().isEmpty()) {
            text.append("Pain they reported: ").append(facts.pains().stream()
                    .map(p -> p.area().name().toLowerCase(Locale.ROOT).replace('_', ' ') + " " + p.intensity() + "/10")
                    .collect(Collectors.joining(", "))).append(".\n");
        }
        text.append("Today's changes, already decided:\n");
        for (Decision decision : facts.decisions()) {
            text.append("- ").append(sessionName(decision, Locale.ENGLISH)).append(": ")
                    .append(decision.action() == Action.SKIP ? "skipped today"
                            : "20% shorter (" + before(decision, locale) + " -> " + after(decision, locale) + ")")
                    .append(", because ").append(zonesInWords(decision.zones(), Locale.ENGLISH)).append(' ')
                    .append(decision.fromPain() ? "hurt" : "were trained " + when(facts, decision, Locale.ENGLISH))
                    .append(".\n");
        }
        return text.toString();
    }

    /** Un fatto della condizione per il modello, senza punti né soglie. */
    private static String inEnglish(Reason reason) {
        return switch (reason) {
            case SLEEP_UNDER_7 -> "slept under 7 hours last night";
            case SLEEP_UNDER_6 -> "slept under 6 hours last night";
            case SLEEP_UNDER_5 -> "slept under 5 hours last night";
            case SLEEP_QUALITY_2 -> "slept badly, says the check-up";
            case SLEEP_QUALITY_1 -> "slept very badly, says the check-up";
            case FATIGUE_4 -> "fatigue 4 out of 5 in the check-up";
            case FATIGUE_5 -> "fatigue 5 out of 5 in the check-up";
            case SORENESS -> "very sore, says the check-up";
            case STEPS_SPIKE -> "many more steps than usual";
            case KCAL_LOW -> "ate less than their target yesterday";
            case CARBS_LOW -> "few carbohydrates yesterday, a training day";
            case PROTEIN_LOW -> "little protein yesterday";
        };
    }

    /** La frase fissa del perché, in HTML: le zone, quando, e cosa cambia. */
    private String fallback(Facts facts, Locale locale) {
        Decision first = facts.decisions().get(0);
        String key = first.action() == Action.SKIP ? "morning.why.skip" : "morning.why.ease";
        String sentence = word(key, locale, zonesInWords(first.zones(), locale), when(facts, first, locale),
                sessionName(first, locale).toLowerCase(locale));
        return "<p>" + HtmlUtils.htmlEscape(sentence) + "</p>";
    }

    private MorningCard card(Facts facts, String why, String fingerprint, Locale locale) {
        List<Decision> decisions = facts.decisions();
        String heading = decisions.size() > 1 ? word("morning.heading.many", locale, decisions.size())
                : decisions.get(0).action() == Action.SKIP
                        ? word("morning.heading.skip", locale, sessionName(decisions.get(0), locale).toLowerCase(locale))
                        : word("morning.heading.ease", locale);
        String day = word("morning.today", locale, facts.today().getDayOfWeek().getDisplayName(TextStyle.FULL, locale),
                facts.today().getDayOfMonth());
        List<MorningCard.Change> changes = new ArrayList<>();
        for (Decision decision : decisions) {
            boolean skip = decision.action() == Action.SKIP;
            String sub = decision.fromPain()
                    ? word("morning.sub.pain", locale, capitalized(zonesInWords(decision.zones(), locale), locale),
                            decision.intensity(), facts.condition())
                    : word("morning.sub.tired", locale, zonesInWords(decision.zones(), locale),
                            when(facts, decision, locale), facts.condition());
            changes.add(new MorningCard.Change(decision.session().sport(), day,
                    skip ? null : before(decision, locale),
                    skip ? sessionName(decision, locale) + " · " + before(decision, locale) : after(decision, locale),
                    word(skip ? "morning.badge.skip" : "morning.badge.ease", locale), skip, sub));
        }
        return new MorningCard(facts.condition(), heading, why, changes, looked(facts, locale), fingerprint);
    }

    /** «Cosa ho guardato»: carico, condizione, sonno, check-up, dolori, pasti, passi, sempre in quest'ordine. */
    private List<MorningCard.Looked> looked(Facts facts, Locale locale) {
        ConditionToday condition = facts.conditionToday();
        List<MorningCard.Looked> rows = new ArrayList<>();
        boolean tired = facts.decisions().stream().anyMatch(d -> !d.fromPain());
        rows.add(new MorningCard.Looked("load", loadInWords(facts, locale),
                tired ? MorningCard.State.WEIGHS : MorningCard.State.OK));
        rows.add(new MorningCard.Looked("condition", word("morning.looked.condition.value", locale, facts.condition()),
                facts.condition() < WeekAdaptation.MIDDLE ? MorningCard.State.WEIGHS : MorningCard.State.OK));
        rows.add(fromCondition("sleep", Source.SLEEP, EnumSet.of(Reason.SLEEP_UNDER_7, Reason.SLEEP_UNDER_6,
                Reason.SLEEP_UNDER_5, Reason.SLEEP_QUALITY_2, Reason.SLEEP_QUALITY_1), condition, locale));
        rows.add(fromCondition("checkup", Source.CHECK_UP, EnumSet.of(Reason.FATIGUE_4, Reason.FATIGUE_5,
                Reason.SORENESS), condition, locale));
        rows.add(painRow(facts, locale));
        rows.add(fromCondition("meals", Source.EATING, EnumSet.of(Reason.KCAL_LOW, Reason.CARBS_LOW,
                Reason.PROTEIN_LOW), condition, locale));
        rows.add(fromCondition("steps", Source.STEPS, EnumSet.of(Reason.STEPS_SPIKE), condition, locale));
        return rows;
    }

    /** Una riga dalle fonti della condizione: il motivo che ha pesato, il dato che mancava, o in ordine. */
    private MorningCard.Looked fromCondition(String key, Source source, Set<Reason> reasons, ConditionToday condition,
            Locale locale) {
        List<String> said = condition.reasons().stream().filter(reasons::contains)
                .map(reason -> word("morning.reason." + reason.name(), locale)).toList();
        if (!said.isEmpty()) {
            return new MorningCard.Looked(key, String.join(", ", said), MorningCard.State.WEIGHS);
        }
        if (condition.misses(source)) {
            return new MorningCard.Looked(key, word("morning.looked." + key + ".missing", locale),
                    MorningCard.State.MISSING);
        }
        return new MorningCard.Looked(key, word("morning.looked." + key + ".ok", locale), MorningCard.State.OK);
    }

    private MorningCard.Looked painRow(Facts facts, Locale locale) {
        Set<BodyArea> deciding = facts.decisions().stream().flatMap(d -> d.zones().stream())
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(BodyArea.class)));
        List<String> touching = facts.pains().stream().filter(p -> deciding.contains(p.area()))
                .map(p -> word("morning.looked.pain.value", locale,
                        PainAdaptation.label(messages, p.area(), p.side(), locale), p.intensity()))
                .toList();
        if (!touching.isEmpty()) {
            return new MorningCard.Looked("pain", String.join(", ", touching), MorningCard.State.WEIGHS);
        }
        return new MorningCard.Looked("pain", word(facts.pains().isEmpty() ? "morning.looked.pain.none"
                : "morning.looked.pain.elsewhere", locale), MorningCard.State.OK);
    }

    /** «ieri corsa e palestra (squat, affondi); l'altro ieri niente», o che non c'è stato niente. */
    private String loadInWords(Facts facts, Locale locale) {
        if (!facts.yesterday().any() && !facts.dayBefore().any() && !facts.worked().any()) {
            return word("morning.looked.load.none", locale);
        }
        List<String> parts = new ArrayList<>();
        if (facts.yesterday().any()) {
            parts.add(word("morning.looked.load.yesterday", locale, doneInWords(facts.yesterday(), locale)));
        }
        if (facts.dayBefore().any()) {
            parts.add(word("morning.looked.load.dayBefore", locale, doneInWords(facts.dayBefore(), locale)));
        }
        if (parts.isEmpty()) {
            // Niente registrato, ma i DOMS del check-up: la stanchezza detta dall'atleta.
            parts.add(word("morning.looked.load.sore", locale));
        }
        return String.join("; ", parts);
    }

    /** «corsa e palestra (squat, affondi)», o «niente». */
    private String doneInWords(Done done, Locale locale) {
        if (!done.any()) {
            return word("morning.done.nothing", locale);
        }
        Set<String> names = new LinkedHashSet<>();
        done.sports().forEach(sport -> names.add(word("sport." + sport.name().toLowerCase(Locale.ROOT), locale)
                .toLowerCase(locale)));
        String sports = String.join(", ", names);
        if (done.exercises().isEmpty()) {
            return sports;
        }
        String exercises = done.exercises().stream().limit(2).map(name -> name.toLowerCase(locale))
                .collect(Collectors.joining(", "));
        return (sports.isEmpty() ? word("sport.strength", locale).toLowerCase(locale) : sports) + " (" + exercises + ")";
    }

    /** «le gambe» quando le zone sono quasi tutte delle gambe, se no i loro nomi. */
    private String zonesInWords(Set<BodyArea> zones, Locale locale) {
        Set<BodyArea> legs = EnumSet.noneOf(BodyArea.class);
        legs.addAll(zones);
        legs.retainAll(LEGS);
        if (legs.size() >= 3) {
            return word("morning.zones.legs", locale);
        }
        return zones.stream().sorted().limit(2)
                .map(area -> word(area.messageKey(), locale).toLowerCase(locale))
                .collect(Collectors.joining(word("morning.zones.and", locale)));
    }

    /** «ieri» se una delle zone che hanno deciso era di ieri, se no «l'altro ieri». */
    private String when(Facts facts, Decision decision, Locale locale) {
        boolean yesterday = decision.zones().stream().anyMatch(facts.worked().yesterday()::contains);
        return word(yesterday ? "morning.when.yesterday" : "morning.when.dayBefore", locale);
    }

    /** «Le ripetute», «Il lungo», o la disciplina. */
    private String sessionName(Decision decision, Locale locale) {
        PainAdaptation.Planned session = decision.session();
        if (session.kind() != null) {
            return word("adapted.kind." + session.kind().name(), locale);
        }
        return session.sport() == null ? word("adapted.kind.session", locale)
                : word("sport." + session.sport().name().toLowerCase(Locale.ROOT), locale);
    }

    private static String before(Decision decision, Locale locale) {
        PainAdaptation.Planned session = decision.session();
        return new app.hybrx.dto.AdaptedWeek.Item(session.sport(), session.km(),
                session.minutes() == null ? null : session.minutes().intValue(), null, false, false).label(locale);
    }

    private static String after(Decision decision, Locale locale) {
        WeekRearrangementService.Step step = decision.step();
        return new app.hybrx.dto.AdaptedWeek.Item(decision.session().sport(), step.km(), step.min(), null, false, false)
                .label(locale);
    }

    private static String capitalized(String text, Locale locale) {
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase(locale) + text.substring(1);
    }

    private String word(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, locale);
    }
}
