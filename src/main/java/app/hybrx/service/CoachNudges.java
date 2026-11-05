package app.hybrx.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.DailyCheckInView;
import app.hybrx.dto.ResultPrompt;
import app.hybrx.model.AppSection;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.repository.CoachNudgeRepository;
import app.hybrx.repository.NutritionEntryRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.SlicedPurge;

/**
 * <b>I messaggi che il coach scrive in chat da solo, con le parole di Java</b> (05/11, Luca: <i>«Implementa subito i
 * messaggi in chat. [...] L'importante è che siano messaggi sempre gestiti da Java, quindi che non costano calcolo. E poi,
 * se l'utente risponde con un testo a quei messaggi, allora lì deve subentrare il modello che risponde nel merito, con
 * logica»</i>). Nati dalla carta «Hybrx propone» della home che consigliava di alleggerire per un dolore: <i>«una buona
 * occasione per far mandare [...] un messaggio in chat all'utente che glielo ricordi, glielo faccia notare e ce lo
 * rimandi»</i>. Le notifiche del telefono verranno dopo, sugli stessi motivi.
 *
 * <p><b>Ogni motivo parla una volta</b>: per il suo soggetto - il giorno, la zona del dolore, il test - lo prende
 * {@link CoachNudgeRepository#claim} (V206), e solo chi lo prende scrive. Le frasi sono chiavi {@code nudge.*}, nella lingua
 * dell'atleta, e non dicono soglie (la regola di {@code SecureCoachPrompt.HOW_HYBRX_DECIDES}): dicono cosa e perché.
 *
 * <p><b>Quando.</b> All'apertura della home, in sottofondo ({@link #catchUpLater}), e della chat, prima di disegnarla
 * ({@link #catchUp}): senza le notifiche del telefono un messaggio esiste per essere letto quando l'atleta apre l'app, e un
 * giro per atleta all'apertura non cammina sulla lista di tutti. Le regole stanno in {@link #due}, che non legge niente.
 */
@Service
public class CoachNudges {

    private static final Logger log = LoggerFactory.getLogger(CoachNudges.class);

    /** I motivi, come li tiene la colonna {@code coach_nudges.kind}. */
    public enum Kind {
        /** Sedute nuove che caricano un dolore: la proposta di alleggerirle aspetta in «Hybrx propone». */
        PAIN_PROPOSAL,
        /** I DOMS del check-up su una seduta di oggi o di domani: la proposta aspetta in «Hybrx propone». */
        DOMS_PROPOSAL,
        /** Un test fatto senza il risultato. */
        TEST_RESULT,
        /** Una notte corta o dormita male. */
        SHORT_NIGHT,
        /** Il mattino di un giorno con una seduta: il cibo che la sostiene. */
        FUEL_FOR_TODAY,
        /** Le 13 passate senza un pasto registrato, per chi i pasti li registra. */
        NO_MEAL_YET,
        /**
         * L'annuncio di Luca (05/11, «Manda un messaggio in chat a tutti gli utenti, così triggeriamo e testiamo pallino»): da
         * oggi il coach scrive in chat. Una volta per atleta, agli account che c'erano, fino a {@link #ANNOUNCED_UNTIL}.
         */
        ANNOUNCEMENT
    }

    /** Dal mattino: il promemoria del cibo non parte di notte (Luca: «Al mattino gli ricorda: oggi hai previsto una seduta»). */
    static final LocalTime MORNING = LocalTime.of(5, 0);

    /** Il pasto da registrare (Luca: «se entro le 13 utente non ha registrato nessun pasto ricordargli di farlo»). */
    static final LocalTime MEAL_BY = LocalTime.of(13, 0);

    /** Dopo le nove di sera il promemoria del pasto non serve più: la giornata è finita. */
    static final LocalTime MEAL_UNTIL = LocalTime.of(21, 0);

    /** Una notte corta: sotto le sei ore, la soglia che la condizione dell'anello conta per dieci punti ({@link Condition}). */
    static final int SHORT_NIGHT_MINUTES = 6 * 60;

    /** Dormito male: la qualità del sonno del check-up a 2 su 5 o meno, come la conta la condizione. */
    static final int POOR_SLEEP = 2;

    /**
     * Chi registra i pasti: almeno uno nei sette giorni prima. Chi non li registra mai non riceve ogni giorno un promemoria
     * di una cosa che non fa: la condizione, per lo stesso motivo, non punisce un diario vuoto.
     */
    static final int MEAL_HABIT_DAYS = 7;

    /** Per quanti giorni si tiene il segno di un motivo già scritto (V206). */
    static final int KEEP_FOR_DAYS = 30;

    /** Il soggetto dell'annuncio: uno solo per atleta, non per giorno. */
    static final String ANNOUNCEMENT_SUBJECT = "2026-11-05:chat";
    /** L'annuncio va agli account nati prima di questo istante, la mezzanotte dopo il rilascio a Roma. */
    static final Instant ANNOUNCED_TO_BEFORE = Instant.parse("2026-11-05T23:00:00Z");
    /**
     * L'ultimo giorno in cui l'annuncio si scrive, per chi apre l'app tardi. Meno di {@link #KEEP_FOR_DAYS} giorni dopo il
     * rilascio, e non è un caso: il segno che l'annuncio è stato scritto se ne va con la pulizia dopo trenta giorni, e una
     * regola ancora accesa lo riscriverebbe.
     */
    static final LocalDate ANNOUNCED_UNTIL = LocalDate.of(2026, 11, 30);

    /** Un messaggio da scrivere: il motivo, il soggetto, la chiave della frase con i suoi argomenti, i bottoni sotto. */
    public record Nudge(Kind kind, String subject, String key, List<Object> args, List<AppSection> links) {
    }

    /**
     * Quello che serve alle regole, già letto.
     *
     * @param painLine     la riga della home sulle sedute nuove di un dolore, o null; con la zona in {@code painSubject}
     * @param domsLine     la riga della home sui DOMS, o null
     * @param tests        i test finiti senza un risultato
     * @param nightMinutes la notte appena passata dal telefono, o null
     * @param sleepQuality la qualità del sonno del check-up di oggi, o null
     * @param today        i titoli delle sedute ancora da fare oggi
     * @param tomorrow     i titoli delle sedute di domani
     * @param mealsToday   i pasti registrati nel giorno del cibo di oggi
     * @param logsMeals    se nei sette giorni prima ha registrato un pasto
     * @param announce     se l'annuncio va scritto a questo atleta ({@link #announces})
     * @param name         il nome dell'account, come lo saluta la Home, o null
     */
    public record Facts(AthleteNow now, String painLine, String painSubject, String domsLine, List<ResultPrompt> tests,
            Integer nightMinutes, Integer sleepQuality, List<String> today, List<String> tomorrow, long mealsToday,
            boolean logsMeals, boolean announce, String name) {
    }

    private final CoachNudgeRepository claims;
    private final ChatService chat;
    private final AthleteClock clock;
    private final PainFollowUp pains;
    private final RacesWaitingForAResult results;
    private final HealthSleepService sleep;
    private final DailyCheckInService checkIns;
    private final NutritionEntryRepository meals;
    private final PlannedSessionRepository sessions;
    private final MessageSource messages;
    private final UserAccountRepository accounts;

    public CoachNudges(CoachNudgeRepository claims, ChatService chat, AthleteClock clock, PainFollowUp pains,
            RacesWaitingForAResult results, HealthSleepService sleep, DailyCheckInService checkIns,
            NutritionEntryRepository meals, PlannedSessionRepository sessions, MessageSource messages,
            UserAccountRepository accounts) {
        this.accounts = accounts;
        this.claims = claims;
        this.chat = chat;
        this.clock = clock;
        this.pains = pains;
        this.results = results;
        this.sleep = sleep;
        this.checkIns = checkIns;
        this.meals = meals;
        this.sessions = sessions;
        this.messages = messages;
    }

    /**
     * I messaggi dovuti adesso, dai fatti: le regole una per riga, in quest'ordine - prima quello che aspetta una risposta
     * (una proposta, un risultato), poi la giornata.
     */
    static List<Nudge> due(Facts facts) {
        List<Nudge> due = new ArrayList<>();
        LocalDate today = facts.now().today();
        LocalTime time = facts.now().time();
        String day = today.toString();
        // Prima di tutto l'annuncio, che dice perché da oggi arrivano gli altri.
        if (facts.announce()) {
            String name = facts.name() == null ? "" : facts.name().strip();
            due.add(name.isEmpty()
                    ? new Nudge(Kind.ANNOUNCEMENT, ANNOUNCEMENT_SUBJECT, "nudge.announcement.noName", List.of(), List.of())
                    : new Nudge(Kind.ANNOUNCEMENT, ANNOUNCEMENT_SUBJECT, "nudge.announcement", List.of(name), List.of()));
        }
        if (facts.painLine() != null) {
            due.add(new Nudge(Kind.PAIN_PROPOSAL, day + ":" + facts.painSubject(), "nudge.pain",
                    List.of(facts.painLine()), List.of(AppSection.PROPOSALS)));
        }
        if (facts.domsLine() != null) {
            due.add(new Nudge(Kind.DOMS_PROPOSAL, day, "nudge.doms", List.of(facts.domsLine()),
                    List.of(AppSection.PROPOSALS)));
        }
        for (ResultPrompt test : facts.tests()) {
            if (test.isTest()) {
                due.add(new Nudge(Kind.TEST_RESULT, test.eventId().toString(), "nudge.testResult",
                        List.of(test.title()), List.of(AppSection.RESULTS)));
            }
        }
        boolean shortNight = facts.nightMinutes() != null && facts.nightMinutes() > 0
                && facts.nightMinutes() < SHORT_NIGHT_MINUTES;
        boolean poorNight = facts.sleepQuality() != null && facts.sleepQuality() <= POOR_SLEEP;
        if (shortNight || poorNight) {
            String how = shortNight ? "short" : "poor";
            List<Object> args = shortNight ? List.of(facts.nightMinutes() / 60, facts.nightMinutes() % 60)
                    : List.of(0, 0);
            if (!facts.tomorrow().isEmpty()) {
                List<Object> withTomorrow = new ArrayList<>(args);
                withTomorrow.add(String.join(", ", facts.tomorrow()));
                due.add(new Nudge(Kind.SHORT_NIGHT, day, "nudge.night." + how + ".tomorrow", withTomorrow, List.of()));
            } else {
                due.add(new Nudge(Kind.SHORT_NIGHT, day, "nudge.night." + how, args, List.of()));
            }
        }
        if (!facts.today().isEmpty() && !time.isBefore(MORNING)) {
            due.add(new Nudge(Kind.FUEL_FOR_TODAY, day, "nudge.fuel", List.of(String.join(", ", facts.today())),
                    List.of(AppSection.DIET)));
        }
        if (facts.logsMeals() && facts.mealsToday() == 0 && !time.isBefore(MEAL_BY) && time.isBefore(MEAL_UNTIL)) {
            due.add(new Nudge(Kind.NO_MEAL_YET, day, "nudge.noMeal", List.of(), List.of(AppSection.MEAL_LOG)));
        }
        return due;
    }

    /**
     * Scrive in chat i messaggi dovuti adesso che nessuno ha ancora scritto. Una lettura per fonte, nessuna chiamata al
     * modello.
     *
     * @return quanti ne ha scritti
     */
    @Transactional
    public int catchUp(UUID userId, Locale locale) {
        if (userId == null) {
            return 0;
        }
        int written = 0;
        for (Nudge nudge : due(factsOf(userId, locale))) {
            if (claims.claim(userId, nudge.kind().name(), nudge.subject())) {
                chat.fromTheCoach(userId, messages.getMessage(nudge.key(), nudge.args().toArray(), nudge.key(), locale),
                        nudge.links());
                written++;
            }
        }
        return written;
    }

    /**
     * La stessa, in sottofondo: la home non aspetta i messaggi della chat. Un errore qui non tocca la pagina, e si dice nel
     * registro senza niente dell'atleta.
     */
    @Async
    @Transactional
    public void catchUpLater(UUID userId, Locale locale) {
        try {
            catchUp(userId, locale);
        } catch (RuntimeException failed) {
            log.warn("Coach nudges not written: {}", failed.getClass().getSimpleName());
        }
    }

    /** Se l'annuncio va a un account nato in {@code createdAt}, oggi. */
    static boolean announces(Instant createdAt, LocalDate today) {
        return createdAt != null && createdAt.isBefore(ANNOUNCED_TO_BEFORE) && !today.isAfter(ANNOUNCED_UNTIL);
    }

    /** I fatti di adesso, una lettura per fonte. */
    private Facts factsOf(UUID userId, Locale locale) {
        AthleteNow now = clock.now(userId);
        LocalDate today = now.today();
        var painAdded = pains.addedFor(userId, pains.open(userId), now, locale).orElse(null);
        String doms = pains.domsLine(userId, now, locale).orElse(null);
        List<ResultPrompt> waiting = results.waitingFor(userId, now);
        Integer night = sleep.nightForTheCondition(userId, today).orElse(null);
        Integer quality = checkIns.today(userId).map(DailyCheckInView::sleepQuality).orElse(null);
        List<PlannedSession> planned = sessions.between(userId, today, today.plusDays(1));
        LocalDate eating = clock.dayOfEating(now.zone());
        long mealsToday = meals.countByUserIdAndLoggedOn(userId, eating);
        boolean logs = mealsToday > 0 || !meals.findByUserIdAndLoggedOnBetweenOrderByLoggedOnDesc(userId,
                eating.minusDays(MEAL_HABIT_DAYS), eating.minusDays(1)).isEmpty();
        var account = accounts.findById(userId).orElse(null);
        boolean announce = account != null && announces(account.getCreatedAt(), today);
        return new Facts(now, painAdded == null ? null : painAdded.line(),
                painAdded == null ? null : painAdded.area().name() + ":" + painAdded.side().name(), doms, waiting,
                night, quality, titles(planned, today, locale), titles(planned, today.plusDays(1), locale), mealsToday,
                logs, announce, announce ? account.getDisplayName() : null);
    }

    /** I titoli delle sedute da fare di un giorno, come li dice la riga del piano: la nota fino al primo « · ». */
    private List<String> titles(List<PlannedSession> planned, LocalDate day, Locale locale) {
        return planned.stream()
                .filter(one -> day.equals(one.getPlannedOn()) && one.getStatus() == PlannedStatus.PLANNED)
                .map(one -> titleOf(one, locale)).distinct().toList();
    }

    private String titleOf(PlannedSession one, Locale locale) {
        String note = one.getNote() == null ? "" : one.getNote().strip();
        int cut = note.indexOf(" · ");
        String title = cut > 0 ? note.substring(0, cut) : note;
        if (!title.isBlank() && title.length() <= 60) {
            return title;
        }
        String sport = one.getSport() == null ? "training" : one.getSport().name().toLowerCase(Locale.ROOT);
        return messages.getMessage("sport." + sport, null, sport, locale);
    }

    /** Toglie i segni più vecchi di {@link #KEEP_FOR_DAYS} giorni, a fette, di notte. */
    @Scheduled(cron = "${app.coach-nudges.purge-cron:0 35 3 * * *}", zone = "Europe/Rome")
    public void purgeOld() {
        Instant before = Instant.now().minus(KEEP_FOR_DAYS, ChronoUnit.DAYS);
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> claims.deleteOlderThan(before, limit));
        if (outcome.removed() > 0) {
            log.info("Purged {} coach nudges older than {} days", outcome.removed(), KEEP_FOR_DAYS);
        }
    }
}
