package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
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

import app.myono.dto.AthleteNow;
import app.myono.dto.ConditionToday;
import app.myono.dto.ConditionToday.Reason;
import app.myono.dto.ConditionToday.Source;
import app.myono.dto.DashboardSummary;
import app.myono.dto.GymCoachReply;
import app.myono.dto.MorningCard;
import app.myono.model.BodyArea;
import app.myono.model.MorningCheckState;
import app.myono.model.SportType;
import app.myono.repository.MorningCheckRepository;
import app.myono.repository.PainReportRepository;
import app.myono.repository.PainReportRepository.PainReport;
import app.myono.service.WeekAdaptation.Action;
import app.myono.service.WeekAdaptation.Decision;
import app.myono.service.WeekAdaptation.Worked;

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


    /** La corsia del modello, sotto i consigli che l'atleta non ha chiesto ({@code advice:week-adaptation}). */
    static final String FEATURE = "week-adaptation";

    private static final OneShotCoach.ErrorKeys ERRORS = OneShotCoach.ErrorKeys.under("morning.coach");

    /**
     * Cosa scrive il modello, e cosa no. Il perché come un allenatore, a parole, mai come una regola: la scelta di Luca del
     * 29/10 sul primo mock. Dal 02/11 il divieto di scrivere regole, soglie, fasce e percentuali non sta più qui: è quello di
     * ogni superficie, {@link SecureCoachPrompt#HOW_MYONO_DECIDES}, che {@link OneShotCoach} aggiunge a queste righe.
     */
    static final String RULES = """
            You are Myono, the coach in the Myono app. Every morning the app looks at today's planned sessions
            and changes some of them; the change is already decided and listed below with the facts behind it.
            Write WHY, for the athlete, in two or three short sentences, in the second person: like a coach
            talking to them, in plain words. Mention only the facts below that matter for this
            change - what they trained and which muscles, sleep, condition, check-up, pain, meals, steps - and
            never one that is not there.

            Never mention "equivalent pain", or any number that is not in the facts. Do not propose any other
            change, and do not tell them what to eat.
            No heading, no list, no greeting.
            """;

    private final DashboardService dashboard;
    /** Chi è l'atleta (07/11), o null nelle prove che costruiscono il servizio a mano. */
    private final AthleteBasics basics;
    private final WeekRearrangementService rearrangement;
    /** Le zone lavorate ieri e l'altro ieri: le stesse che legge la seduta in palestra ({@link GymPain}). */
    private final RecentlyTrained recentlyTrained;
    private final app.myono.repository.DomsRepository domsRepository;
    private final PainReportRepository pains;
    private final GymPain gymPain;
    private final MorningCheckRepository store;
    private final OneShotCoach coach;
    private final PlanCalendar calendar;
    private final MessageSource messages;

    /** Senza il blocco del profilo: le prove che costruiscono il servizio a mano. */
    public MorningCheck(DashboardService dashboard, WeekRearrangementService rearrangement,
            RecentlyTrained recentlyTrained, app.myono.repository.DomsRepository domsRepository,
            PainReportRepository pains, GymPain gymPain, MorningCheckRepository store, OneShotCoach coach,
            PlanCalendar calendar, MessageSource messages) {
        this(dashboard, rearrangement, recentlyTrained, domsRepository, pains, gymPain, store, coach, calendar, messages, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public MorningCheck(DashboardService dashboard, WeekRearrangementService rearrangement,
            RecentlyTrained recentlyTrained, app.myono.repository.DomsRepository domsRepository,
            PainReportRepository pains, GymPain gymPain, MorningCheckRepository store, OneShotCoach coach,
            PlanCalendar calendar, MessageSource messages, AthleteBasics basics) {
        this.basics = basics;
        this.calendar = calendar;
        this.dashboard = dashboard;
        this.rearrangement = rearrangement;
        this.recentlyTrained = recentlyTrained;
        this.domsRepository = domsRepository;
        this.pains = pains;
        this.gymPain = gymPain;
        this.store = store;
        this.coach = coach;
        this.messages = messages;
    }

    /** Cosa può il piano dell'atleta (22/11, lotto 6); tutto aperto nelle prove che costruiscono la classe a mano. */
    private PlanFeatures features = PlanFeatures.everything();

    @org.springframework.beans.factory.annotation.Autowired
    public void setPlanFeatures(PlanFeatures features) {
        this.features = features;
    }

    /** Tutti i fatti di stamattina, letti una volta: la decisione, la carta e il modello li leggono da qui. */
    record Facts(LocalDate today, int condition, ConditionToday conditionToday, Worked worked,
            RecentlyTrained.Done yesterday, RecentlyTrained.Done dayBefore, List<PainReport> pains,
            List<Decision> decisions) {

        /**
         * I passi proposti e le zone che li hanno decisi, in breve. La condizione no: risale ora per ora col riposo, e una
         * carta lasciata com'è alle otto tornava alle undici con la stessa proposta, o «Approva» toccato dopo il cambio di
         * fascia era rifiutato. Quando la condizione cambia la decisione, cambiano i passi, e l'impronta con loro.
         */
        String fingerprint() {
            String what = decisions.stream().map(d -> d.step().toString()).collect(Collectors.joining("|"))
                    + "#" + new java.util.TreeSet<>(worked.yesterday()) + "#"
                    + new java.util.TreeSet<>(worked.dayBefore()) + "#" + new java.util.TreeMap<>(worked.sore());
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
        RecentlyTrained.Recent recent = recentlyTrained.of(userId, today, now.zone());
        // I DOMS del check-up sono un dolore muscolare detto dall'atleta, con il suo numero, e pesano anche con l'anello alto
        // (Luca, 02/12: «io posso avere condizione alta ma comunque dolore muscolare»). Fino al 02/12 stavano fra le zone
        // allenate ieri: con la tabella invertita un anello sopra 50 li avrebbe portati a 2, e la corsa con le gambe
        // indolenzite non cambiava.
        Map<BodyArea, Integer> sore = new java.util.EnumMap<>(BodyArea.class);
        PainAdaptation.Sore.of(domsRepository.openFor(userId), today)
                .ifPresent(doms -> doms.parts().forEach(part -> sore.put(part, doms.level())));
        Worked worked = new Worked(recent.worked().yesterday(), recent.worked().dayBefore(), sore);

        List<PainReport> open = pains.openFor(userId);
        List<PainAdaptation.Planned> planned = rearrangement.fromAPlanOn(userId, today);
        List<Decision> decisions = WeekAdaptation.today(today, condition, worked, open, planned,
                gymZones(userId, planned, worked), rearrangement.easedForAPain(userId, planned));
        return Optional.of(new Facts(today, condition, summary.condition(), worked, recent.yesterday(),
                recent.dayBefore(), open, decisions));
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
        tired.addAll(worked.sore().keySet());
        for (BodyArea area : tired) {
            gymPain.plansLoading(userId, plans, area).loads().forEach((plan, loads) -> {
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
        // La settimana che si riadatta da sola è da Pro in su (22/11, lotto 6; DECISIONI 2026-11-21 (7)): per il Gratuito
        // nessuna carta, e nessun calcolo né chiamata. Gli resta «Riorganizza la settimana» a mano.
        if (!features.allows(userId, PlanFeatures.Feature.ADAPTIVE_WEEK)) {
            return Optional.empty();
        }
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
     * settimana la legge {@link WeekRearrangementService#forTheWeek}, la stessa di «Riorganizza la settimana»: i riposi,
     * le sedute intorno. Solo in quel caso: una giornata senza una seduta chiave che salta non legge la settimana.
     */
    private Optional<Conflict> conflictOf(UUID userId, Facts facts) {
        Decision skipped = facts.decisions().stream()
                .filter(d -> d.action() == Action.SKIP && (d.session().kind() == app.myono.model.SessionKind.LONG_RUN
                        || d.session().kind() == app.myono.model.SessionKind.QUALITY))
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
        java.math.BigDecimal without = asks.subtract(key.isRun() && key.km() != null ? key.km()
                : java.math.BigDecimal.ZERO);
        // «Due attività uguali di fila» (05/11, Luca: «La domanda, sì, di fila deve arrivare anche dal controllo del mattino»):
        // con «Mai» la seduta chiave non va accanto a un'attività uguale, con «Quando approvo io» quel giorno è una scelta a
        // parte, «Sì, di fila».
        UserService.WeekPreferences stated = rearrangement.preferencesOf(userId);
        PlanReconciliation.Alike alike = stated.asksForAlike() ? PlanReconciliation.Alike.ASKS
                : stated.neverAlikeBackToBack() ? PlanReconciliation.Alike.APART : PlanReconciliation.Alike.FREE;
        List<PlanReconciliation.Solution> solutions = PlanReconciliation.solutions(key, after, week.minutes(),
                facts.today().plusDays(1), monday.plusDays(6), true, calendar.canReplan(userId, planId, monday),
                week.races(), alike);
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
        // Una pagina rimasta aperta da prima, o una richiesta scritta a mano: niente si applica, con la frase del piano.
        if (!features.allows(userId, PlanFeatures.Feature.ADAPTIVE_WEEK)) {
            return PlanFeatures.Feature.ADAPTIVE_WEEK.messageKey();
        }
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
        // La seduta di oggi tolta per un dolore porta il suo nome (07/11), come con «Toglile»: torna quando il dolore passa, e
        // «Riorganizza» dello stesso giorno propone di rimetterla. Fino ad allora il controllo del mattino la toglieva senza
        // nome, e per il resto dell'app era un «non la faccio» qualunque.
        java.util.Set<UUID> applied = steps.stream().filter(step -> "DROP".equals(step.op()))
                .map(WeekRearrangementService.Step::sessionId).collect(java.util.stream.Collectors.toSet());
        List<PainReportRepository.PainReport> open = pains.openFor(userId);
        for (Decision decision : facts.decisions()) {
            if (!decision.fromPain() || !applied.contains(decision.session().id())) {
                continue;
            }
            open.stream().filter(pain -> decision.zones().contains(pain.area()))
                    .max(java.util.Comparator.comparingInt(PainReportRepository.PainReport::intensity))
                    .ifPresent(pain -> rearrangement.rememberDrop(userId, decision.session().id(),
                            new app.myono.repository.PlannedSessionEaseRepository.ForPain(pain.area(), pain.side())));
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
        // Con chi è (07/11, Luca: «Deve SEMPRE considerare tutto»): il perché di un taglio si dice anche con la sua età.
        StringBuilder context = new StringBuilder(forTheModel(facts, locale));
        if (basics != null) {
            basics.appendTo(context, userId, facts.today());
        }
        GymCoachReply reply = coach.askForAdvice(userId, FEATURE, RULES, context.toString(), ERRORS);
        return reply.isAnswered() && !reply.safeHtml().isBlank() ? reply.safeHtml() : fallback(facts, locale);
    }

    /** I fatti per il modello, in righe: quelli che ha la carta, e niente di più. */
    String forTheModel(Facts facts, Locale locale) {
        StringBuilder text = new StringBuilder();
        text.append("Today: ").append(facts.today().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH))
                .append(".\nCondition today: ").append(facts.condition()).append(" out of 100.\n");
        text.append("Trained yesterday: ").append(doneInWords(facts.yesterday(), Locale.ENGLISH)).append(".\n");
        text.append("Trained the day before: ").append(doneInWords(facts.dayBefore(), Locale.ENGLISH)).append(".\n");
        // I fatti della condizione senza i punti tolti né le soglie: il modello non deve poter scrivere la regola (§5.3).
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
            // Con il lato (01/12): senza, il perché chiedeva a Davide «polpaccio destro o sinistro?» di un dolore già detto.
            text.append("Pain they reported: ").append(facts.pains().stream()
                    .map(p -> painInEnglish(p) + " " + p.intensity() + "/10")
                    .collect(Collectors.joining(", "))).append(".\n");
        }
        text.append("Today's changes, already decided:\n");
        for (Decision decision : facts.decisions()) {
            text.append("- ").append(sessionName(decision, Locale.ENGLISH)).append(": ")
                    // Da prima a dopo, senza la percentuale: era «20% shorter», e il modello la ripeteva (02/11).
                    .append(decision.action() == Action.SKIP ? "skipped today"
                            : "shorter (" + before(decision, locale) + " -> " + after(decision, locale) + ")")
                    .append(", because ")
                    .append(decision.fromPain() ? painsOf(facts, decision).stream().map(MorningCheck::painInEnglish)
                            .collect(Collectors.joining(", ")) + " hurt"
                            : decision.fromSoreness() ? zonesInWords(decision.zones(), Locale.ENGLISH)
                                    + " are sore, says this morning's check-up"
                            : zonesInWords(decision.zones(), Locale.ENGLISH) + " were trained "
                                    + when(facts, decision, Locale.ENGLISH))
                    .append(".\n");
        }
        return text.toString();
    }

    /** «right calf», «calf on both sides», «neck»: la zona e il lato, come l'atleta li ha detti. */
    private static String painInEnglish(PainReport pain) {
        String area = pain.area().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return switch (pain.side() == null ? BodyArea.Side.NONE : pain.side()) {
            case LEFT -> "left " + area;
            case RIGHT -> "right " + area;
            case BOTH -> area + " on both sides";
            case NONE -> area;
        };
    }

    /**
     * I dolori aperti sulle zone che hanno deciso una seduta, il più forte prima: quelli che la carta nomina con il lato. Mai
     * vuoto per una decisione presa da un dolore, che ne ha almeno uno.
     */
    private static List<PainReport> painsOf(Facts facts, Decision decision) {
        return facts.pains().stream().filter(p -> decision.zones().contains(p.area()))
                .sorted(java.util.Comparator.comparingInt(PainReport::intensity).reversed()).toList();
    }

    /**
     * Un fatto della condizione per il modello, senza punti né soglie: fino al 02/11 «under 7 hours» e «fatigue 4 out of
     * 5» erano le soglie stesse, e una frase del modello che le ripeteva diceva la regola.
     */
    private static String inEnglish(Reason reason) {
        return switch (reason) {
            case SLEEP_UNDER_7 -> "slept little last night";
            case SLEEP_UNDER_6 -> "slept very little last night";
            case SLEEP_UNDER_5 -> "hardly slept last night";
            case SLEEP_QUALITY_2 -> "slept badly, says the check-up";
            case SLEEP_QUALITY_1 -> "slept very badly, says the check-up";
            case FATIGUE_4 -> "tired, says the check-up";
            case FATIGUE_5 -> "very tired, says the check-up";
            case SORENESS -> "very sore, says the check-up";
            case STEPS_SPIKE -> "many more steps than usual";
            case PAIN_MILD -> "a mild open pain";
            case PAIN_MODERATE -> "an open pain";
            case PAIN_STRONG -> "a strong open pain";
            case INJURY -> "an open injury";
            case ENERGY_LOW -> "ate less than they burned yesterday and today";
            case ENERGY_EMPTY -> "ate much less than they burned yesterday and today";
            case FEVER -> "has a fever, says the check-up";
        };
    }

    /** La frase fissa del perché, in HTML: le zone, quando, e cosa cambia. */
    private String fallback(Facts facts, Locale locale) {
        Decision first = facts.decisions().get(0);
        String key = first.fromSoreness() ? "morning.why.sore"
                : first.action() == Action.SKIP ? "morning.why.skip" : "morning.why.ease";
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
            // Il dolore a parole, senza il numero: accanto a «più corta» il numero diceva la fascia che l'ha deciso (02/11).
            // Con il lato, come in «Cosa ho guardato» (01/12).
            String sub = decision.fromPain()
                    ? word("morning.sub.pain", locale, painsOf(facts, decision).stream()
                            .map(p -> PainAdaptation.label(messages, p.area(), p.side(), locale))
                            .collect(Collectors.joining("; ")), facts.condition())
                    : decision.fromSoreness() ? word("morning.sub.sore", locale, zonesInWords(decision.zones(), locale),
                            facts.condition())
                    : word("morning.sub.tired", locale, zonesInWords(decision.zones(), locale),
                            when(facts, decision, locale), facts.condition());
            changes.add(new MorningCard.Change(decision.session().sport(), day,
                    skip ? null : before(decision, locale),
                    skip ? sessionName(decision, locale) + " · " + before(decision, locale) : after(decision, locale),
                    word(skip ? "morning.badge.skip" : "morning.badge.ease", locale), skip, sub));
        }
        return new MorningCard(facts.condition(), heading, why, changes, looked(facts, locale), fingerprint);
    }

    /**
     * «Cosa ho guardato»: carico, condizione, sonno, check-up, dolori, passi, sempre in quest'ordine, e l'energia dove c'è
     * (30/12: dal 07/11 la condizione non contava più quello che si mangia).
     */
    private List<MorningCard.Looked> looked(Facts facts, Locale locale) {
        ConditionToday condition = facts.conditionToday();
        List<MorningCard.Looked> rows = new ArrayList<>();
        // Una decisione dei soli DOMS è del check-up, non del carico (revisione del 02/12).
        boolean tired = facts.decisions().stream().anyMatch(d -> !d.fromPain() && !d.fromSoreness());
        rows.add(new MorningCard.Looked("load", loadInWords(facts, locale),
                tired ? MorningCard.State.WEIGHS : MorningCard.State.OK));
        rows.add(new MorningCard.Looked("condition", word("morning.looked.condition.value", locale, facts.condition()),
                facts.condition() < WeekAdaptation.MIDDLE ? MorningCard.State.WEIGHS : MorningCard.State.OK));
        rows.add(fromCondition("sleep", Source.SLEEP, EnumSet.of(Reason.SLEEP_UNDER_7, Reason.SLEEP_UNDER_6,
                Reason.SLEEP_UNDER_5, Reason.SLEEP_QUALITY_2, Reason.SLEEP_QUALITY_1), condition, locale));
        rows.add(checkUpRow(condition, locale));
        rows.add(painRow(facts, locale));
        rows.add(fromCondition("steps", Source.STEPS, EnumSet.of(Reason.STEPS_SPIKE), condition, locale));
        if (condition.energy() != null) {
            rows.add(energyRow(condition.energy(), locale));
        }
        return rows;
    }

    private MorningCard.Looked energyRow(app.myono.dto.InstantEnergy.State energy, Locale locale) {
        return new MorningCard.Looked("energy", word("morning.looked.energy." + energy.key(), locale), switch (energy) {
            case READY -> MorningCard.State.OK;
            case LOW, EMPTY -> MorningCard.State.WEIGHS;
            case UNKNOWN -> MorningCard.State.MISSING;
        });
    }

    /** Una riga dalle fonti della condizione: il motivo che ha pesato, il dato che mancava, o in ordine. */
    private MorningCard.Looked fromCondition(String key, Source source, Set<Reason> reasons, ConditionToday condition,
            Locale locale) {
        List<String> said = condition.reasons().stream().filter(reasons::contains)
                .map(reason -> word("condition.reason." + reason.name(), locale)).toList();
        if (!said.isEmpty()) {
            return new MorningCard.Looked(key, String.join(", ", said), MorningCard.State.WEIGHS);
        }
        if (condition.misses(source)) {
            return new MorningCard.Looked(key, word("morning.looked." + key + ".missing", locale),
                    MorningCard.State.MISSING);
        }
        return new MorningCard.Looked(key, word("morning.looked." + key + ".ok", locale), MorningCard.State.OK);
    }

    /**
     * Il check-up: quello di oggi come le altre fonti; quello dei giorni prima - che la condizione legge per la fatica e
     * l'indolenzimento, 48 ore - si dice per quello che è (01/12). Diceva «in ordine» con il check-up di oggi «Da fare».
     */
    private MorningCard.Looked checkUpRow(ConditionToday condition, Locale locale) {
        Set<Reason> fromIt = EnumSet.of(Reason.FEVER, Reason.FATIGUE_4, Reason.FATIGUE_5, Reason.SORENESS);
        if (condition.misses(Source.CHECK_UP) || condition.checkUpToday()) {
            return fromCondition("checkup", Source.CHECK_UP, fromIt, condition, locale);
        }
        List<String> said = condition.reasons().stream().filter(fromIt::contains)
                .map(reason -> word("condition.reason." + reason.name(), locale)).toList();
        return said.isEmpty()
                ? new MorningCard.Looked("checkup", word("morning.looked.checkup.missing", locale),
                        MorningCard.State.MISSING)
                : new MorningCard.Looked("checkup", word("morning.looked.checkup.earlier", locale,
                        String.join(", ", said)), MorningCard.State.WEIGHS);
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
    private String doneInWords(RecentlyTrained.Done done, Locale locale) {
        return RecentlyTrained.inWords(done, messages, locale);
    }

    /** «le gambe» quando le zone sono quasi tutte delle gambe, se no i loro nomi. */
    private String zonesInWords(Set<BodyArea> zones, Locale locale) {
        return RecentlyTrained.zonesInWords(zones, messages, locale);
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
        return new app.myono.dto.AdaptedWeek.Item(session.sport(), session.km(),
                session.minutes() == null ? null : session.minutes().intValue(), null, false, false).label(locale);
    }

    private static String after(Decision decision, Locale locale) {
        WeekRearrangementService.Step step = decision.step();
        return new app.myono.dto.AdaptedWeek.Item(decision.session().sport(), step.km(), step.min(), null, false, false)
                .label(locale);
    }

    private String word(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, locale);
    }
}
