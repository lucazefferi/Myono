package app.myono.dto;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;


/**
 * The athlete's week as seven columns, and one honest sentence about how it is going.
 *
 * <p>Asked for by Davide, who drew it: seven columns like the seven-day chart under it, the weekday
 * beneath each one, the planned discipline above it, and a mark saying what became of it — a green
 * tick for a session done, a red cross for one that was not. The card it replaces said only what was
 * missing, in a paragraph, and he was right that this is the same information in a shape you can read
 * without reading.
 *
 * <p><b>Everything here is arithmetic.</b> No completion is spent building it: it is the athlete's own
 * planned sessions, their own workouts, and a subtraction. That matters for where it sits — first on
 * the page — because a card that costs nothing can be drawn every time without a budget guarding it.
 *
 * <p><b>It draws the week; it does not judge it.</b> It used to do both, from its own count of
 * planned rows done, missed and outstanding — and that count disagreed on screen with the one the
 * card below made from the athlete's weekly targets: <i>"hai saltato qualcosa"</i> over <i>"la
 * settimana e' completa"</i>. A session moved from Thursday to Friday is a broken row and a met
 * target, so only one of the two could be the verdict, and it is the one about targets. It lives on
 * {@link NextWorkout}; the counters that fed the other one are gone rather than left to rot.
 *
 * <p>What is left here is the record: which day had what on it, and what became of it.
 *
 * <p>E, quando c'e', dove cade questa settimana dentro un blocco di preparazione: <i>"il riquadro
 * «Programma settimanale» deve mostrare in che punto del viaggio si trova l'atleta"</i>. Nullo per
 * chi non sta preparando niente, che e' il caso normale e la pagina di sempre.
 */
public record WeekAtAGlance(List<Day> days, CycleWeek cycle) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public WeekAtAGlance {
        days = days == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(days));
    }

    /**
     * Sette colonne e nessun blocco, che e' come questa settimana e' nata e come resta per chi non
     * sta preparando una gara.
     *
     * <p>Un costruttore in piu' invece di un parametro in piu' ovunque: la settimana si costruisce
     * leggendo le sedute, e chi la costruisce non sa niente di cicli — esattamente come non sa
     * niente delle date segnate, che infatti arrivano dopo con {@code withEvents}.
     */
    public WeekAtAGlance(List<Day> days) {
        this(days, null);
    }

    /**
     * What became of a day.
     *
     * <p>One mark per day, not one per session — reported, and the report was blunt: "la spunta deve
     * essere una sola non una per ogni attività". A column forty pixels wide with three ticks stacked
     * in it is not a summary of a day, it is a list with no room to be one, and it made a Wednesday
     * with a gym session recorded twice look like two different failures.
     */
    public enum State {
        /** Something was trained. A tick. */
        DONE,
        /** Something was planned, the day is spent, and it did not happen. A cross. */
        MISSED,
        /** Planned, and the day is still ahead. */
        AHEAD,
        /** Nothing planned and nothing done. */
        REST
    }

    /**
     * One discipline on a day, and whether it happened.
     *
     * <p>The day carries one mark and it always will - a column forty pixels wide has room for one.
     * But one mark cannot answer the question an athlete actually asks of a day with three things
     * written on it, and the question arrived in exactly those words: <em>"venerdì avevo in
     * programma corda ma ho fatto palestra e camminata, lui le ha rilevate correttamente ma mi
     * spunta la corsa anche come fatta, quando non l'ho fatta."</em> He was right. The day was a
     * day that happened, so it took a tick, and under the tick sat three names with nothing to tell
     * them apart - two done and one not.
     *
     * <p>So the mark stays one per day and the names carry their own fate: the ones that did not
     * happen are struck through. Nothing is added to the column, and the day stops claiming credit
     * for a session that never took place.
     *
     * @param name   the discipline's message suffix, so the template names it in the athlete's
     *               language rather than the database's
     * @param missed true when this discipline was planned for the day and did not happen - skipped
     *               on purpose, or the day went by without it. A discipline still ahead is not
     *               missed: there is nothing to strike through yet
     * @param done   true quando e' stata davvero fatta. <b>Non e' il contrario di {@code missed}</b>,
     *               ed e' il motivo per cui sono due campi e non uno: una disciplina di giovedi' non
     *               e' saltata e non e' fatta, e' ancora da venire. Serve alla spunta - <i>"tutte le
     *               attivita' svolte devono avere spunta"</i> - che su una seduta futura sarebbe
     *               l'applicazione che si prende un allenamento che non e' successo
     *
     * <p><b>I chilometri non ci sono piu'.</b> C'erano, e chiesti: <i>"nelle corse ci va messo quanti
     * km sono previsti"</i> - perche' allora la colonna portava il NOME della disciplina, e "Corsa"
     * il martedi' e "Corsa" la domenica erano la stessa parola per sette chilometri e ventuno. Poi la
     * colonna e' diventata una sagoma dentro un cerchio, la cifra non disambiguava piu' niente, ed e'
     * stata tolta: <i>"togli km e minuti da sotto le attivita' nella settimana rapida, quelle info le
     * vede direttamente dall'ultima attivita' o dallo storico"</i>. La striscia dice COSA e SE, non
     * QUANTO.
     */
    public record Sport(String name, boolean missed, boolean done) {
    }

    /**
     * One column: a day, one mark, and what the day was for.
     *
     * @param sports the disciplines on the day, in the athlete's own words and each named once. A
     *     day with two gym sessions on it is still a day of "pesi": the strip answers what the day
     *     was for, and the count belongs to the history card that has room for it
     */
    public record Day(LocalDate day, List<Sport> sports, State state,
            List<AthleteEventView> events, List<String> skipNotes, java.util.Set<java.util.UUID> racesRun) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Day {
            events = events == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(events));
            racesRun = racesRun == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(racesRun));
            skipNotes = skipNotes == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(skipNotes));
            sports = sports == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sports));
        }

        /** Una colonna senza gare corse: la settimana prima che le date le attacchi {@link WeekAtAGlance#withEvents}. */
        public Day(LocalDate day, List<Sport> sports, State state, List<AthleteEventView> events, List<String> skipNotes) {
            this(day, sports, state, events, skipNotes, java.util.Set.of());
        }

        /**
         * Se su questo giorno una gara è stata corsa: una corsa registrata è la sua (01/11). Il cerchio la dice fatta con la
         * bandierina, e la sua disciplina non si ripete sotto come una data ancora da arrivare.
         */
        public boolean raceRun() {
            return events.stream().anyMatch(this::ran);
        }

        /** Se questa data del giorno è una gara già corsa. */
        public boolean ran(AthleteEventView event) {
            return racesRun.contains(event.id());
        }

        /** Una colonna senza le parole di una seduta saltata, com'era prima di V129. */
        public Day(LocalDate day, List<Sport> sports, State state, List<AthleteEventView> events) {
            this(day, sports, state, events, List.of());
        }

        /**
         * Una colonna senza date segnate, che e' il caso normale.
         *
         * <p>Le date le attacca {@link WeekAtAGlance#withEvents(List)} dopo, e non il servizio che
         * costruisce la settimana: leggere gli eventi la' dentro vorrebbe dire un secondo giro nel
         * database per una cosa che la home ha gia' in mano, e legherebbe l'agenda al calendario per
         * un contorno colorato. Chi compone le due cose e' il controller, che possiede tutte e due.
         */
        public Day(LocalDate day, List<Sport> sports, State state) {
            this(day, sports, state, List.of());
        }

        /** Se su questo giorno c'e' una data segnata: una gara, un test, un rientro, un intervento. */
        public boolean hasEvent() {
            return !events.isEmpty();
        }

        /**
         * Se fra le date di questo giorno c'e' un test: il suo segno ha il colore dell'angolo della carta del test (06/11,
         * Davide: «icona del test nella griglia settimanale deve essere dello stesso colore dell'angolo della card»).
         */
        public boolean hasTest() {
            return events.stream().anyMatch(event -> event.kind() == app.myono.model.EventKind.TEST);
        }

        /**
         * Se la disciplina del cerchio è quella di un test del giorno: la seduta è il test, e il cerchio disegna il test - la
         * sagoma nel giallo della sua carta - al posto dell'allenamento (06/11, Davide: <i>«nei giorni di test deve vedersi
         * solo icona del test che sostituisce quella allenamento»</i>).
         */
        public boolean primaryIsTest() {
            Sport first = primary();
            return first != null && events.stream().anyMatch(event -> event.kind() == app.myono.model.EventKind.TEST
                    && first.name().equals(event.sportSuffix()));
        }

        /**
         * Se questa data è un test della disciplina di una seduta del giorno: la sua sagoma non si ripete sotto il cerchio,
         * perché la seduta è il test (06/11).
         */
        public boolean coveredByTest(AthleteEventView event) {
            if (event.kind() != app.myono.model.EventKind.TEST || event.sportSuffix() == null) {
                return false;
            }
            AthleteEventView alone = soloTest();
            return sports.stream().anyMatch(sport -> sport.name().equals(event.sportSuffix()))
                    || alone != null && alone.id().equals(event.id());
        }

        /**
         * Il test di un giorno senza sedute, con la sua disciplina, o null: il cerchio lo disegna al posto del numero del giorno
         * (06/11, Davide: «Anche le icone dei test devono sostituire i numeri dei giorni»). Il primo, se sono due.
         */
        public AthleteEventView soloTest() {
            return !sports.isEmpty() ? null : events.stream()
                    .filter(event -> event.kind() == app.myono.model.EventKind.TEST && event.sportSuffix() != null)
                    .findFirst().orElse(null);
        }

        /**
         * The race of a day with no sessions and no test, with its discipline, or null: the circle draws it in place of the day's
         * number, like a test (18/12, Luca: «icona della gara deve stare al posto della data nella settimana come le altre, non
         * sotto»). The first, if there are two.
         */
        public AthleteEventView soloRace() {
            return !sports.isEmpty() || soloTest() != null ? null : events.stream()
                    .filter(event -> event.kind() == app.myono.model.EventKind.RACE && event.sportSuffix() != null)
                    .findFirst().orElse(null);
        }

        /** Whether this date is already drawn in the circle (a test, or a race alone on its day): it is not repeated under it. */
        public boolean inTheCircle(AthleteEventView event) {
            AthleteEventView race = soloRace();
            return coveredByTest(event) || race != null && race.id().equals(event.id());
        }

        /** Se fra le date del giorno c'è una gara: il suo segno ha il rosso del triangolo della carta della gara (06/11). */
        public boolean hasRace() {
            return events.stream().anyMatch(event -> event.kind() == app.myono.model.EventKind.RACE);
        }

        /**
         * Il numero del giorno nel mese, per il cerchio dei giorni senza niente in programma.
         *
         * <p><b>Chiesto col campione davanti:</b> <i>"copiamo queste icone e il formato con giorno e
         * numero del giorno nel mese"</i>. Sette lettere in cima - L M M G V S D - dicono che giorno
         * della settimana e', e non dicono quale: aprendo la home di giovedi' si vedeva "GIO" e per
         * sapere se era il 10 o il 17 bisognava andare da un'altra parte. Il numero sta dov'e' libero,
         * cioe' dentro il cerchio dei giorni in cui non c'e' niente da disegnare.
         */
        public int dayNumber() {
            return day.getDayOfMonth();
        }

        /**
         * La disciplina che il cerchio disegna, o {@code null} quando non ce n'e' nessuna.
         *
         * <p>Una sola, ed e' la prima. Il cerchio e' grande come una spunta e non c'e' modo di
         * metterci due scarpe: le altre passano nella riga sotto il cerchio, con la loro sagoma.
         */
        public Sport primary() {
            return sports.isEmpty() ? null : sports.get(0);
        }

        /**
         * Le discipline oltre la prima: quelle che il cerchio non ha disegnato.
         *
         * <p><b>Esiste per un difetto visto sullo schermo:</b> <i>"non ha senso ripetere due volte
         * le stesse icone"</i>. Sotto il cerchio c'era una riga per ogni disciplina con i suoi
         * chilometri, icona compresa - quindi un martedi' di sola corsa disegnava la scarpa nel
         * cerchio e la stessa scarpa cinque pixel sotto, a due misure, per dire una cosa sola.
         *
         * <p>Adesso la divisione e' netta: il cerchio disegna la prima, e qui sotto passano solo le
         * altre. I chilometri della prima restano - il cerchio non puo' dirli - ma da soli, senza la
         * loro icona, perche' l'icona e' li' sopra.
         */
        public List<Sport> others() {
            return sports.size() <= 1 ? List.of() : sports.subList(1, sports.size());
        }

        public boolean isRest() {
            return state == State.REST;
        }

        public boolean isDone() {
            return state == State.DONE;
        }

        public boolean isToday(LocalDate today) {
            return day.equals(today);
        }

        public boolean isPast(LocalDate today) {
            return day.isBefore(today);
        }

        /** The modifier the column takes, straight from the state. */
        public String stateClass() {
            return "day-" + state.name().toLowerCase(Locale.ROOT);
        }

        /** "lun", "mar" — the athlete's own language, from their locale rather than message keys. */
        public String dayName(Locale locale) {
            return day.getDayOfWeek().getDisplayName(TextStyle.SHORT, locale);
        }
    }

    /** Il lunedi' di questa settimana, che e' anche la sua identita'. */
    public LocalDate monday() {
        return days.get(0).day();
    }

    /**
     * Quante settimane separa questa da quella di oggi: 0 questa, -1 la scorsa, +1 la prossima.
     *
     * <p>Contate in Java e non nel foglio, come ogni altra differenza fra due date qui dentro. La
     * pagina ne ha bisogno per scegliere come chiamarla, e "la settimana scorsa" e "fra due
     * settimane" sono la stessa sottrazione con due esiti diversi.
     */
    public long weeksFrom(LocalDate today) {
        return java.time.temporal.ChronoUnit.WEEKS.between(
                today.with(java.time.DayOfWeek.MONDAY), monday());
    }

    /**
     * "8 – 14 set", per le settimane che non hanno un nome.
     *
     * <p>Questa, la scorsa e la prossima si chiamano per nome, perche' e' cosi' che se ne parla.
     * Oltre, un nome non c'e' — "fra tre settimane" e' un conto da rifare ogni volta che si guarda -
     * e allora restano i giorni.
     */
    public String rangeLabel(Locale locale) {
        java.time.format.DateTimeFormatter day =
                java.time.format.DateTimeFormatter.ofPattern("d", locale);
        java.time.format.DateTimeFormatter dayMonth =
                java.time.format.DateTimeFormatter.ofPattern("d MMM", locale);
        LocalDate sunday = monday().plusDays(6);
        return (monday().getMonth() == sunday.getMonth()
                ? day.format(monday()) : dayMonth.format(monday()))
                + " – " + dayMonth.format(sunday);
    }

    /**
     * Nothing planned and nothing done: there is no week here to draw.
     *
     * <p>Read off the columns themselves rather than from a separate tally. It is the same
     * condition it always was — a day with nothing planned and nothing recorded is a REST column,
     * so seven of them is an empty week — and one fewer number that can fall out of step with what
     * is on screen.
     */
    public boolean isEmpty() {
        return days.stream().allMatch(day -> day.state() == State.REST);
    }

    /**
     * La stessa settimana, con le date segnate appoggiate sui giorni che le portano.
     *
     * <p><b>Chiesto guardando la striscia:</b> <i>"rendi evidente dove ho fissato un evento"</i>. Una
     * gara di domenica cambia il mercoledi' - e la striscia, che e' la prima cosa che si guarda
     * aprendo la home, non aveva modo di dirlo: sette colonne tutte uguali, e la gara visibile solo
     * scorrendo fino al riquadro delle date.
     *
     * <p>Composto qui e non dentro il servizio che costruisce la settimana. Quel servizio legge le
     * sedute; le date segnate sono un'altra tabella, che la home ha gia' letto per il suo riquadro.
     * Farle rileggere la' vorrebbe dire una seconda interrogazione per un contorno colorato, e
     * legherebbe l'agenda al calendario in un punto in cui non hanno niente da dirsi.
     *
     * <p>Una lista e non un evento solo: due gare nello stesso giorno sono rare e non impossibili, e
     * una colonna che ne mostrasse una sola sceglierebbe in silenzio quale.
     *
     * @param marked le date dell'atleta, di qualunque settimana: quelle fuori da questi sette giorni
     *     non trovano una colonna e semplicemente non compaiono
     */
    public WeekAtAGlance withEvents(List<AthleteEventView> marked) {
        return withEvents(marked, java.util.Set.of());
    }

    /**
     * Le date, e quali gare una corsa registrata ha già corso ({@code AthleteEventService.racesRun}, 01/11): in quel giorno
     * la disciplina della gara va nel cerchio, fatta, e la colonna non la mostra una seconda volta come una data da venire.
     */
    public WeekAtAGlance withEvents(List<AthleteEventView> marked, java.util.Set<java.util.UUID> racesRun) {
        if (marked == null || marked.isEmpty()) {
            return this;
        }
        java.util.Set<java.util.UUID> run = racesRun == null ? java.util.Set.of() : racesRun;
        return new WeekAtAGlance(days.stream()
                .map(day -> {
                    List<AthleteEventView> ofTheDay = marked.stream()
                            .filter(event -> event.eventOn().equals(day.day()))
                            .toList();
                    return new Day(day.day(), raceFirst(day.sports(), ofTheDay, run), day.state(), ofTheDay,
                            day.skipNotes(), run);
                })
                .toList(), cycle);
    }

    /** La disciplina di una gara corsa per prima, cioè nel cerchio: è la corsa che è stata la gara. */
    private static List<Sport> raceFirst(List<Sport> sports, List<AthleteEventView> ofTheDay,
            java.util.Set<java.util.UUID> run) {
        return ofTheDay.stream()
                .filter(event -> run.contains(event.id()) && event.sportSuffix() != null)
                .findFirst()
                .map(race -> {
                    List<Sport> ordered = new java.util.ArrayList<>(sports);
                    ordered.sort(java.util.Comparator.comparing(sport -> !sport.name().equals(race.sportSuffix())));
                    return List.copyOf(ordered);
                })
                .orElse(sports);
    }

    /**
     * Dove cade questa settimana dentro il blocco di preparazione, se ce n'e' uno.
     *
     * <p>Composta qui e non nel servizio che legge le sedute, per la stessa ragione di
     * {@code withEvents}: quel servizio legge una tabella, il blocco e' un conto su due date, e i due
     * non hanno niente da dirsi. La striscia mostra tre settimane e ognuna trova la propria, cosi'
     * scorrendo avanti si legge "settimana 5 di 12" senza che nessuno script debba aggiornarla.
     *
     * <p>Lista vuota, blocco assente, settimana fuori dal blocco: tre modi di non avere un'etichetta,
     * e tutti e tre portano allo stesso posto — la settimana di sempre, senza riga sopra.
     */
    public WeekAtAGlance inCycle(List<CycleWeek> block) {
        if (block == null || block.isEmpty() || days.isEmpty()) {
            return this;
        }
        LocalDate monday = monday();
        return block.stream()
                .filter(week -> week.monday().equals(monday))
                .findFirst()
                .map(week -> new WeekAtAGlance(days, week))
                .orElse(this);
    }

}
