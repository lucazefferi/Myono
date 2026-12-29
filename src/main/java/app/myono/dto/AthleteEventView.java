package app.myono.dto;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;

/**
 * Una data segnata, come la legge chi la guarda sulla home.
 *
 * <p>I giorni che mancano sono contati qui, in Java, non nel foglio: è la stessa regola che vale per
 * il prompt del coach — <i>non far ricavare un numero a chi legge</i> — e vale anche per una pagina,
 * perché Thymeleaf non sa sottrarre due date senza che qualcuno gli scriva l'espressione giusta, e
 * quell'espressione è il posto dove il fuso orario si perde.
 *
 * <p>{@code daysAway} è negativo per ciò che è già passato, zero per oggi. Il segno è l'unica cosa
 * che distingue <i>"fra tre giorni"</i> da <i>"tre giorni fa"</i>, ed è il verso che il coach aveva
 * sbagliato: la gara di ieri chiamata "in arrivo".
 */
public record AthleteEventView(UUID id, LocalDate eventOn, EventKind kind, String title,
        String note, app.myono.model.SportType sport, long daysAway,
        java.time.LocalTime startsAt, Short expectedMinutes,
        /** La corsa scelta dall'atleta per questa gara, o null (V133). */
        UUID activityId,
        /** Vero quando l'ha scelta l'atleta, anche «nessuna»; falso quando vale la regola automatica. */
        boolean activityChosen,
        /** Where it is and how long (29/12); never null. */
        RaceCourse course) {

    public AthleteEventView {
        course = course == null ? RaceCourse.NONE : course;
    }

    /** A date that says neither its place nor its length. */
    public AthleteEventView(UUID id, LocalDate eventOn, EventKind kind, String title, String note,
            app.myono.model.SportType sport, long daysAway, java.time.LocalTime startsAt, Short expectedMinutes,
            UUID activityId, boolean activityChosen) {
        this(id, eventOn, kind, title, note, sport, daysAway, startsAt, expectedMinutes, activityId, activityChosen, null);
    }

    /**
     * "20 SET 2026", e il mese scritto invece che numerato.
     *
     * <p><b>Chiesto cosi':</b> <i>"formato giorno (numero) mese (scritto OTT, DIC, MAR e cosi' via)
     * anno (numero)"</i>. Era {@code dd/MM/yyyy}, e tre numeri separati da barre si leggono solo
     * dopo aver deciso quale dei due primi e' il mese - una decisione che un'applicazione usata in
     * due lingue non puo' chiedere a chi guarda.
     *
     * <p>Il nome del mese viene dalla lingua dell'atleta, quindi il formato non e' fisso e il
     * formattatore nemmeno: sta in un metodo che prende la lingua, non in una costante.
     */
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy");

    /**
     * @param today il giorno dell'atleta, passato da fuori: questo record non sa dove si trova
     */
    public static AthleteEventView of(AthleteEvent event, LocalDate today) {
        return new AthleteEventView(event.getId(), event.getEventOn(), event.getKind(),
                event.getTitle(), event.getNote(), event.getSport(),
                ChronoUnit.DAYS.between(today, event.getEventOn()),
                event.getStartsAt(), event.getExpectedMinutes(),
                event.getActivityId(), event.isActivityChosen(), event.course());
    }

    /**
     * Le ore intere della durata prevista, per la casella delle ore del modulo che la corregge.
     *
     * <p>Il modulo chiede ore e minuti, e la colonna tiene minuti: il modulo di modifica li deve
     * rimettere dove l'atleta li aveva scritti, o correggere il titolo di una gara cancellava ora e
     * durata (scan S-147).
     */
    public Integer expectedHoursPart() {
        return expectedMinutes == null ? null : expectedMinutes / 60;
    }

    /** I minuti che restano oltre le ore intere, per la casella dei minuti dello stesso modulo. */
    public Integer expectedMinutesPart() {
        return expectedMinutes == null ? null : expectedMinutes % 60;
    }

    /**
     * Il suffisso della disciplina per l'icona, o {@code null} quando la data non ne ha una.
     *
     * <p>È quello che fa comparire la scarpa - nel colore della stella - sulla colonna della
     * domenica in cui c'è una gara di corsa. Il titolo lo direbbe meglio, ma "10k Manesseno" non sta
     * in una colonna da cinquanta pixel e una sagoma sì.
     */
    public String sportSuffix() {
        return sport == null ? null : sport.name().toLowerCase(Locale.ROOT);
    }

    /**
     * La foto della carta della prossima gara: la pista per una gara di corsa (03/11, Luca, scegliendo fra i mock: «per le
     * gare di corsa va bene la H»), le medaglie per le altre (01/11). I risultati da scrivere hanno sempre le medaglie, e non
     * passano di qui.
     */
    public String cardPhoto() {
        if (kind == EventKind.TEST) {
            // Un test ha la foto della sua disciplina, non le medaglie (03/11, Luca: «con stessa foto della disciplina»).
            return PlannedSessionView.photoOf(sport);
        }
        return sport == app.myono.model.SportType.RUNNING ? "race-run" : "race";
    }

    /**
     * "20 SET 2026". Per esteso l'anno, perché una gara può essere fra otto mesi.
     *
     * <p>Maiuscolo qui e non con {@code text-transform}: la stessa etichetta compare in due riquadri
     * con due voci tipografiche diverse, e la scelta di come si scrive una data non è una proprietà
     * del riquadro in cui capita di finire.
     *
     * <p>Il punto finale, dove la lingua lo mette, se ne va: <i>"OTT"</i> e <i>"OTT."</i> in due
     * righe incolonnate sono due larghezze diverse per la stessa cosa.
     *
     * @param locale la lingua dell'atleta, che è ciò che decide come si chiama il mese
     */
    public String dayLabel(Locale locale) {
        return DAY.withLocale(locale).format(eventOn).replace(".", "").toUpperCase(locale);
    }

    /** The day inside a sentence: «domenica 28 marzo» (the race a plan runs up to, 28/12). */
    public String dayInWords(Locale locale) {
        return DateTimeFormatter.ofPattern("EEEE d MMMM", locale).format(eventOn);
    }

    /**
     * Il giorno del mese, «12»: il numero grande della casella a sinistra della riga (mock 01).
     *
     * <p>In Java e non con {@code #temporals} per la stessa ragione di {@link #dayLabel}: in casa
     * le conversioni di una data si fanno qui, e la pagina riceve la risposta.
     */
    public String dayNumber() {
        return Days.number(eventOn);
    }

    /**
     * Il mese, «OTT», sotto il giorno nella stessa casella.
     *
     * <p>Lo stesso nome e la stessa grafia di {@link #dayLabel} — lingua dell'atleta, senza il
     * punto, maiuscolo — perche' la data intera sta nella stessa riga per chi legge con lo screen
     * reader, e due grafie dello stesso mese sulla stessa riga sarebbero due cose da leggere.
     *
     * @param locale la lingua dell'atleta, che decide come si chiama il mese
     */
    public String monthLabel(Locale locale) {
        return Days.month(eventOn, locale);
    }

    /**
     * L'anno, «2027», solo quando non e' quello di oggi; altrimenti {@code null}.
     *
     * <p>La casella dice giorno e mese, come il calendario del telefono. Per una data di
     * quest'anno basta; una gara a maggio dell'anno dopo, pero', con «12 MAG» da sola si leggerebbe
     * fra otto mesi o fra venti, e allora l'anno va nella casella, sotto il mese. L'oggi dell'atleta non
     * serve chiederlo: e' {@code eventOn} meno i giorni che mancano, contati quando la vista e'
     * nata.
     */
    public String yearLabel() {
        int year = eventOn.getYear();
        return year == eventOn.minusDays(daysAway).getYear() ? null : Integer.toString(year);
    }

    public boolean isPast() {
        return daysAway < 0;
    }

    public boolean isToday() {
        return daysAway == 0;
    }

    /**
     * E' gia' finita in questo momento: l'ora e la durata sono passate.
     *
     * <p>Serve alla gara di OGGI, l'unica per cui la data non basta a dirlo. La sera della gara la
     * home chiede «Com'e' andata?» ({@code RacesWaitingForAResult}, dalla fine della gara), e fino al
     * 26/09 la stessa gara, con il tempo gia' scritto, tornava fra le prossime con «oggi · Modifica»;
     * su {@code /programma} la sua riga non chiedeva il risultato finche' non diventava ieri.
     *
     * <p>Il conto e' quello dell'entita' ({@link AthleteEvent#endOf}), non un secondo: una fine
     * contata in due posti e' una fine che un giorno cade in due momenti diversi.
     *
     * @param moment il momento dell'atleta, nel suo fuso ({@code AthleteNow.moment()}); null vuol
     *     dire che non si sa, e allora non e' finita
     */
    public boolean hasEndedBy(java.time.LocalDateTime moment) {
        java.time.LocalDateTime end = AthleteEvent.endOf(kind, eventOn, startsAt, expectedMinutes);
        return end != null && moment != null && !end.isAfter(moment);
    }

    /**
     * Il giorno della settimana, in minuscolo come lo scrivono le carte delle sedute («giovedì»): in «In programma» un test o
     * una gara della settimana dicono «oggi», «domani» o il giorno, come la seduta accanto (09/11, Luca: «una diceva tra 1
     * giorni e l'altra domani, non va bene»).
     */
    public String dayName(java.util.Locale locale) {
        return eventOn.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale);
    }

    /** Entro la settimana: si dice con il giorno, non con «fra N giorni». */
    public boolean isThisWeek() {
        return daysAway >= 0 && daysAway < 7;
    }

    /** Quanti giorni, sempre positivi: il verso lo dice la chiave scelta, non il numero. */
    public long days() {
        return Math.abs(daysAway);
    }

    /**
     * La prossima data che deve ancora arrivare, oggi compreso, o {@code null} se non ce n'e'.
     *
     * <p>Sta qui e non nel controller perche' e' la stessa scelta in tre posti - la riga sotto la
     * striscia sulla home, la striscia stessa, il calendario del mese - e "la prossima" scritta tre
     * volte e' "la prossima" che un giorno vuol dire tre cose diverse. La home la chiede su una lista
     * gia' senza le gare di oggi finite ({@link #hasEndedBy}): quelle chiedono il risultato.
     *
     * <p>Oggi conta come prossima: il giorno della gara e' il giorno in cui il promemoria serve di
     * piu', e farlo sparire la mattina stessa sarebbe la stessa perdita del verso del tempo che
     * questa funzione e' nata per chiudere, dall'altro lato.
     *
     * <p><b>Una gara fissata vince sulla data piu' vicina</b> (07/11, Luca, con «Test dei 5 km · + altre 4» sulla Home: <i>«se
     * c'è una gara nel calendario fissata, quella pastiglia deve sempre mostrare la gara, il test è sotto a parte quando clicca
     * altri»</i>): la prossima e' la prima gara che deve arrivare, e solo senza gare la data piu' vicina.
     *
     * @param marked le date dell'atleta in ordine di giorno, come le restituisce il servizio
     */
    public static AthleteEventView nextOf(List<AthleteEventView> marked) {
        List<AthleteEventView> upcoming = upcomingOf(marked);
        return upcoming.isEmpty() ? null : upcoming.get(0);
    }

    /**
     * Tutte quelle che devono ancora arrivare: prima la gara piu' vicina, se c'e', poi le altre in ordine di giorno.
     *
     * <p><b>Chiesto cosi':</b> <i>"+ altre X in caso ci siano piu' eventi o gare programmati;
     * cliccando il + apre tutti gli eventi fissati uno sopra l'altro con lo stesso formato di quello
     * in homepage."</i> Il promemoria ne mostrava una sola - la prima - e chi ha una gara fra tre
     * settimane e un test fra cinque non aveva modo di saperlo senza aprire il calendario del mese.
     * Le altre stanno dietro a «+ altre N», sotto la prima, sotto la striscia della settimana.
     *
     * <p>Lo stesso filtro di {@link #nextOf}, e sta accanto a lui apposta: sono la stessa domanda -
     * "quali devono ancora arrivare" - e scritta due volte e' una domanda che un giorno da' due
     * risposte. {@code nextOf} e' la prima di questa lista, e lo dice un test.
     *
     * <p>La gara davanti (07/11, vedi {@link #nextOf}) sposta solo lei: le altre restano in ordine di giorno, cosi' la
     * prima gara e il primo test fra quelle di un tipo solo ({@link #raceCardOf}, {@link #testCardsOf}) non cambiano.
     */
    public static List<AthleteEventView> upcomingOf(List<AthleteEventView> marked) {
        if (marked == null) {
            return List.of();
        }
        List<AthleteEventView> ahead = marked.stream().filter(event -> !event.isPast()).toList();
        AthleteEventView race = ahead.stream().filter(event -> event.kind() == EventKind.RACE).findFirst().orElse(null);
        if (race == null || ahead.get(0) == race) {
            return ahead;
        }
        List<AthleteEventView> raceFirst = new java.util.ArrayList<>(ahead.size());
        raceFirst.add(race);
        ahead.stream().filter(event -> event != race).forEach(raceFirst::add);
        return List.copyOf(raceFirst);
    }

    /** Da quanti giorni prima la gara ha la sua carta sulla home (Luca, 03/10: «a partire da 7 giorni prima della gara»). */
    public static final int RACE_CARD_DAYS = 7;

    /**
     * La gara che ha la sua carta sulla home, o null: la prima gara fra oggi e {@link #RACE_CARD_DAYS} giorni.
     *
     * <p><b>Perche'</b> (Luca, 03/10, con la «10k Sestri Levante» il giorno dopo): la carta «In programma» apre il primo
     * giorno con una SEDUTA, e una gara e' una data segnata, non una seduta - la home saltava la gara e apriva la corsa di
     * lunedi'. <i>«Ho in programma una gara domani, dovrebbe venirmi mostrato con card dedicata e icona della gara»</i>.
     * Solo le gare: un test o un rientro restano righe di data. Dalla stessa lista delle prossime ({@link #upcomingOf}),
     * cosi' una gara di oggi gia' finita, che chiede il risultato, non ha piu' la carta.
     */
    public static AthleteEventView raceCardOf(List<AthleteEventView> ahead) {
        return upcomingOf(ahead).stream()
                .filter(event -> event.kind() == EventKind.RACE && event.daysAway() <= RACE_CARD_DAYS)
                .findFirst().orElse(null);
    }

    /**
     * Ogni test dei prossimi sette giorni, ognuno con la sua carta (06/11, Luca: «Test di corsa domani sta nella settimana
     * rapida ma non nelle card delle prossime sedute, perché? Risolvere»): con il test di forza oggi, il test dei 5 km di
     * domani non aveva carta, e il suo giorno era tolto dalle sedute perché la carta del test è lui. Al più tre.
     */
    public static List<AthleteEventView> testCardsOf(List<AthleteEventView> ahead) {
        return upcomingOf(ahead).stream()
                .filter(event -> event.kind() == EventKind.TEST && event.daysAway() <= RACE_CARD_DAYS)
                .limit(MOST_TEST_CARDS).toList();
    }

    /** Le carte dei test, al più: una settimana con piu' di tre test non ha bisogno di una carta per ognuno. */
    static final int MOST_TEST_CARDS = 3;

    /** «9:30»: l'ora della partenza come si legge, o null. In Java e non con {@code #temporals}, come {@link #dayLabel}. */
    public String startsAtLabel() {
        return startsAt == null ? null : startsAt.getHour() + ":" + String.format(Locale.ROOT, "%02d", startsAt.getMinute());
    }

}
