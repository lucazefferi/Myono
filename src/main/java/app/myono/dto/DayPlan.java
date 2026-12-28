package app.myono.dto;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/**
 * Una giornata della striscia, con dentro quello che c'è in programma.
 *
 * <p><b>Chiesto così:</b> <i>"Cliccando le varie giornate nella home deve aprirmi un box uguale a
 * quello «in programma oggi» ma con scritto «in programma mercoledì» — il giorno corrispondente — coi
 * dettagli dell'attività programmata e un link «modifica o sposta attività» che rimanda alla
 * programmazione settimanale."</i>
 *
 * <p>Le sette colonne dicono <b>cosa</b> e <b>se</b> — una sagoma dentro un cerchio, una spunta — e
 * non hanno posto per dire quanto: quaranta pixel non contengono «Palestra 60 min». Il riquadro
 * sotto lo diceva per un giorno solo, quello più vicino, quindi per sapere cosa c'era giovedì
 * bisognava aprire un'altra pagina.
 *
 * <p><b>Perché un record e non le colonne della striscia.</b> {@link WeekAtAGlance.Day} porta le
 * discipline in forma di nome e stato: è quello che serve a disegnare un cerchio, e apposta non
 * porta i numeri — sono stati tolti da lì su richiesta, perché sotto una sagoma non si leggono. Qui
 * servono per intero, quindi questo record porta le sedute vere e le due griglie restano due letture
 * diverse della stessa settimana, ognuna con il dettaglio che le serve.
 *
 * @param day il giorno, che è anche la chiave con cui il riquadro si aggancia alla sua colonna
 * @param sessions le sedute programmate di quel giorno, in ordine di ora
 */
public record DayPlan(LocalDate day, List<PlannedSessionView> sessions) {

    /**
     * Le sedute del giorno, senza quelle saltate.
     *
     * <p>Il riquadro si chiama «In programma» (S-086): una palestra tolta dalla chat restava elencata
     * sotto «domani» come se ci fosse ancora. Si rimette dall'agenda, dove ha il suo segno.
     */
    public DayPlan {
        sessions = sessions == null ? List.of()
                : sessions.stream().filter(session -> !session.isSkipped()).toList();
        sessions = sessions == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sessions));
    }

    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);

    /**
     * L'identificatore che lega la colonna al suo riquadro.
     *
     * <p>La data in forma ISO e non un indice: gli indici ripartono da zero in ogni settimana del
     * carosello, e tre pannelli con gli stessi sette identificatori sono ventuno etichette che ne
     * aprono sette.
     */
    public String key() {
        return day.toString();
    }

    /**
     * Il primo giorno dopo {@code open} con una seduta ancora da fare, o null: la «Seduta successiva» sotto la seduta in cima a
     * «In programma» (03/11, Luca, mock C: «e la seduta che viene dopo, quella programmata»).
     */
    public static LocalDate after(List<DayPlan> days, LocalDate open) {
        if (open == null || days == null) {
            return null;
        }
        return days.stream()
                .filter(plan -> plan.day().isAfter(open))
                .filter(plan -> plan.sessions().stream().anyMatch(session -> !session.isDone()))
                .map(DayPlan::day)
                .findFirst()
                .orElse(null);
    }

    /** Niente in programma: il riquadro lo dice, invece di non comparire. */
    public boolean isEmpty() {
        return sessions.isEmpty();
    }

    public String dayName(Locale locale) {
        return day.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
    }

    public String dayLabel() {
        return SHORT.format(day);
    }

    /**
     * «Oggi» e «domani», che si leggono meglio di un nome di giorno.
     *
     * <p>Le stesse due chiavi di {@link PlannedSessionView#nearnessKey}, e non è una copia da tenere
     * in pari a mano: sono le parole che il riquadro diceva già quando parlava di una seduta sola, e
     * cambiarle qui senza cambiarle là vorrebbe dire che lo stesso giovedì si chiama in due modi in
     * due riquadri della stessa carta.
     */
    public String nearnessKey(LocalDate today) {
        if (today == null) {
            return null;
        }
        if (day.equals(today)) {
            return "planned.today";
        }
        return day.equals(today.plusDays(1)) ? "planned.tomorrow" : null;
    }

    /** Quante schede al più ha il carosello di «Oggi»: oggi e le prossime sedute, poco più di una settimana. */
    public static final int SLIDES = 7;

    /**
     * Una scheda del carosello di «Oggi» (06/12): un giorno e la sua seduta, o il riposo di oggi ({@code session} null).
     *
     * @param day il giorno della seduta
     * @param session la seduta, o null per la gara o il riposo di oggi
     * @param race    the race marked today (18/12), or null
     * @param workout a workout done today that was not in the programme (28/12), or null
     */
    public record Slide(LocalDate day, PlannedSessionView session, AthleteEventView race, ActivitySummary workout) {

        /** A session's card, or the rest of today. */
        public Slide(LocalDate day, PlannedSessionView session) {
            this(day, session, null, null);
        }

        /** Oggi senza sedute né gara, e senza un allenamento fatto: la scheda dice «Riposo» e apre il programma della settimana. */
        public boolean isRest() {
            return session == null && race == null && workout == null;
        }

        /** The minutes of the workout, at least one, or null when nobody counted them. */
        public Integer workoutMinutes() {
            return workout == null || workout.durationSeconds() == null ? null : Math.max(1, Math.round(workout.durationSeconds() / 60f));
        }

        /** The photo of the workout's sport: the one a session of it has. */
        public String workoutPhoto() {
            return workout == null ? null : PlannedSessionView.photoOf(app.myono.model.SportType.normalize(workout.sportType()));
        }

        /** The race marked today (18/12): it is the day's card, not a rest. */
        public boolean isRace() {
            return race != null;
        }

        /** «Oggi» e «domani», o null: allora la scheda dice il giorno e la data. */
        public String nearnessKey(LocalDate today) {
            return new DayPlan(day, List.of()).nearnessKey(today);
        }

        public String dayName(Locale locale) {
            return day.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
        }

        public int dayOfMonth() {
            return day.getDayOfMonth();
        }
    }

    /**
     * Il carosello di «Oggi» sulla home (06/12, Luca: «voglio che la pastiglia abbia possibilità di scorrere lateralmente come in
     * carosello mostrando le prossime sedute programmate, senza ricaricare la pagina»): prima le sedute di oggi - una da fare prima
     * di una fatta, una con la scheda prima di una senza (la prima è quella che la pastiglia di oggi apriva dal 06/12) -, o il
     * riposo se oggi non ce n'è; poi le sedute da fare dei giorni dopo, in ordine, fino a {@link #SLIDES}. Una saltata non conta
     * (il record le toglie), e dopo oggi nemmeno una fatta. Dai giorni già letti per la striscia: nessuna lettura in più. Quindi
     * con la striscia sfogliata lontano, quando oggi non è fra i giorni letti, il carosello non c'è: le sedute di oggi non si
     * conoscono, e un «Riposo» lì sarebbe falso.
     */
    public static List<Slide> slides(List<DayPlan> plans, LocalDate today) {
        return slides(plans, today, List.of());
    }

    /** The same, for who has the marked dates and no workouts at hand. */
    public static List<Slide> slides(List<DayPlan> plans, LocalDate today, List<AthleteEventView> races) {
        return slides(plans, today, races, List.of());
    }

    /**
     * The same, with the races marked today first (18/12, Luca: «non deve dire oggi riposo se c'è una gara fissata»): a race of the
     * day is its first card, before its sessions, and never a rest. Neither is a day with nothing in the programme and a
     * workout done (28/12, Davide, with the gym of 17:35 in the list: «Perché dice oggi riposo?»): the workouts take its place.
     *
     * @param races    the athlete's marked dates; only today's races count
     * @param workouts the workouts done today, the last one first
     */
    public static List<Slide> slides(List<DayPlan> plans, LocalDate today, List<AthleteEventView> races,
            List<ActivitySummary> workouts) {
        List<DayPlan> days = plans == null ? List.of() : plans;
        if (days.stream().noneMatch(plan -> today.equals(plan.day()))) {
            return List.of();
        }
        List<Slide> slides = new java.util.ArrayList<>();
        (races == null ? List.<AthleteEventView>of() : races).stream()
                .filter(event -> event.kind() == app.myono.model.EventKind.RACE && today.equals(event.eventOn()))
                .forEach(race -> slides.add(new Slide(today, null, race, null)));
        days.stream().filter(plan -> today.equals(plan.day()))
                .flatMap(plan -> plan.sessions().stream())
                .sorted(java.util.Comparator.comparing((PlannedSessionView session) -> !session.isOpen())
                        .thenComparing(session -> !session.hasPlan()))
                .forEach(session -> slides.add(new Slide(today, session)));
        if (slides.isEmpty()) {
            workouts.forEach(workout -> slides.add(new Slide(today, null, null, workout)));
        }
        if (slides.isEmpty()) {
            slides.add(new Slide(today, null));
        }
        days.stream().filter(plan -> plan.day().isAfter(today))
                .sorted(java.util.Comparator.comparing(DayPlan::day))
                .flatMap(plan -> plan.sessions().stream().filter(PlannedSessionView::isOpen)
                        .map(session -> new Slide(plan.day(), session)))
                .forEach(slides::add);
        return List.copyOf(slides.subList(0, Math.min(SLIDES, slides.size())));
    }

    /** How many sessions are planned today: the «+N» on the check-up card of «Oggi» while the check-up is to do (17/12). */
    public static int sessionsToday(List<Slide> slides, LocalDate today) {
        return slides == null ? 0
                : (int) slides.stream().filter(slide -> !slide.isRest() && slide.workout() == null
                        && today.equals(slide.day())).count();
    }

    /**
     * La seduta di un test: la prima da fare del suo giorno nella sua disciplina (con un test senza disciplina, la prima del
     * giorno), quella che {@link #withoutTests} toglie perché la carta del test è lei. «Inizia il test» la apre (06/11).
     */
    public static java.util.Optional<PlannedSessionView> testSessionOf(List<DayPlan> plans, AthleteEventView test) {
        if (plans == null || test == null) {
            return java.util.Optional.empty();
        }
        return plans.stream().filter(plan -> plan.day().equals(test.eventOn()))
                .flatMap(plan -> plan.sessions().stream())
                .filter(session -> session.isOpen() && (test.sport() == null || test.sport() == session.sport()))
                .findFirst();
    }

    /**
     * Un test annullato con la sua seduta (10/11, Luca: «Test corsa è stato annullato ma rimane la card in programma»): quel
     * giorno c'è una seduta della sua disciplina (di qualunque, per un test senza) e nessuna da fare, e almeno una saltata.
     * La data «Test» resta in calendario - rimessa la seduta, il test torna da solo - ma non è più una cosa da fare.
     *
     * @param byDay le sedute per giorno con quelle saltate, che un {@code DayPlan} non tiene
     */
    public static boolean testCalledOff(java.util.Map<LocalDate, List<PlannedSessionView>> byDay, AthleteEventView test) {
        if (byDay == null || test == null) {
            return false;
        }
        return calledOff(test.sport(), byDay.getOrDefault(test.eventOn(), List.of()), PlannedSessionView::sport,
                PlannedSessionView::isSkipped, PlannedSessionView::isOpen);
    }

    /**
     * Un test già fatto (26/12, sotto «Inizia il test» con la seduta del test già spuntata: «l'ho fatto il test!!»): quel giorno
     * c'è una seduta della sua disciplina fatta e nessuna da fare. La carta del test restava fino al giorno dopo, perché se ne
     * andava solo annullata ({@link #testCalledOff}). La stessa regola, con le fatte al posto delle saltate.
     *
     * @param byDay le sedute per giorno, con quelle fatte
     */
    public static boolean testDone(java.util.Map<LocalDate, List<PlannedSessionView>> byDay, AthleteEventView test) {
        if (byDay == null || test == null) {
            return false;
        }
        return calledOff(test.sport(), byDay.getOrDefault(test.eventOn(), List.of()), PlannedSessionView::sport,
                PlannedSessionView::isDone, PlannedSessionView::isOpen);
    }

    /**
     * La regola, una per la Home, i messaggi del coach e il suo contesto (10/11): fra le sedute del giorno del test, quelle
     * della sua disciplina (tutte, per un test senza): almeno una saltata e nessuna da fare.
     */
    public static <T> boolean calledOff(app.myono.model.SportType sport, List<T> sessionsOfTheDay,
            java.util.function.Function<T, app.myono.model.SportType> sportOf, java.util.function.Predicate<T> skipped,
            java.util.function.Predicate<T> open) {
        List<T> its = sessionsOfTheDay.stream().filter(one -> sport == null || sport == sportOf.apply(one)).toList();
        return its.stream().anyMatch(skipped) && its.stream().noneMatch(open);
    }

    /**
     * Il giorno senza le sedute di test (03/11): in «In programma» la carta di un test è il test, e la seduta del piano che
     * lo porta non ha una carta sua accanto. Una seduta è il test quando quel giorno c'è una data «Test» della sua
     * disciplina, o di nessuna; le altre sedute del giorno restano.
     */
    public DayPlan withoutTests(List<AthleteEventView> marked) {
        if (marked == null || marked.isEmpty()) {
            return this;
        }
        List<AthleteEventView> tests = marked.stream()
                .filter(event -> event.kind() == app.myono.model.EventKind.TEST && day.equals(event.eventOn())).toList();
        if (tests.isEmpty()) {
            return this;
        }
        return new DayPlan(day, sessions.stream().filter(session -> tests.stream()
                .noneMatch(test -> test.sport() == null || test.sport() == session.sport())).toList());
    }
}
