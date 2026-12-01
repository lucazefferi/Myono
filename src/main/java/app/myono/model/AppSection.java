package app.myono.model;

import java.util.Optional;

/** Closed allow-list of application destinations the coach may offer. */
public enum AppSection {
    GOALS("/goals", "chat.link.goals"),
    SCHEDULED("/planned", "chat.link.week"),
    // «Riorganizza la settimana» (13/11): un giorno in cui non ci si allena si segna lì, per quella settimana. Portava a
    // /orari, «Stile di vita e orari», che non c'è più; il nome resta, perché i messaggi già salvati lo nominano.
    HOURS("/planned?ripianifica=#settimana", "chat.link.hours"),
    // "Piano di allenamento AI": dal 09/10 (L7) un piano si chiede da «Nuovo piano», e la settimana proposta
    // dal coach non c'e' piu'. Portava a /programmazione#propose; il nome resta, perche' i collegamenti gia'
    // salvati nei messaggi della chat (chat_messages.links) lo nominano e devono continuare a portare da qualche parte.
    AI_PLAN("/piani/nuovo", "chat.link.aiPlan"),
    GYM_PLANS("/allenamento", "chat.link.gym"),
    HISTORY("/sessions", "chat.link.history"),
    DIET("/diet", "chat.link.diet"),
    WEIGHT("/weight", "chat.link.weight"),
    CHECK_IN("/check-up", "chat.link.checkIn"),
    NOTES("/memory", "chat.link.notes"),
    CONNECTIONS("/connections", "chat.link.connections"),
    // «Gare, eventi e obiettivi» (04/11): dopo una data tolta dalla chat, la pagina delle date. Un indirizzo fisso come gli
    // altri: il modello, se la nomina, sceglie quale pagina, mai dove.
    DATES("/programma#gare", "chat.link.dates"),
    // I fogli che si compilano, aperti dal server come dal «+» (04/11, Luca, con «Apri inserimento pasto» e la risposta «Non
    // posso aprire direttamente l'inserimento del pasto da qui»): fino ad allora il coach aveva solo le pagine, e diceva di
    // non poterlo fare.
    MEAL_LOG("/diet?pasto=true#pasto", "chat.link.mealLog"),
    WEIGH_IN("/weight?pesa=true#pesa", "chat.link.weighIn"),
    WORKOUT_LOG("/sessions?inserisci#manual-sheet", "chat.link.workoutLog"),
    // I messaggi che il coach scrive da solo (05/11, CoachNudges): la carta «Myono propone» della home, dove aspetta la
    // proposta di cui il messaggio parla, e lo storico di gare e test, dove si scriveva il risultato di un test. Dal 06/11 un
    // messaggio su un test apre il foglio di quel test (ChatMessage.offerResultFor); RESULTS resta per i messaggi già scritti,
    // che lo nominano nella loro colonna, come AI_PLAN.
    PROPOSALS("/dashboard#proposte", "chat.link.proposals"),
    RESULTS("/storico/gare", "chat.link.results"),
    // «Quanto hai spinto?» (07/11, EffortAsk): la barra sulla Home, sotto al commento del coach.
    EFFORT("/dashboard#sforzo", "chat.link.effort"),
    // Il messaggio del giorno di una seduta, di un test o di una gara (08/11, CoachNudges.Kind.TODAY_PLAN): le carte di «In
    // programma» della Home.
    TODAY("/dashboard#in-programma", "chat.link.today"),
    // Dopo un «sì» che cambia il calendario (13/11, Luca: «quando un utente approva una modifica deve fornirgli il link alla
    // sezione della settimana e quello a riorganizzazione così vede utente e nel caso modifica»): la settimana della Home, e il
    // foglio «Riorganizza la settimana», lo stesso del suo bottone (week-strip, week-replan).
    THIS_WEEK("/dashboard#sezione-programma", "chat.link.thisWeek"),
    REPLAN("/planned?ripianifica=#settimana", "chat.link.replan"),
    // Un allenamento rimasto aperto dopo la mezzanotte (15/11, CoachNudges.Kind.OPEN_WORKOUT; Luca: «col comando che rimanda a
    // quell'allenamento aperto, così l'utente può chiuderlo e modificarlo»). La palestra: un indirizzo fisso che porta alla
    // seduta aperta di chi lo tocca (LiveWorkoutController.openWorkout). La registrazione dal vivo: la sua pagina, che sul
    // telefono dove sta la copia si riapre da sola sullo sport e sulla seduta della copia (run.js, wrongPageFor), e torna
    // alla Home.
    OPEN_WORKOUT("/allenamento/aperto", "chat.link.openWorkout"),
    // «Com'è adesso?» su un dolore o un infortunio aperto (16/11, la carta con i tre bottoni colorati): la pagina dove stanno.
    PAINS("/storico/infortuni", "chat.link.pains"),
    OPEN_LIVE("/allenamento/corsa?da=home", "chat.link.openWorkout"),
    // Il buongiorno di Java (01/12, CoachNudges.morning): il foglio del check-up aperto, come la porta della Home senza script.
    CHECK_UP("/check-up?compila=true", "chat.link.checkUp"),
    // Il messaggio dopo un allenamento (01/12, WorkoutCheers, Davide: «guarda com'è andata la tua seduta»): un indirizzo fisso
    // che porta all'ultimo allenamento di chi lo tocca, cercato in quel momento (ActivityController.lastWorkout).
    LAST_WORKOUT("/allenamento/ultimo", "chat.link.lastWorkout");

    private final String path;
    private final String labelKey;
    AppSection(String path, String labelKey) { this.path = path; this.labelKey = labelKey; }
    public String path() { return path; }
    public String labelKey() { return labelKey; }
    public static Optional<AppSection> named(String name) {
        if (name == null) return Optional.empty();
        String cleaned = name.strip().toUpperCase();
        for (AppSection section : values()) if (section.name().equals(cleaned)) return Optional.of(section);
        return Optional.empty();
    }
}
