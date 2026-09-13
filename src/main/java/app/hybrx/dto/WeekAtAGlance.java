package app.hybrx.dto;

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
 */
public record WeekAtAGlance(List<Day> days) {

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
     * @param km     the kilometres planned for it that day, already written the way the athlete
     *               writes them, or null where the plan carried no distance. Asked for looking at
     *               the strip: <i>"nelle corse ci va messo quanti km sono previsti"</i> - "Corsa" on
     *               a Tuesday and "Corsa" on a Sunday are the same word for seven kilometres and
     *               twenty-one, and the column had no way to tell them apart. Summed when a day
     *               carries two of the same discipline, because the column is one line per
     *               discipline and the athlete is going to run both of them
     */
    public record Sport(String name, boolean missed, java.math.BigDecimal km) {

        /** Nothing to print rather than an empty span: a session in minutes has no distance. */
        public boolean hasKm() {
            return km != null && km.signum() > 0;
        }

        /**
         * The figure, written the way the athlete writes distances everywhere else.
         *
         * <p>Formatted here rather than in the service because the athlete's language is a property
         * of the request, not of the week: the same seven columns are "7,5" for one of them and
         * "7.5" for another. It borrows {@link PlannedSessionView#kilometres} rather than rounding
         * again — one rule for "7" and "7,5", in one place.
         */
        public String kmLabel(Locale locale) {
            return PlannedSessionView.kilometres(km, locale);
        }
    }

    /**
     * One column: a day, one mark, and what the day was for.
     *
     * @param sports the disciplines on the day, in the athlete's own words and each named once. A
     *     day with two gym sessions on it is still a day of "pesi": the strip answers what the day
     *     was for, and the count belongs to the history card that has room for it
     */
    public record Day(LocalDate day, List<Sport> sports, State state,
            List<AthleteEventView> events) {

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
         * metterci due scarpe: le altre le annuncia {@link #hasMore()} con un puntino, e i
         * chilometri di ciascuna restano scritti sotto.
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

        /** Se il giorno ne porta piu' di una: il puntino nell'angolo del cerchio. */
        public boolean hasMore() {
            return !others().isEmpty();
        }

        public boolean isRest() {
            return state == State.REST;
        }

        public boolean isDone() {
            return state == State.DONE;
        }

        public boolean isMissed() {
            return state == State.MISSED;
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
        if (marked == null || marked.isEmpty()) {
            return this;
        }
        return new WeekAtAGlance(days.stream()
                .map(day -> new Day(day.day(), day.sports(), day.state(),
                        marked.stream()
                                .filter(event -> event.eventOn().equals(day.day()))
                                .toList()))
                .toList());
    }

}
