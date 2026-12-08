package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteNow;
import app.myono.dto.DailyCheckInView;
import app.myono.dto.DayPlan;
import app.myono.dto.ResultPrompt;
import app.myono.model.AppSection;
import app.myono.model.AthleteInjury;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.NutritionEntryRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.util.SlicedPurge;

/**
 * <b>I messaggi che il coach scrive in chat da solo, con le parole di Java</b> (05/11, Luca: <i>«Implementa subito i
 * messaggi in chat. [...] L'importante è che siano messaggi sempre gestiti da Java, quindi che non costano calcolo. E poi,
 * se l'utente risponde con un testo a quei messaggi, allora lì deve subentrare il modello che risponde nel merito, con
 * logica»</i>). Nati dalla carta «Myono propone» della home che consigliava di alleggerire per un dolore: <i>«una buona
 * occasione per far mandare [...] un messaggio in chat all'utente che glielo ricordi, glielo faccia notare e ce lo
 * rimandi»</i>. Le notifiche del telefono verranno dopo, sugli stessi motivi.
 *
 * <p><b>Ogni motivo parla una volta</b>: per il suo soggetto - il giorno, la zona del dolore, il test - lo prende
 * {@link CoachNudgeRepository#claim} (V206), e solo chi lo prende scrive. Le frasi sono chiavi {@code nudge.*}, nella lingua
 * dell'atleta, e non dicono soglie (la regola di {@code SecureCoachPrompt.HOW_MYONO_DECIDES}): dicono cosa e perché.
 *
 * <p><b>Quando.</b> All'apertura della home e della chat, prima di disegnarle ({@link #catchUp}): senza le notifiche del
 * telefono un messaggio esiste per essere letto quando l'atleta apre l'app, e un giro per atleta all'apertura non cammina
 * sulla lista di tutti. Prima di disegnare, e non in sottofondo, perché la home accenda il pallino del fumetto per quello che
 * ha appena scritto (06/11, Davide: «non è apparso il pallino delle notifiche»): in sottofondo si accendeva alla pagina dopo,
 * e se la pagina dopo era la chat non si vedeva mai. La home fa il giro al più una volta ogni {@link #HOME_EVERY} per atleta
 * ({@link #homeMayCatchUp}). Le regole stanno in {@link #due}, che non legge niente. <b>E dall'08/12 anche con l'app
 * chiusa</b>, per chi ha un telefono con le notifiche: lo stesso giro lo fa {@link CoachNudgeRound} ogni dieci minuti, dalle
 * 8 alle 22 dell'atleta. Con le notifiche, un messaggio scritto solo all'apertura era una notifica che partiva quando l'app si
 * apriva, cioè mai prima (Luca: «non arrivano notifiche finché non apro l'app»).
 */
@Service
public class CoachNudges {

    private static final Logger log = LoggerFactory.getLogger(CoachNudges.class);

    /** I motivi, come li tiene la colonna {@code coach_nudges.kind}. */
    public enum Kind {
        /** Sedute nuove che caricano un dolore: la proposta di alleggerirle aspetta in «Myono propone». */
        PAIN_PROPOSAL,
        /** I DOMS del check-up su una seduta di oggi o di domani: la proposta aspetta in «Myono propone». */
        DOMS_PROPOSAL,
        /** Un test fatto, con l'allenamento della sua disciplina, senza il risultato. */
        TEST_RESULT,
        /** Una notte corta o dormita male. */
        SHORT_NIGHT,
        /** Il mattino di un giorno con una seduta: il cibo che la sostiene. */
        FUEL_FOR_TODAY,
        /** Le 13 passate senza un pasto registrato, per chi i pasti li registra. */
        NO_MEAL_YET,
        /**
         * L'annuncio (05/11, Davide: «Manda un messaggio in chat a tutti gli utenti, così triggeriamo e testiamo pallino»): da
         * oggi il coach scrive in chat. Una volta per atleta, agli account che c'erano, fino a {@link #ANNOUNCED_UNTIL}; e di
         * nuovo, una volta, agli account che vedono il contesto, fino a {@link #ANNOUNCED_AGAIN_UNTIL}.
         */
        ANNOUNCEMENT,
        /**
         * Un test passato senza l'allenamento della sua disciplina (06/11, Davide: «i test vanno trattati come allenamenti, se
         * non entra nessun allenamento di stessa disciplina deve contare come non fatto e chiedere perché e imparare dalle sue
         * risposte»): non «Hai fatto», ma perché è saltato. La risposta va al modello come ogni altra, e la lettura delle note
         * la impara.
         */
        TEST_MISSED,
        /**
         * Un allenamento delle ultime 48 ore senza lo sforzo (07/11, Luca: «Le richieste oltre alla home devono anche mandare
         * notifiche in chat»): «Quanto hai spinto?», con il collegamento alla barra della Home ({@link EffortAsk}). Una volta
         * per allenamento.
         */
        EFFORT,
        /**
         * «Pesati oggi» della Home, anche in chat (08/11, Luca: «tutti i messaggi che appaiono in home devono allo stesso tempo
         * inviare un messaggio e una notifica in chat»): un giorno scelto per il peso, senza la pesata. Una volta al giorno.
         */
        WEIGH_TODAY,
        /**
         * «Sistema la settimana» della Home, anche in chat (08/11): la domenica la settimana dopo, il lunedì questa, finché non
         * è sistemata in «Riorganizza la settimana», e solo con le sedute di un piano (13/11: fino ad allora anche la carta degli
         * orari, senza un piano). Una volta per settimana.
         */
        WEEK_SETUP,
        /**
         * Il giorno di una seduta, di un test o di una gara (08/11, Luca: «ogni giorno in cui è prevista una seduta di
         * allenamento, di test o di gara, il coach ti manda una notifica in chat, solo in chat, senza messaggio in dashboard»):
         * «Ciao Luca, oggi hai in programma … Mi raccomando, dacci dentro!», con «Vai al tuo programma» che porta alle carte di
         * «In programma» della Home. Una volta al giorno, dal mattino.
         */
        TODAY_PLAN,
        /**
         * L'apertura della giornata, alle 8 (09/11). Dal 01/12 la scrive Java, con le frasi di questa classe
         * ({@link #goodMorning}), e la manda il giro di {@link DayBookends}, che c'è anche con l'app chiusa; fino ad allora la
         * scriveva il modello. Sotto questo motivo stanno anche le sedute tenute con «No» ({@code SessionVerdicts}).
         *
         * <p>I motivi {@code CHECKUP_REPLY} e {@code SLEEP_REPLY} (la risposta del modello al check-up e il messaggio sul sonno
         * arrivato dopo il buongiorno) sono andati via il 01/12 con i loro messaggi (DECISIONI 2026-12-01 (14)): nessuno legge
         * questa colonna come enum, le loro righe se ne vanno con la pulizia dei trenta giorni ({@link #purgeOld}), e il
         * {@code CHECK} della colonna li tiene finché ci sono (V269).
         */
        DAY_OPEN,
        /** La chiusura della giornata, alle 20, scritta dal modello ({@link DayBookends}). */
        DAY_CLOSE,
        /**
         * Un allenamento rimasto aperto dopo la mezzanotte (15/11, Luca: «si deve mandare un messaggio anche in chat dicendo:
         * hai ancora questo allenamento aperto, se passata la mezzanotte. E col comando che rimanda a quell'allenamento
         * aperto, così l'utente può chiuderlo e modificarlo e inserire i dati giusti»): la palestra aperta, o la
         * registrazione dal vivo che il telefono ha detto di avere ({@code open_live_recordings}, V234). Una volta per
         * allenamento.
         */
        OPEN_WORKOUT,
        /**
         * «Com'è adesso?» su un dolore o un infortunio aperto (16/11, la strada (c) di Luca): la carta con i tre bottoni,
         * quando un dolore non ha un numero nuovo da {@link #PAIN_QUIET_DAYS} giorni o un infortunio è aperto da una
         * finestra del suo tipo ({@link AthleteInjury#checkEvery}, {@link #INJURY_QUIET_DAYS} finché non è letta). La domanda la scrive Java ({@link CoachOperations#proposePainCheck}); una volta per
         * dolore o infortunio per finestra, e al più una carta al giorno ({@link #painCheckDue}).
         */
        PAIN_CHECK,
        /**
         * «Va bene» sulla carta «Attenzione alle gambe» della Home e «Ho capito» sull'elenco «Cosa ti consiglio di cambiare» della
         * scheda (20/11): una risposta data, che chiude la carta e non torna. Non scrive niente in chat: è solo il segno, un
         * soggetto per carta (V240).
         */
        CHANGES_SEEN,
        /**
         * Un allenamento finito, cinque minuti dopo che è entrato in Myono (01/12, Davide: <i>«deve arrivare una notifica in chat
         * con scritto tipo Strava [...] complimenti per il tuo allenamento, oppure bravo Davide, seduta conclusa [...] deve
         * dirgli anche il numero di allenamento della settimana»</i>): lo scrive {@link WorkoutCheers}, con le frasi
         * {@code nudge.workoutDone.*}. Una volta per allenamento: il soggetto è l'id della riga dell'attività.
         */
        WORKOUT_DONE
    }

    /**
     * Un allenamento ancora aperto, per {@link Kind#OPEN_WORKOUT}.
     *
     * @param subject   quello che lo dice una volta sola: l'id della seduta di palestra, o la chiave della registrazione
     * @param name      come si chiama: il nome della scheda, lo sport scritto dall'atleta, o lo sport
     * @param startedOn il giorno in cui e' cominciato, per l'atleta
     * @param live      se e' una registrazione dal vivo, sul telefono, e non una seduta di palestra
     */
    public record OpenWorkout(String subject, String name, LocalDate startedOn, boolean live) {
    }

    /**
     * I messaggi del mattino che l'apertura della giornata dice già (09/11): con l'apertura scritta, non arrivano anche loro.
     * Senza apertura (il Gratuito, l'atleta non è fra gli attivi, dopo mezzogiorno) arrivano come prima. Dal 01/12 il
     * buongiorno è di Java ({@link #morning}) e dice il programma di oggi e il cibo che lo sostiene, non la notte corta né la
     * pesata: quei due arrivano da soli anche con il buongiorno, perché prima li diceva il modello e adesso nessuno.
     */
    static final Set<Kind> SAID_BY_THE_OPENING = EnumSet.of(Kind.TODAY_PLAN, Kind.FUEL_FOR_TODAY);

    /**
     * Le carte della Home che chiedono qualcosa, con le stesse condizioni della Home (08/11): la chat scrive quello che la Home
     * mostra, letto dagli stessi metodi, così non possono separarsi.
     *
     * @param weighToday      «Pesati oggi» ({@code WeightLogService.reminderDue})
     * @param weekToSet       il lunedì della settimana da impostare ({@code WeekAvailabilityService.toAskOnTheHome}), o null
     * @param weekToSetIsNext se è la settimana dopo (la domenica) e non questa (il lunedì)
     * @param weekSessions    le sedute del piano in quella settimana ({@code AdaptedWeekService.plannedOf}); zero senza un piano
     * @param weekKey         quante di quelle sono chiave
     * @param plannedToday    quello che oggi è in programma, già detto a parole nella lingua dell'atleta («la gara Milano
     *                        Marathon e un allenamento di palestra»: la gara con il suo nome, il test della sua disciplina, un
     *                        allenamento per disciplina), o null senza niente
     */
    public record Home(boolean weighToday, LocalDate weekToSet, boolean weekToSetIsNext, int weekSessions, int weekKey,
            String plannedToday, String fuelTail) {

        /** Senza quello che è in programma oggi: come fino al 08/11. */
        public Home(boolean weighToday, LocalDate weekToSet, boolean weekToSetIsNext, int weekSessions, int weekKey) {
            this(weighToday, weekToSet, weekToSetIsNext, weekSessions, weekKey, null, null);
        }

        /** Con quello che è in programma oggi, senza le cifre dell'obiettivo. */
        public Home(boolean weighToday, LocalDate weekToSet, boolean weekToSetIsNext, int weekSessions, int weekKey,
                String plannedToday) {
            this(weighToday, weekToSet, weekToSetIsNext, weekSessions, weekKey, plannedToday, null);
        }

        /** Nessuna carta: la Home non chiede niente. */
        public static final Home NONE = new Home(false, null, false, 0, 0);

        /** Le stesse carte, con quello che è in programma oggi. */
        public Home planning(String today) {
            return new Home(weighToday, weekToSet, weekToSetIsNext, weekSessions, weekKey, today, fuelTail);
        }

        /**
         * Le stesse carte, con le cifre dell'obiettivo di oggi per il messaggio del giorno (20/11, Luca: «dai le cifre vere ai
         * messaggi Java»): la coda di frase già scritta («: il tuo obiettivo di oggi è 2.600 kcal, …»), o nulla.
         */
        public Home withFuel(String tail) {
            return new Home(weighToday, weekToSet, weekToSetIsNext, weekSessions, weekKey, plannedToday, tail);
        }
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

    /**
     * Per quanti giorni si tiene il segno di un motivo già scritto (V206). La finestra più lunga di «com'è adesso?» non lo
     * supera ({@link InjuryCadenceReader#MOST_DAYS}): il segno andato via a metà finestra faceva tornare la carta.
     */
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

    /**
     * L'annuncio di nuovo (06/11, Davide: «rimanda messaggio solo a me per permettermi di testare il pallino», e poi «rimanda a
     * entrambi va bene»): agli admin ({@code ADMIN_ACCOUNTS}), che in produzione sono Davide e Luca, letti da
     * {@link ChatTurnContexts#shownTo}. Il nome di nessuno nel codice.
     */
    static final String ANNOUNCED_AGAIN_SUBJECT = "2026-11-06:prova";
    /** Fin quando l'annuncio di nuovo si scrive: il tempo di provarlo. */
    static final LocalDate ANNOUNCED_AGAIN_UNTIL = LocalDate.of(2026, 11, 8);

    /**
     * Un messaggio di prova del pallino, agli stessi account e fino allo stesso giorno (06/11, Davide con la v17.10: «ancora
     * non vedo pallini»): l'annuncio di nuovo era arrivato con la versione di prima, e la chat preparata in sottofondo l'aveva
     * segnato visto, così il pallino aveva di nuovo niente da dire. Una frase sua, non un terzo annuncio.
     */
    static final String DOT_TEST_SUBJECT = "2026-11-06:prova-pallino";

    /**
     * Ogni quanto la home fa il giro: ogni apertura rileggerebbe i fatti, una decina di query, e i motivi cambiano con le ore,
     * non con i minuti. La chat lo fa sempre.
     */
    static final java.time.Duration HOME_EVERY = java.time.Duration.ofMinutes(10);

    /**
     * Un messaggio da scrivere: il motivo, il soggetto, la chiave della frase con i suoi argomenti, i bottoni sotto, e il test
     * di cui il bottone «Scrivi il risultato» apre il foglio (06/11), o null.
     */
    public record Nudge(Kind kind, String subject, String key, List<Object> args, List<AppSection> links, UUID result) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Nudge {
            args = args == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(args));
            links = links == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(links));
        }

        /** Senza un test sotto. */
        public Nudge(Kind kind, String subject, String key, List<Object> args, List<AppSection> links) {
            this(kind, subject, key, args, links, null);
        }
    }

    /**
     * Quello che serve alle regole, già letto.
     *
     * @param painLine     la riga della home sulle sedute nuove di un dolore, o null; con la zona in {@code painSubject}
     * @param domsLine     la riga della home sui DOMS, o null
     * @param tests        i test finiti con il loro allenamento e senza un risultato
     * @param nightMinutes la notte appena passata dal telefono, o null
     * @param sleepQuality la qualità del sonno del check-up di oggi, o null
     * @param today        i titoli delle sedute ancora da fare oggi
     * @param tomorrow     i titoli delle sedute di domani
     * @param mealsToday   i pasti registrati nel giorno del cibo di oggi
     * @param logsMeals    se nei sette giorni prima ha registrato un pasto
     * @param announcements i soggetti degli annunci da scrivere a questo atleta ({@link #announces},
     *                     {@link #announcesAgain})
     * @param name         il nome dell'account, come lo saluta la Home, o null
     * @param missedTests  i test senza l'attività della loro disciplina: dei giorni passati, e dalla sera di oggi
     * @param liftsRead    per test di forza, le alzate lette dalle sedute del suo giorno, in una riga (07/11): il messaggio le
     *                     dice e chiede di confermarle, invece di chiedere di scriverle
     * @param effort       l'ultimo allenamento delle 48 ore senza lo sforzo, o null (07/11)
     */
    public record Facts(AthleteNow now, String painLine, String painSubject, String domsLine, List<ResultPrompt> tests,
            Integer nightMinutes, Integer sleepQuality, List<String> today, List<String> tomorrow, long mealsToday,
            boolean logsMeals, List<String> announcements, String name, List<ResultPrompt> missedTests,
            Map<UUID, String> liftsRead, EffortAsk.Card effort, Home home, List<ResultPrompt> calledOff,
            List<OpenWorkout> openWorkouts) {

        public Facts {
            openWorkouts = openWorkouts == null ? List.of() : List.copyOf(openWorkouts);
            liftsRead = liftsRead == null ? Map.of() : Map.copyOf(liftsRead);
            home = home == null ? Home.NONE : home;
            calledOff = calledOff == null ? List.of() : List.copyOf(calledOff);
            announcements = announcements == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(announcements));
            missedTests = missedTests == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(missedTests));
            tests = tests == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(tests));
            today = today == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(today));
            tomorrow = tomorrow == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(tomorrow));
        }

        /** Senza test annullati (le prove di prima del 10/11). */
        public Facts(AthleteNow now, String painLine, String painSubject, String domsLine, List<ResultPrompt> tests,
                Integer nightMinutes, Integer sleepQuality, List<String> today, List<String> tomorrow, long mealsToday,
                boolean logsMeals, List<String> announcements, String name, List<ResultPrompt> missedTests,
                Map<UUID, String> liftsRead, EffortAsk.Card effort, Home home) {
            this(now, painLine, painSubject, domsLine, tests, nightMinutes, sleepQuality, today, tomorrow, mealsToday,
                    logsMeals, announcements, name, missedTests, liftsRead, effort, home, List.of(), List.of());
        }

        /** Gli stessi fatti, con gli allenamenti rimasti aperti (15/11). */
        public Facts withOpenWorkouts(List<OpenWorkout> open) {
            return new Facts(now, painLine, painSubject, domsLine, tests, nightMinutes, sleepQuality, today, tomorrow,
                    mealsToday, logsMeals, announcements, name, missedTests, liftsRead, effort, home, calledOff, open);
        }

        /** Gli stessi fatti, con i test annullati con la loro seduta e senza un motivo (10/11). */
        public Facts withCalledOff(List<ResultPrompt> tests) {
            return new Facts(now, painLine, painSubject, domsLine, this.tests, nightMinutes, sleepQuality, today, tomorrow,
                    mealsToday, logsMeals, announcements, name, missedTests, liftsRead, effort, home, tests,
                    openWorkouts);
        }

        /** Senza le carte della Home (le prove che non le guardano). */
        public Facts(AthleteNow now, String painLine, String painSubject, String domsLine, List<ResultPrompt> tests,
                Integer nightMinutes, Integer sleepQuality, List<String> today, List<String> tomorrow, long mealsToday,
                boolean logsMeals, List<String> announcements, String name, List<ResultPrompt> missedTests,
                Map<UUID, String> liftsRead, EffortAsk.Card effort) {
            this(now, painLine, painSubject, domsLine, tests, nightMinutes, sleepQuality, today, tomorrow, mealsToday,
                    logsMeals, announcements, name, missedTests, liftsRead, effort, Home.NONE);
        }

        /** Gli stessi fatti, con le carte della Home. */
        public Facts withHome(Home cards) {
            return new Facts(now, painLine, painSubject, domsLine, tests, nightMinutes, sleepQuality, today, tomorrow,
                    mealsToday, logsMeals, announcements, name, missedTests, liftsRead, effort, cards, calledOff,
                    openWorkouts);
        }

        /** Senza alzate lette. */
        public Facts(AthleteNow now, String painLine, String painSubject, String domsLine, List<ResultPrompt> tests,
                Integer nightMinutes, Integer sleepQuality, List<String> today, List<String> tomorrow, long mealsToday,
                boolean logsMeals, List<String> announcements, String name, List<ResultPrompt> missedTests) {
            this(now, painLine, painSubject, domsLine, tests, nightMinutes, sleepQuality, today, tomorrow, mealsToday,
                    logsMeals, announcements, name, missedTests, Map.of(), null);
        }

        /** Senza un allenamento che aspetta lo sforzo. */
        public Facts(AthleteNow now, String painLine, String painSubject, String domsLine, List<ResultPrompt> tests,
                Integer nightMinutes, Integer sleepQuality, List<String> today, List<String> tomorrow, long mealsToday,
                boolean logsMeals, List<String> announcements, String name, List<ResultPrompt> missedTests,
                Map<UUID, String> liftsRead) {
            this(now, painLine, painSubject, domsLine, tests, nightMinutes, sleepQuality, today, tomorrow, mealsToday,
                    logsMeals, announcements, name, missedTests, liftsRead, null);
        }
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
    private final ChatTurnContexts contexts;
    /** Le alzate del test di forza lette dalle sedute del giorno (07/11): un provider, perché il messaggio viene dopo la chat. */
    private final org.springframework.beans.factory.ObjectProvider<StrengthTestCard> strengthTest;
    /** L'allenamento che aspetta «Quanto hai spinto?» (07/11), o null nelle prove che costruiscono la classe a mano. */
    private final EffortAsk efforts;
    /** Gli atleti per cui la home ha fatto il giro negli ultimi {@link #HOME_EVERY}: un tetto e una scadenza, come ogni cache. */
    private final com.github.benmanes.caffeine.cache.Cache<UUID, Boolean> homeCaughtUp =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(HOME_EVERY).build();

    public CoachNudges(CoachNudgeRepository claims, ChatService chat, AthleteClock clock, PainFollowUp pains,
            RacesWaitingForAResult results, HealthSleepService sleep, DailyCheckInService checkIns,
            NutritionEntryRepository meals, PlannedSessionRepository sessions, MessageSource messages,
            UserAccountRepository accounts, ChatTurnContexts contexts) {
        this(claims, chat, clock, pains, results, sleep, checkIns, meals, sessions, messages, accounts, contexts, null);
    }

    public CoachNudges(CoachNudgeRepository claims, ChatService chat, AthleteClock clock, PainFollowUp pains,
            RacesWaitingForAResult results, HealthSleepService sleep, DailyCheckInService checkIns,
            NutritionEntryRepository meals, PlannedSessionRepository sessions, MessageSource messages,
            UserAccountRepository accounts, ChatTurnContexts contexts,
            org.springframework.beans.factory.ObjectProvider<StrengthTestCard> strengthTest) {
        this(claims, chat, clock, pains, results, sleep, checkIns, meals, sessions, messages, accounts, contexts,
                strengthTest, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public CoachNudges(CoachNudgeRepository claims, ChatService chat, AthleteClock clock, PainFollowUp pains,
            RacesWaitingForAResult results, HealthSleepService sleep, DailyCheckInService checkIns,
            NutritionEntryRepository meals, PlannedSessionRepository sessions, MessageSource messages,
            UserAccountRepository accounts, ChatTurnContexts contexts,
            org.springframework.beans.factory.ObjectProvider<StrengthTestCard> strengthTest, EffortAsk efforts) {
        this.efforts = efforts;
        this.strengthTest = strengthTest;
        this.accounts = accounts;
        this.contexts = contexts;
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
        String name = facts.name() == null ? "" : facts.name().strip();
        for (String subject : facts.announcements()) {
            if (DOT_TEST_SUBJECT.equals(subject)) {
                due.add(new Nudge(Kind.ANNOUNCEMENT, subject, "nudge.dotTest", List.of(), List.of()));
                continue;
            }
            due.add(name.isEmpty()
                    ? new Nudge(Kind.ANNOUNCEMENT, subject, "nudge.announcement.noName", List.of(), List.of())
                    : new Nudge(Kind.ANNOUNCEMENT, subject, "nudge.announcement", List.of(name), List.of()));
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
                // Il foglio del risultato di quel test, non la pagina delle gare (06/11). Con le alzate lette dalle sedute del
                // giorno il coach le dice e chiede di confermarle (07/11, Luca: «Correzione 2 ok»): il foglio arriva già
                // riempito con quelle.
                String lifts = facts.liftsRead().get(test.eventId());
                due.add(lifts == null
                        ? new Nudge(Kind.TEST_RESULT, test.eventId().toString(), "nudge.testResult",
                                List.of(test.title()), List.of(), test.eventId())
                        : new Nudge(Kind.TEST_RESULT, test.eventId().toString(), "nudge.testResult.read",
                                List.of(test.title(), lifts), List.of(), test.eventId()));
            }
        }
        // Un test annullato con la sua seduta, e senza un motivo detto (10/11, Luca: «Test annullato coach sa e chiede perché
        // in chat nel caso»): il coach chiede come mai, una volta. Lo stesso motivo e lo stesso soggetto del test saltato,
        // così la sera non arriva anche quella domanda.
        java.util.Set<UUID> askedWhy = new java.util.HashSet<>();
        for (ResultPrompt test : facts.calledOff()) {
            boolean ofToday = today.equals(test.eventOn());
            askedWhy.add(test.eventId());
            due.add(new Nudge(Kind.TEST_MISSED, test.eventId().toString(),
                    ofToday ? "nudge.testCalledOff.today" : "nudge.testCalledOff",
                    ofToday ? List.of(test.title()) : List.of(test.title(), test.eventOn()), List.of()));
        }
        for (ResultPrompt test : facts.missedTests()) {
            if (askedWhy.contains(test.eventId())) {
                continue;
            }
            // Se l'ha fatto senza registrarlo, il risultato si scrive da qui (06/11, Davide: «Collegamento e inserimento
            // risultati test»).
            boolean ofToday = today.equals(test.eventOn());
            due.add(new Nudge(Kind.TEST_MISSED, test.eventId().toString(),
                    ofToday ? "nudge.testMissed.today" : "nudge.testMissed",
                    ofToday ? List.of(test.title()) : List.of(test.title(), test.eventOn()), List.of(), test.eventId()));
        }
        // Un allenamento cominciato un altro giorno e ancora aperto (15/11): passata la mezzanotte il coach lo dice, una
        // volta per allenamento, con il bottone che lo riapre. Uno di oggi no: e' quello che l'atleta sta facendo.
        for (OpenWorkout open : facts.openWorkouts()) {
            if (open.startedOn() != null && open.startedOn().isBefore(today)) {
                // Una frase sola per la palestra e per la registrazione (Luca, guardando i due messaggi: «Hai ancora
                // un'attività in corso. Clicca il collegamento per chiuderla»): cambia solo dove porta il bottone.
                due.add(new Nudge(Kind.OPEN_WORKOUT, open.subject(), "nudge.openWorkout",
                        List.of(open.name(), open.startedOn()),
                        List.of(open.live() ? AppSection.OPEN_LIVE : AppSection.OPEN_WORKOUT)));
            }
        }
        // Le richieste della Home anche in chat (08/11): «Pesati oggi», e la settimana da impostare con il suo collegamento.
        if (facts.home().weighToday()) {
            due.add(new Nudge(Kind.WEIGH_TODAY, day, "nudge.weighToday", List.of(), List.of(AppSection.WEIGH_IN)));
        }
        // La settimana da sistemare, solo con le sedute di un piano (13/11): senza, in «Riorganizza» non c'è niente da smistare,
        // e la carta degli orari che lo chiedeva lo stesso se n'è andata con la pagina.
        if (facts.home().weekToSet() != null && facts.home().weekSessions() > 0) {
            String which = facts.home().weekToSetIsNext() ? "next" : "this";
            due.add(new Nudge(Kind.WEEK_SETUP, facts.home().weekToSet().toString(), "nudge.weekSetup." + which,
                    List.of(facts.home().weekSessions(), facts.home().weekKey()), List.of(AppSection.HOURS)));
        }
        // Il giorno di una seduta, di un test o di una gara (08/11): solo in chat, una volta al giorno, dal mattino. Con una seduta
        // da sostenere (facts.today() non vuoto) è anche il messaggio del cibo: uno solo, con i due collegamenti (20/11, Davide,
        // sulla chat del mattino: «Oggi hai in programma Lungo» e «Oggi hai in programma Lungo. Ricordati di assumere i
        // macronutrienti» alla stessa ora erano la stessa cosa detta due volte, e «dacci dentro» non diceva niente).
        boolean planned = facts.home().plannedToday() != null && !time.isBefore(MORNING);
        if (planned) {
            boolean fuel = !facts.today().isEmpty();
            String key = name.isEmpty() ? (fuel ? "nudge.today.fuel.noName" : "nudge.today.noName")
                    : (fuel ? "nudge.today.fuel" : "nudge.today");
            String tail = facts.home().fuelTail() == null ? "" : facts.home().fuelTail();
            List<Object> args = new ArrayList<>();
            if (!name.isEmpty()) {
                args.add(name);
            }
            args.add(facts.home().plannedToday());
            if (fuel) {
                args.add(tail);
            }
            due.add(new Nudge(Kind.TODAY_PLAN, day, key, args,
                    fuel ? List.of(AppSection.TODAY, AppSection.DIET) : List.of(AppSection.TODAY)));
        }
        if (facts.effort() != null) {
            // «Quanto hai spinto?» anche in chat (07/11): il nome dell'allenamento e il giorno, e la barra sulla Home.
            due.add(new Nudge(Kind.EFFORT, facts.effort().activityId().toString(), "nudge.effort",
                    List.of(facts.effort().title(), facts.effort().when()), List.of(AppSection.EFFORT)));
        }
        boolean shortNight = facts.nightMinutes() != null && facts.nightMinutes() > 0
                && facts.nightMinutes() < SHORT_NIGHT_MINUTES;
        boolean poorNight = facts.sleepQuality() != null && facts.sleepQuality() <= POOR_SLEEP;
        // Di notte no (20/11): a mezzanotte e un quarto «oggi un sonnellino» e «stasera a letto presto» parlano di un giorno che
        // è appena cominciato. Dal mattino, quando lo si legge.
        if ((shortNight || poorNight) && !time.isBefore(MORNING)) {
            String how = shortNight ? "short" : "poor";
            List<Object> args = shortNight ? List.of(facts.nightMinutes() / 60, facts.nightMinutes() % 60)
                    : List.of(0, 0);
            if (!facts.tomorrow().isEmpty()) {
                List<Object> withTomorrow = new ArrayList<>(args);
                withTomorrow.add(String.join(", ", facts.tomorrow()));
                due.add(new Nudge(Kind.SHORT_NIGHT, day, "nudge.night." + how + ".tomorrow", withTomorrow, List.of()));
            } else {
                // La notte dormita male non ha numeri: senza argomenti, come la scrive il bundle (06/11, l'apostrofo doppio).
                due.add(new Nudge(Kind.SHORT_NIGHT, day, "nudge.night." + how, shortNight ? args : List.of(), List.of()));
            }
        }
        // Il cibo da solo, quando non c'è una carta «In programma» che lo porta con sé (sopra).
        if (!facts.today().isEmpty() && !time.isBefore(MORNING) && !planned) {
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
        AthleteNow now = clock.now(userId);
        boolean opened = claims.taken(userId, Kind.DAY_OPEN.name(), now.today().toString());
        // Il buongiorno sta per arrivare (20/11; di Java dal 01/12): i messaggi che dice anche lui aspettano, o arriverebbero
        // due volte la stessa cosa. Letto una volta per giro, e solo se c'è qualcosa da trattenere.
        Boolean opening = null;
        for (Nudge nudge : due(factsOf(userId, now, locale))) {
            if (opened && SAID_BY_THE_OPENING.contains(nudge.kind())) {
                continue;
            }
            if (!opened && SAID_BY_THE_OPENING.contains(nudge.kind())) {
                if (opening == null) {
                    opening = openingExpected(userId, now);
                }
                if (opening) {
                    continue;
                }
            }
            if (claims.claim(userId, nudge.kind().name(), nudge.subject())) {
                chat.fromTheCoach(userId, messages.getMessage(nudge.key(), wordsFor(nudge.args(), locale), nudge.key(),
                        locale), nudge.links(), nudge.result());
                written++;
            }
        }
        // I dolori che l'atleta non dice più (30/11): scendono o si chiudono prima di chiederli.
        written += letQuietPainsGo(userId, now);
        // Per ultima: la carta di «com'è adesso?» resta l'ultima parola del coach, con i suoi bottoni (16/11).
        written += askHowItIsNow(userId, now);
        return written;
    }

    /**
     * Se la home deve fare il giro adesso: al più una volta ogni {@link #HOME_EVERY} per atleta. Chi lo chiede lo segna.
     */
    public boolean homeMayCatchUp(UUID userId) {
        return userId != null && homeCaughtUp.asMap().putIfAbsent(userId, Boolean.TRUE) == null;
    }

    /**
     * I test senza l'attività della loro disciplina, di cui il coach chiede (06/11): quelli dei giorni passati ancora senza
     * risultato, e quelli di oggi che la sera ({@code tonight}) non hanno ancora la loro attività. Uno per test.
     */
    static List<ResultPrompt> missed(List<ResultPrompt> waiting, List<ResultPrompt> tonight, java.util.Set<UUID> run,
            LocalDate today) {
        java.util.Map<UUID, ResultPrompt> missing = new java.util.LinkedHashMap<>();
        waiting.stream().filter(one -> one.isTest() && !run.contains(one.eventId())
                && one.eventOn() != null && one.eventOn().isBefore(today)).forEach(one -> missing.put(one.eventId(), one));
        tonight.stream().filter(one -> !run.contains(one.eventId())).forEach(one -> missing.putIfAbsent(one.eventId(), one));
        return List.copyOf(missing.values());
    }

    /**
     * I test annullati con la loro seduta, di cui il coach chiede perché (10/11): quel giorno c'è una seduta della sua
     * disciplina (di qualunque, per un test senza), nessuna ancora da fare, e quelle saltate non dicono il motivo - né la
     * scelta né le parole. Con il motivo detto il coach lo sa già, e non chiede.
     */
    static List<ResultPrompt> calledOff(List<ResultPrompt> tests, List<PlannedSession> sessions) {
        List<ResultPrompt> off = new ArrayList<>();
        for (ResultPrompt test : tests) {
            if (test.eventOn() == null) {
                continue;
            }
            List<PlannedSession> ofTheDay = sessions.stream().filter(one -> test.eventOn().equals(one.getPlannedOn())).toList();
            boolean said = ofTheDay.stream().anyMatch(one -> one.getStatus() == PlannedStatus.SKIPPED
                    && (test.sport() == null || test.sport() == one.getSport())
                    && (one.getSkipReason() != null || (one.getSkipNote() != null && !one.getSkipNote().isBlank())));
            if (!said && isCalledOff(test.sport(), ofTheDay)) {
                off.add(test);
            }
        }
        return List.copyOf(off);
    }

    /** La regola di {@link DayPlan#calledOff}, sulle righe del calendario. */
    static boolean isCalledOff(SportType sport, List<PlannedSession> ofTheDay) {
        return DayPlan.calledOff(sport, ofTheDay, PlannedSession::getSport,
                one -> one.getStatus() == PlannedStatus.SKIPPED, one -> one.getStatus() == PlannedStatus.PLANNED);
    }

    /** Gli argomenti della frase: un giorno si dice con il giorno della settimana e del mese («mercoledì 4»). */
    private static Object[] wordsFor(List<Object> args, Locale locale) {
        return args.stream().map(arg -> arg instanceof LocalDate day
                ? java.time.format.DateTimeFormatter.ofPattern("EEEE d", locale).format(day) : arg).toArray();
    }

    /** Se l'annuncio di nuovo si scrive ancora, oggi. */
    static boolean announcesAgain(LocalDate today) {
        return !today.isAfter(ANNOUNCED_AGAIN_UNTIL);
    }

    /** Se l'annuncio va a un account nato in {@code createdAt}, oggi. */
    static boolean announces(Instant createdAt, LocalDate today) {
        return createdAt != null && createdAt.isBefore(ANNOUNCED_TO_BEFORE) && !today.isAfter(ANNOUNCED_UNTIL);
    }

    /** I fatti di adesso, una lettura per fonte. */
    private Facts factsOf(UUID userId, AthleteNow now, Locale locale) {
        LocalDate today = now.today();
        var painAdded = pains.addedFor(userId, pains.open(userId), now, locale).orElse(null);
        String doms = pains.domsLine(userId, now, locale).orElse(null);
        List<ResultPrompt> waiting = results.waitingFor(userId, now);
        // Un test vale come un allenamento: «Hai fatto» solo con l'allenamento della sua disciplina, e senza la sua attività
        // il coach chiede di registrarla o di riprogrammarlo (06/11, Davide: «oggi era previsto un test, registra o importa
        // l'attività se l'hai fatta e inserisci il risultato, se non l'hai fatta scrivimelo qua e la riprogrammiamo»): il giorno
        // stesso dalla sera (TrainingWeekPosition.EVENING_BEGINS: prima l'orologio può ancora arrivare), o un giorno dopo.
        List<ResultPrompt> tonight = now.time().getHour() >= TrainingWeekPosition.EVENING_BEGINS
                ? results.todaysTests(userId, now) : List.of();
        java.util.Set<UUID> run = waiting.stream().anyMatch(ResultPrompt::isTest) || !tonight.isEmpty()
                ? results.testsWithTheirWorkout(userId, now) : java.util.Set.of();
        List<ResultPrompt> asked = waiting.stream().filter(one -> !one.isTest() || run.contains(one.eventId())).toList();
        List<ResultPrompt> missed = missed(waiting, tonight, run, today);
        Integer night = sleep.nightForTheCondition(userId, today).orElse(null);
        Integer quality = checkIns.today(userId).map(DailyCheckInView::sleepQuality).orElse(null);
        List<PlannedSession> planned = sessions.between(userId, today, today.plusDays(1));
        LocalDate eating = clock.dayOfEating(now.zone());
        long mealsToday = meals.countByUserIdAndLoggedOn(userId, eating);
        boolean logs = mealsToday > 0 || !meals.findByUserIdAndLoggedOnBetweenOrderByLoggedOnDesc(userId,
                eating.minusDays(MEAL_HABIT_DAYS), eating.minusDays(1)).isEmpty();
        var account = accounts.findById(userId).orElse(null);
        List<String> announcements = new ArrayList<>();
        if (account != null && announces(account.getCreatedAt(), today)) {
            announcements.add(ANNOUNCEMENT_SUBJECT);
        }
        if (account != null && announcesAgain(today) && contexts.shownTo(userId)) {
            announcements.add(ANNOUNCED_AGAIN_SUBJECT);
            announcements.add(DOT_TEST_SUBJECT);
        }
        // I test annullati con la loro seduta (10/11): dei giorni passati senza risultato e della settimana. Una lettura delle
        // sedute di quei giorni, e solo se c'è un test.
        List<ResultPrompt> around = results.testsAround(userId, now, today.minusDays(7));
        List<ResultPrompt> calledOff = around.isEmpty() ? List.of()
                : calledOff(around, sessions.between(userId, around.stream().map(ResultPrompt::eventOn)
                        .filter(java.util.Objects::nonNull).min(java.util.Comparator.naturalOrder()).orElse(today),
                        around.stream().map(ResultPrompt::eventOn).filter(java.util.Objects::nonNull)
                                .max(java.util.Comparator.naturalOrder()).orElse(today)));
        return new Facts(now, painAdded == null ? null : painAdded.line(),
                painAdded == null ? null : painAdded.area().name() + ":" + painAdded.side().name(), doms, asked,
                night, quality, titles(planned, today, locale), titles(planned, today.plusDays(1), locale), mealsToday,
                logs, announcements, account == null ? null : account.getDisplayName(), missed,
                liftsRead(userId, asked, locale),
                efforts == null ? null : efforts.waiting(userId, now, List.of(), locale).orElse(null),
                homeOf(userId, now).planning(plannedToday(userId, today, planned, locale))
                        .withFuel(planned.isEmpty() ? null : fuelTail(userId, locale))).withCalledOff(calledOff)
                .withOpenWorkouts(openWorkouts(userId, now, locale));
    }

    /** Il buongiorno, per sapere se sta per arrivare (20/11); con un setter, e senza niente da trattenere. */
    private org.springframework.beans.factory.ObjectProvider<DayBookends> bookends;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBookends(org.springframework.beans.factory.ObjectProvider<DayBookends> bookends) {
        this.bookends = bookends;
    }

    private boolean openingExpected(UUID userId, AthleteNow now) {
        DayBookends day = bookends == null ? null : bookends.getIfAvailable();
        if (day == null) {
            return false;
        }
        try {
            return day.openingExpected(userId, now);
        } catch (RuntimeException failed) {
            log.warn("Could not tell whether the morning message is coming: {}", failed.toString());
            return false;
        }
    }

    /** Gli obiettivi di oggi, per le cifre del messaggio del giorno (20/11); con un setter, come le carte della Home. */
    private org.springframework.beans.factory.ObjectProvider<NutritionService> nutrition;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setNutrition(org.springframework.beans.factory.ObjectProvider<NutritionService> nutrition) {
        this.nutrition = nutrition;
    }

    /**
     * La coda del messaggio del giorno con le cifre vere (20/11): l'obiettivo di oggi in calorie, proteine e carboidrati, quello
     * che l'atleta vede sulla carta Alimentazione (stimato dall'app o scelto da lui), mai un numero calcolato qui. Vuota se manca
     * il servizio o l'obiettivo - il messaggio dice allora solo dove guardare.
     */
    private String fuelTail(UUID userId, Locale locale) {
        NutritionService service = nutrition == null ? null : nutrition.getIfAvailable();
        if (service == null) {
            return "";
        }
        try {
            var target = service.today(userId).targets();
            if (target == null || target.kcal() == null) {
                return "";
            }
            String figures = target.proteinG() != null && target.carbsG() != null
                    ? messages.getMessage("nudge.fuel.figures.full", new Object[] {target.kcal(), target.proteinG(), target.carbsG()}, locale)
                    : messages.getMessage("nudge.fuel.figures.kcal", new Object[] {target.kcal()}, locale);
            return messages.getMessage("nudge.fuel.target", new Object[] {figures}, locale);
        } catch (RuntimeException failed) {
            log.warn("The day's targets for the message could not be read: {}", failed.toString());
            return "";
        }
    }

    /** Dove si leggono gli allenamenti rimasti aperti; con un setter, come le carte della Home, per le prove di prima. */
    private org.springframework.beans.factory.ObjectProvider<app.myono.repository.WorkoutSessionRepository> gymSessions;
    private org.springframework.beans.factory.ObjectProvider<app.myono.repository.OpenLiveRecordingRepository> liveRecordings;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setOpenWorkouts(
            org.springframework.beans.factory.ObjectProvider<app.myono.repository.WorkoutSessionRepository> gymSessions,
            org.springframework.beans.factory.ObjectProvider<app.myono.repository.OpenLiveRecordingRepository> liveRecordings) {
        this.gymSessions = gymSessions;
        this.liveRecordings = liveRecordings;
    }

    /** Oltre questo dall'inizio una registrazione dal vivo non e' piu' aperta: la copia sul telefono e' scaduta (V234). */
    static final java.time.Duration LIVE_OPEN_FOR = java.time.Duration.ofHours(48);

    /**
     * Gli allenamenti che l'atleta ha ancora aperti: la seduta di palestra senza fine - la piu' recente: «Esegui» non ne
     * lascia aprire due - e la registrazione dal vivo che il telefono ha detto di avere. Con il nome con cui l'atleta li
     * riconosce e il giorno in cui sono cominciati, nel suo fuso. Una registrazione dal vivo segnata da piu' di
     * {@link #LIVE_OPEN_FOR} si toglie qui: nessuno la salvera' piu'.
     */
    List<OpenWorkout> openWorkouts(UUID userId, AthleteNow now, Locale locale) {
        List<OpenWorkout> open = new ArrayList<>();
        var gym = gymSessions == null ? null : gymSessions.getIfAvailable();
        if (gym != null) {
            gym.findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(userId,
                    org.springframework.data.domain.PageRequest.of(0, 1)).forEach(session -> open.add(
                            new OpenWorkout(session.getId().toString(), session.getPlanName(),
                                    session.getStartedAt().atZone(now.zone()).toLocalDate(), false)));
        }
        var live = liveRecordings == null ? null : liveRecordings.getIfAvailable();
        if (live != null) {
            live.of(userId).ifPresent(recording -> {
                if (recording.startedAt().isBefore(now.moment().toInstant().minus(LIVE_OPEN_FOR))) {
                    live.forget(userId, recording.key());
                    return;
                }
                // Il nome scritto della sua seduta («Motocross»), cercata per atleta; senza, lo sport.
                String named = recording.plannedSessionId() == null ? null
                        : sessions.findByIdAndUserId(recording.plannedSessionId(), userId)
                                .map(PlannedSession::getSportName).orElse(null);
                String sportKey = "live.sport." + recording.sport().toLowerCase(Locale.ROOT);
                open.add(new OpenWorkout(recording.key().toString(),
                        named != null && !named.isBlank() ? named : say(sportKey, locale),
                        recording.startedAt().atZone(now.zone()).toLocalDate(), true));
            });
        }
        return open;
    }

    /** Pesata, settimana da sistemare e sedute del piano: le stesse letture della Home (08/11). Senza i servizi, nessuna carta. */
    private org.springframework.beans.factory.ObjectProvider<WeightLogService> weights;
    private org.springframework.beans.factory.ObjectProvider<WeekAvailabilityService> weeks;
    private org.springframework.beans.factory.ObjectProvider<AdaptedWeekService> adaptedWeeks;

    /** Da dove leggere le carte della Home (08/11): provider, perché questi servizi stanno accanto alla chat e non sotto. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setHomeCards(org.springframework.beans.factory.ObjectProvider<WeightLogService> weights,
            org.springframework.beans.factory.ObjectProvider<WeekAvailabilityService> weeks,
            org.springframework.beans.factory.ObjectProvider<AdaptedWeekService> adaptedWeeks) {
        this.weights = weights;
        this.weeks = weeks;
        this.adaptedWeeks = adaptedWeeks;
    }

    /** Le carte della Home di adesso, con le sue condizioni. Una lettura per carta; la settimana solo domenica e lunedì. */
    private Home homeOf(UUID userId, AthleteNow now) {
        WeightLogService weight = weights == null ? null : weights.getIfAvailable();
        WeekAvailabilityService week = weeks == null ? null : weeks.getIfAvailable();
        AdaptedWeekService adapted = adaptedWeeks == null ? null : adaptedWeeks.getIfAvailable();
        boolean weigh = weight != null && weight.reminderDue(userId);
        LocalDate today = now.today();
        var toSet = week == null ? java.util.Optional.<LocalDate>empty() : week.toAskOnTheHome(userId, today);
        if (toSet.isEmpty()) {
            return new Home(weigh, null, false, 0, 0);
        }
        LocalDate monday = toSet.get();
        AdaptedWeekService.PlannedWeek planned = adapted == null ? new AdaptedWeekService.PlannedWeek(0, 0)
                : adapted.plannedOf(userId, monday);
        return new Home(weigh, monday, monday.isAfter(today), planned.sessions(), planned.key());
    }

    /** Le date segnate di oggi (08/11), per il messaggio del giorno; senza, solo le sedute. */
    private org.springframework.beans.factory.ObjectProvider<app.myono.repository.AthleteEventRepository> events;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEvents(org.springframework.beans.factory.ObjectProvider<app.myono.repository.AthleteEventRepository> events) {
        this.events = events;
    }

    /**
     * Quello che oggi è in programma, a parole (08/11): prima la gara con il suo nome, poi il test della sua disciplina, poi un
     * allenamento per ogni disciplina con una seduta ancora da fare - tranne quella che oggi ha già il suo test, che vale come
     * l'allenamento (05/11). Null senza niente. Le parole sono del bundle ({@code nudge.today.*}), mai del modello.
     */
    String plannedToday(UUID userId, LocalDate today, List<PlannedSession> planned, Locale locale) {
        var repository = events == null ? null : events.getIfAvailable();
        List<app.myono.model.AthleteEvent> marked = repository == null ? List.of()
                : repository.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId, today, today);
        List<String> parts = new ArrayList<>();
        java.util.Set<app.myono.model.SportType> tested = java.util.EnumSet.noneOf(app.myono.model.SportType.class);
        for (app.myono.model.AthleteEvent race : marked) {
            if (race.getKind() == app.myono.model.EventKind.RACE) {
                String title = race.getTitle() == null ? "" : race.getTitle().strip();
                parts.add(title.isEmpty() ? say("nudge.today.race.any", locale) : say("nudge.today.race", locale, title));
            }
        }
        for (app.myono.model.AthleteEvent test : marked) {
            if (test.getKind() == app.myono.model.EventKind.TEST) {
                app.myono.model.SportType sport = test.getSport();
                if (sport != null) {
                    tested.add(sport);
                }
                parts.add(sport == null ? say("nudge.today.test.any", locale)
                        : sport == app.myono.model.SportType.STRENGTH ? say("nudge.today.test.strength", locale)
                        : say("nudge.today.test", locale, sportWord(sport, locale)));
            }
        }
        planned.stream()
                .filter(one -> today.equals(one.getPlannedOn()) && one.getStatus() == PlannedStatus.PLANNED
                        && one.getSport() != null && !tested.contains(one.getSport()))
                .map(PlannedSession::getSport).distinct()
                .forEach(sport -> parts.add(say("nudge.today.session", locale, sportWord(sport, locale))));
        if (parts.isEmpty()) {
            return null;
        }
        if (parts.size() == 1) {
            return parts.get(0);
        }
        return String.join(", ", parts.subList(0, parts.size() - 1)) + " " + say("nudge.today.and", locale) + " "
                + parts.get(parts.size() - 1);
    }

    // ---------- il buongiorno, scritto da Java (01/12) ----------

    /**
     * Fino a quanti giorni avanti il buongiorno dice una gara o un test che arriva (01/12): due settimane, il tempo in cui una
     * data cambia quello che si fa adesso.
     */
    static final int MORNING_LOOKS_AHEAD_DAYS = 14;

    /**
     * La prossima gara o il prossimo test, per il buongiorno.
     *
     * @param race  una gara, o un test
     * @param title il nome della gara, o null
     * @param sport la disciplina del test, o null
     * @param days  fra quanti giorni: da 1 (domani) a {@link #MORNING_LOOKS_AHEAD_DAYS}
     */
    public record Upcoming(boolean race, String title, SportType sport, long days) {
    }

    /**
     * Quello che serve al buongiorno, già letto: senza database, perché una prova lo chiami con i fatti che vuole.
     *
     * @param name         il nome dell'account, o null
     * @param plannedToday quello che oggi è in programma, già a parole ({@link #plannedToday}), o null
     * @param sessionToday se oggi c'è una seduta da fare, che il cibo sostiene
     * @param fuelTail     la coda con le cifre dell'obiettivo di oggi ({@link #fuelTail}), o vuota
     * @param next         la prossima gara o il prossimo test dei {@link #MORNING_LOOKS_AHEAD_DAYS} giorni, o null
     * @param checkedIn    se il check-up di oggi c'è già
     */
    public record MorningFacts(UUID userId, LocalDate today, String name, String plannedToday, boolean sessionToday,
            String fuelTail, Upcoming next, boolean checkedIn) {
    }

    /**
     * Il buongiorno da mandare: il testo e i bottoni sotto.
     *
     * @param lines le frasi, ognuna con la sua chiave e i suoi argomenti; i paragrafi li separa una riga {@code null}
     */
    public record Morning(List<Line> lines, List<AppSection> links) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate. */
        public Morning {
            lines = lines == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(lines));
            links = links == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(links));
        }
    }

    /** Quante frasi ci sono per ogni pezzo del buongiorno: il saluto, il programma di oggi, il riposo, il check-up. */
    static final int MORNING_HELLOS = 4;
    static final int MORNING_TODAYS = 3;
    static final int MORNING_RESTS = 2;
    static final int MORNING_CHECK_UPS = 3;

    /**
     * Il buongiorno della chat, dai fatti (01/12, Davide: <i>«il buongiorno scritto da Java e la buonanotte alle 8»</i>; fino
     * ad allora lo scriveva il modello, {@link DayBookends}). Quattro pezzi, nella lingua dell'atleta: il saluto con il nome e
     * un'emoji; quello che oggi è in programma, con il cibo che lo sostiene, o un giorno senza sedute; la gara o il test dei
     * prossimi {@link #MORNING_LOOKS_AHEAD_DAYS} giorni, con i giorni che mancano; e, se il check-up di oggi non c'è,
     * l'invito a farlo, perché il commento in testa alla Home lo aspetta. Le frasi variano, scelte con un seme dell'atleta e
     * del giorno: lo stesso buongiorno riscritto (un tentativo ripetuto) è lo stesso, e due atleti non leggono la stessa
     * frase lo stesso giorno. Nessuna soglia e nessun consiglio: quelli sono della buonanotte, che li scrive il modello.
     * Una riga {@code null} separa due paragrafi.
     */
    static Morning morning(MorningFacts facts) {
        // SplittableRandom e non Random: con Random il primo numero di semi vicini (due giorni di fila) è quasi sempre lo stesso.
        java.util.SplittableRandom pick = new java.util.SplittableRandom(
                java.util.Objects.hash(facts.userId(), facts.today()));
        String name = facts.name() == null ? "" : facts.name().strip();
        List<Line> lines = new ArrayList<>();
        List<AppSection> links = new ArrayList<>();
        int hello = 1 + pick.nextInt(MORNING_HELLOS);
        lines.add(name.isEmpty() ? line("nudge.morning.hello.noName." + hello)
                : line("nudge.morning.hello." + hello, name));
        if (facts.plannedToday() != null) {
            lines.add(line("nudge.morning.today." + (1 + pick.nextInt(MORNING_TODAYS)), facts.plannedToday()));
            links.add(AppSection.TODAY);
            if (facts.sessionToday()) {
                lines.add(line("nudge.morning.fuel", facts.fuelTail() == null ? "" : facts.fuelTail()));
                links.add(AppSection.DIET);
            }
        } else {
            lines.add(line("nudge.morning.rest." + (1 + pick.nextInt(MORNING_RESTS))));
        }
        Upcoming next = facts.next();
        if (next != null) {
            lines.add(null);
            String title = next.title() == null ? "" : next.title().strip();
            if (next.race()) {
                lines.add(title.isEmpty() ? line("nudge.morning.race.any", next.days())
                        : line("nudge.morning.race", title, next.days()));
            } else if (next.sport() == null) {
                lines.add(line("nudge.morning.test.any", next.days()));
            } else if (next.sport() == SportType.STRENGTH) {
                lines.add(line("nudge.morning.test.strength", next.days()));
            } else {
                lines.add(line("nudge.morning.test", next.sport(), next.days()));
            }
        }
        if (!facts.checkedIn()) {
            lines.add(null);
            lines.add(line("nudge.morning.checkUp." + (1 + pick.nextInt(MORNING_CHECK_UPS))));
            links.add(AppSection.CHECK_UP);
        }
        return new Morning(lines, links);
    }

    /** Una frase del buongiorno: la chiave e i suoi argomenti (una disciplina si dice a parole quando si scrive). */
    public record Line(String key, List<Object> args) {
        /** Gli argomenti ricevuti, copiati. */
        public Line {
            args = args == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(args));
        }
    }

    private static Line line(String key, Object... args) {
        return new Line(key, List.of(args));
    }

    /**
     * Il buongiorno di adesso per questo atleta, già scritto nella sua lingua, con i suoi bottoni (01/12). Una lettura per
     * fonte: il nome, le sedute e le date di oggi, il check-up, le date dei prossimi giorni, l'obiettivo del cibo se oggi c'è
     * una seduta.
     */
    public SaidByJava goodMorning(UUID userId, AthleteNow now, Locale locale) {
        LocalDate today = now.today();
        var account = accounts.findById(userId).orElse(null);
        List<PlannedSession> planned = sessions.between(userId, today, today);
        boolean sessionToday = !titles(planned, today, locale).isEmpty();
        MorningFacts facts = new MorningFacts(userId, today, account == null ? null : account.getDisplayName(),
                plannedToday(userId, today, planned, locale), sessionToday,
                sessionToday ? fuelTail(userId, locale) : "", upcoming(userId, today),
                checkIns.today(userId).isPresent());
        Morning morning = morning(facts);
        StringBuilder text = new StringBuilder();
        boolean paragraph = false;
        for (Line line : morning.lines()) {
            if (line == null) {
                paragraph = true;
                continue;
            }
            if (!text.isEmpty()) {
                text.append(paragraph ? "\n\n" : " ");
            }
            paragraph = false;
            List<Object> args = line.args().stream()
                    .map(arg -> arg instanceof SportType sport ? sportWord(sport, locale) : arg).toList();
            text.append(messages.getMessage(line.key(), args.isEmpty() ? null : args.toArray(), line.key(), locale));
        }
        return new SaidByJava(text.toString(), morning.links());
    }

    /**
     * Un messaggio di Java già scritto, con i bottoni sotto.
     *
     * @param text  il testo, nella lingua dell'atleta
     * @param links i bottoni, indirizzi fissi
     */
    public record SaidByJava(String text, List<AppSection> links) {
        /** I bottoni ricevuti, copiati. */
        public SaidByJava {
            links = links == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(links));
        }
    }

    /** La prima gara o il primo test da domani a {@link #MORNING_LOOKS_AHEAD_DAYS} giorni, o null; quelli di oggi li dice il programma. */
    private Upcoming upcoming(UUID userId, LocalDate today) {
        var repository = events == null ? null : events.getIfAvailable();
        if (repository == null) {
            return null;
        }
        return repository.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId, today.plusDays(1),
                        today.plusDays(MORNING_LOOKS_AHEAD_DAYS)).stream()
                .filter(one -> one.getKind() == app.myono.model.EventKind.RACE
                        || one.getKind() == app.myono.model.EventKind.TEST)
                .findFirst()
                .map(one -> new Upcoming(one.getKind() == app.myono.model.EventKind.RACE, one.getTitle(), one.getSport(),
                        ChronoUnit.DAYS.between(today, one.getEventOn())))
                .orElse(null);
    }

    /** Il nome di una disciplina nella frase: minuscolo, come si dice in mezzo a una frase («un allenamento di corsa»). */
    private String sportWord(app.myono.model.SportType sport, Locale locale) {
        String key = "sport." + sport.name().toLowerCase(Locale.ROOT);
        // Con un default Spring non risponde null; requireNonNullElse lo dice anche a chi legge il tipo (13/11, SpotBugs).
        return java.util.Objects.requireNonNullElse(messages.getMessage(key, null, key, locale), key).toLowerCase(locale);
    }

    private String say(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, key, locale);
    }

    /** Le alzate lette dei test di forza che aspettano il risultato, in una riga per test (07/11); nessuna lettura senza. */
    private Map<UUID, String> liftsRead(UUID userId, List<ResultPrompt> asked, Locale locale) {
        StrengthTestCard card = strengthTest == null ? null : strengthTest.getIfAvailable();
        Map<UUID, LocalDate> strength = new java.util.LinkedHashMap<>();
        asked.stream().filter(one -> one.isTest() && one.sport() == app.myono.model.SportType.STRENGTH
                && one.eventOn() != null).forEach(one -> strength.put(one.eventId(), one.eventOn()));
        if (card == null || strength.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> said = new java.util.HashMap<>();
        card.liftsOn(userId, strength).forEach((id, lifts) -> said.put(id, card.said(lifts, locale)));
        return said;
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

    // ---------- «com'è adesso?» (16/11) ----------

    /**
     * Dopo quanti giorni senza un numero nuovo un dolore aperto si chiede: due (Luca, 16/11: «2 giorni per un dolore»; il
     * mock ne aveva tre). Il numero di un dolore decide le sedute dei sette giorni dopo ({@link PainAdaptation}).
     */
    static final int PAIN_QUIET_DAYS = 2;

    /**
     * Ogni quanti giorni si chiede un infortunio aperto finché il coach non l'ha letto: sette. Dopo, la finestra è quella letta
     * dal nome e dalla nota ({@link AthleteInjury#checkEvery}, {@link InjuryCadenceReader}): Luca, 16/11, «infortunio deve andare
     * in base al tipo di infortunio [...] inutile chiedere dopo 7 giorni per una frattura». La tabella non ha un «aggiornato
     * il» (si apre o si chiude), quindi la finestra si conta dall'inizio.
     */
    static final int INJURY_QUIET_DAYS = 7;

    /**
     * Ogni quanti giorni senza un numero nuovo un dolore scende di una fascia (30/11, DA-FARE §115 A, Luca: «3 e poi 7 ma solo
     * per i dolori»). Roberto, trainer della prova: <i>«quella degli infortuni e dolori vari è bella ma non ti fa fare più
     * niente»</i> - un dolore detto una volta e mai più restava aperto, e frenava la settimana, finché l'atleta non tornava a
     * dirlo passato.
     */
    static final int QUIET_LOWERS_EVERY = 3;

    /** Dopo quanti giorni senza un numero nuovo un dolore si chiude, con una riga in chat. Un infortunio no: §115 C. */
    static final int QUIET_CLOSES_AFTER = 7;

    /**
     * Cosa fare oggi di un dolore che l'atleta non dice più.
     *
     * @param close   fermo da {@link #QUIET_CLOSES_AFTER} giorni: si chiude
     * @param subject il soggetto che lo fa scendere una volta sola per finestra di {@link #QUIET_LOWERS_EVERY} giorni; null
     *                per uno da chiudere
     */
    record QuietPain(app.myono.model.BodyArea area, app.myono.model.BodyArea.Side side, int intensity, boolean close,
            String subject) {
    }

    /**
     * I dolori fermi da almeno {@link #QUIET_LOWERS_EVERY} giorni: da chiudere dal settimo, da far scendere prima. Senza
     * database, perché una prova la chiami con le date che vuole. Un dolore lieve non scende più: si chiude al settimo giorno.
     */
    static List<QuietPain> quietPains(List<app.myono.repository.PainReportRepository.PainReport> pains, LocalDate today,
            java.time.ZoneId zone) {
        List<QuietPain> quiet = new ArrayList<>();
        for (var pain : pains) {
            if (pain.ratedAt() == null) {
                continue;
            }
            LocalDate rated = pain.ratedAt().atZone(zone).toLocalDate();
            long days = ChronoUnit.DAYS.between(rated, today);
            if (days >= QUIET_CLOSES_AFTER) {
                quiet.add(new QuietPain(pain.area(), pain.side(), pain.intensity(), true, null));
            } else if (days >= QUIET_LOWERS_EVERY && PainAdaptation.Band.of(pain.intensity()) != PainAdaptation.Band.MILD) {
                quiet.add(new QuietPain(pain.area(), pain.side(), pain.intensity(), false, "scende:" + pain.area() + ":"
                        + pain.side() + ":" + rated + ":" + days / QUIET_LOWERS_EVERY));
            }
        }
        return List.copyOf(quiet);
    }

    /**
     * I dolori che l'atleta non dice più: scendono di una fascia ogni {@link #QUIET_LOWERS_EVERY} giorni, una volta per
     * finestra (il soggetto, sotto {@code PAIN_CHECK}), e al {@link #QUIET_CLOSES_AFTER}° si chiudono con una riga in chat.
     *
     * @return quanti messaggi ha scritto
     */
    int letQuietPainsGo(UUID userId, AthleteNow now) {
        CoachOperations ops = operations == null ? null : operations.getIfAvailable();
        if (ops == null) {
            return 0;
        }
        int written = 0;
        for (QuietPain pain : quietPains(pains.open(userId), now.today(), now.zone())) {
            // Chiudere ha il suo segno (dalla revisione del 30/11): la Home e la chat aperte insieme lo chiudevano due volte, con
            // due righe in chat.
            if (pain.close() && claims.claim(userId, Kind.PAIN_CHECK.name(), "chiude:" + pain.area() + ":" + pain.side()
                    + ":" + now.today())) {
                var said = ops.letAQuietPainGo(userId, pain.area(), pain.side());
                if (said.isPresent()) {
                    chat.fromTheCoach(userId, said.get(), List.of(), null);
                    written++;
                }
            } else if (!pain.close() && claims.claim(userId, Kind.PAIN_CHECK.name(), pain.subject())) {
                var said = ops.easeAQuietPain(userId, pain.area(), pain.side(), pain.intensity());
                if (said.isPresent()) {
                    chat.fromTheCoach(userId, said.get(), List.of(), null);
                    written++;
                }
            }
        }
        return written;
    }

    /** Il soggetto che tiene la carta una al giorno, accanto a quello del dolore o dell'infortunio. */
    static final String PAIN_CHECK_DAY = "giorno:";

    /**
     * Quello di cui chiedere «com'è adesso?».
     *
     * @param subject  il soggetto della riga in {@code coach_nudges}: la cosa e la sua finestra, una volta per finestra
     * @param quietFor da quanti giorni non ha un numero nuovo (un dolore) o è aperto (un infortunio)
     */
    record PainCheckDue(String subject, app.myono.model.BodyArea area, app.myono.model.BodyArea.Side side, UUID injuryId,
            long quietFor) {
    }

    /**
     * Il dolore o l'infortunio di cui chiedere oggi, o vuoto: quello fermo da più giorni fra quelli che non sono già stati
     * chiesti nella loro finestra ({@link #painChecksDue}). Senza database, perché una prova la chiami con le date che vuole.
     *
     * @param taken se il soggetto è già stato chiesto
     */
    static java.util.Optional<PainCheckDue> painCheckDue(List<app.myono.repository.PainReportRepository.PainReport> pains,
            List<app.myono.model.AthleteInjury> injuries, LocalDate today, java.time.ZoneId zone,
            java.util.function.Predicate<String> taken) {
        return painChecksDue(pains, injuries, today, zone).stream().filter(one -> !taken.test(one.subject())).findFirst();
    }

    /**
     * Tutti i dolori e gli infortuni nella loro finestra oggi, il fermo da più giorni per primo. Un dolore conta dal suo ultimo
     * numero ({@code rated_at}, nel fuso dell'atleta), un infortunio dal giorno in cui è cominciato.
     */
    static List<PainCheckDue> painChecksDue(List<app.myono.repository.PainReportRepository.PainReport> pains,
            List<app.myono.model.AthleteInjury> injuries, LocalDate today, java.time.ZoneId zone) {
        List<PainCheckDue> due = new ArrayList<>();
        for (var pain : pains) {
            if (pain.ratedAt() == null) {
                continue;
            }
            LocalDate rated = pain.ratedAt().atZone(zone).toLocalDate();
            long quiet = ChronoUnit.DAYS.between(rated, today);
            if (quiet >= PAIN_QUIET_DAYS) {
                due.add(new PainCheckDue("dolore:" + pain.area() + ":" + pain.side() + ":" + rated + ":"
                        + quiet / PAIN_QUIET_DAYS, pain.area(), pain.side(), null, quiet));
            }
        }
        for (var injury : injuries) {
            if (injury.getStartedOn() == null) {
                continue;
            }
            long open = ChronoUnit.DAYS.between(injury.getStartedOn(), today);
            int every = injury.checkEvery(INJURY_QUIET_DAYS);
            if (open >= every) {
                // La finestra porta anche l'intervallo: una lettura nuova (da 7 a 28 giorni) non deve trovare la finestra di
                // prima già chiesta, né chiedere subito con il numero di una finestra che non c'era.
                due.add(new PainCheckDue("infortunio:" + injury.getId() + ":" + every + ":" + open / every, null, null,
                        injury.getId(), open));
            }
        }
        due.sort(java.util.Comparator.comparingLong(PainCheckDue::quietFor).reversed());
        return due;
    }

    /** Se la carta rimasta in attesa chiedeva di questo dolore o di questo infortunio. */
    static boolean asked(PainCheckDue one, CoachOperations.PainCheckPayload card) {
        return card.injuryId() != null ? card.injuryId().equals(one.injuryId())
                : one.injuryId() == null && one.area() != null && one.area().name().equals(card.area())
                        && one.side() != null && one.side().name().equals(card.side());
    }

    /** Chi mette in attesa la domanda e chi legge gli infortuni: provider, perché stanno sotto agli strumenti del coach. */
    private org.springframework.beans.factory.ObjectProvider<CoachOperations> operations;
    private org.springframework.beans.factory.ObjectProvider<HistoryAndRecordsService> injuries;
    /**
     * Chi chiede la lettura di un infortunio ({@link app.myono.event.InjuryToRead}), in sottofondo; null nelle prove che non
     * la guardano.
     */
    private org.springframework.context.ApplicationEventPublisher publisher;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPainChecks(org.springframework.beans.factory.ObjectProvider<CoachOperations> operations,
            org.springframework.beans.factory.ObjectProvider<HistoryAndRecordsService> injuries,
            org.springframework.context.ApplicationEventPublisher publisher) {
        this.operations = operations;
        this.injuries = injuries;
        this.publisher = publisher;
    }

    /**
     * «Com'è adesso?» in chat, l'ultima cosa del giro: un messaggio scritto dopo la lascerebbe indietro, senza i bottoni
     * ({@link CoachPendingActions#passedOver}). Al più una al giorno (il soggetto {@link #PAIN_CHECK_DAY}), e solo se nessun'altra
     * proposta aperta la ferma - allora il soggetto si lascia, e il giro dopo riprova.
     *
     * <p><b>Una carta lasciata indietro torna il giorno dopo</b> (16/11, la revisione: il soggetto restava preso per tutta la
     * finestra, e un infortunio letto a 28 giorni non si richiedeva per quattro settimane). Il primo giro di un giorno senza
     * carta trova sulla conversazione la carta di prima senza risposta - lasciata indietro o scaduta - e ne lascia il
     * soggetto, se è ancora quello della finestra di adesso.
     *
     * <p>Una query sola per i soggetti dei dovuti ({@link CoachNudgeRepository#takenAmong}); la conversazione si legge solo
     * quando uno di loro è già preso.
     *
     * @return quanti messaggi ha scritto, zero o uno
     */
    int askHowItIsNow(UUID userId, AthleteNow now) {
        CoachOperations ops = operations == null ? null : operations.getIfAvailable();
        HistoryAndRecordsService history = injuries == null ? null : injuries.getIfAvailable();
        String kind = Kind.PAIN_CHECK.name();
        String day = PAIN_CHECK_DAY + now.today();
        if (ops == null || history == null || claims.taken(userId, kind, day)) {
            return 0;
        }
        List<AthleteInjury> open = history.openInjuries(userId);
        // Un infortunio senza la lettura di ogni quanti giorni chiederlo, o con il nome o la nota cambiati: la lettura in
        // sottofondo (16/11). Intanto vale sette.
        if (publisher != null) {
            open.stream().filter(injury -> !injury.checkIntervalIsCurrent())
                    .forEach(injury -> publisher.publishEvent(new app.myono.event.InjuryToRead(userId, injury.getId())));
        }
        List<PainCheckDue> all = painChecksDue(pains.open(userId), open, now.today(), now.zone());
        if (all.isEmpty()) {
            return 0;
        }
        java.util.Set<String> taken = new java.util.HashSet<>(
                claims.takenAmong(userId, kind, all.stream().map(PainCheckDue::subject).toList()));
        UUID conversationId = null;
        if (!taken.isEmpty()) {
            conversationId = chat.conversationOf(userId, null).getId();
            ops.unansweredPainCheck(userId, conversationId, java.time.Instant.now())
                    .flatMap(card -> all.stream().filter(one -> asked(one, card)).findFirst())
                    .filter(one -> taken.contains(one.subject()))
                    .ifPresent(one -> {
                        claims.release(userId, kind, one.subject());
                        taken.remove(one.subject());
                    });
        }
        var due = all.stream().filter(one -> !taken.contains(one.subject())).findFirst().orElse(null);
        if (due == null || !claims.claim(userId, kind, due.subject())) {
            return 0;
        }
        if (conversationId == null) {
            conversationId = chat.conversationOf(userId, null).getId();
        }
        var question = ops.proposePainCheck(userId, conversationId, due.area(), due.side(), due.injuryId());
        if (question.isEmpty()) {
            claims.release(userId, kind, due.subject());
            return 0;
        }
        claims.claim(userId, kind, day);
        chat.fromTheCoach(userId, question.get(), List.of(), null);
        return 1;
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
