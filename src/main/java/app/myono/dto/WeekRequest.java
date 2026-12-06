package app.myono.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import app.myono.model.SportType;

/**
 * Quello che l'atleta ha chiesto per la settimana, scritto a parole in «Ripianifica la settimana» (Luca, 30/10) e letto in un
 * elenco chiuso: i giorni in cui non può, le sedute da mettere in un giorno preciso, i giorni con meno tempo. Lo stesso
 * vocabolario dello strumento del coach in chat ({@code proposeWeekRearrangement}), con più sedute e i minuti. Il calendario
 * lo calcola {@code WeekRearranger}: questa è solo la domanda.
 *
 * @param cannot  i giorni in cui non si allena
 * @param moves   le sedute da mettere in un giorno preciso, ognuna con il suo giorno (Luca, 30/10: «Ripianifica deve
 *                spostare anche più sedute alla volta»; fino ad allora una sola)
 * @param minutes i giorni con meno tempo, detti a parole («venerdì ho mezz'ora»), in minuti
 * @param handMoved la risposta a «Hai spostato manualmente delle sedute» (Luca, 30/10): null finché non è stata chiesta, vero
 *                  per «Spostale», falso per «Lasciale così» - e allora le sedute spostate a mano restano ferme, tranne
 *                  quelle che la richiesta nomina
 * @param doubles   la risposta a «Per non far saltare delle sedute dovrei metterne due nello stesso giorno» (Luca, 02/11): null
 *                  finché non è stata chiesta, vero per «Due nello stesso giorno», falso per «Lascia saltare». Senza il vero il
 *                  riorganizzatore non affianca mai due sedute
 * @param tests     i test segnati da mettere in un altro giorno, ognuno con il suo giorno (Luca, 04/11: «Metti palestra
 *                  venerdì, test corsa sabato e easy run domenica», e il test dei 5 km restava mercoledì: è una data segnata,
 *                  non una seduta, e la richiesta non sapeva nominarlo)
 * @param alike     la risposta a «Per non far saltare una seduta metterei due attività uguali di fila» (05/11, per chi ha
 *                  scelto «Quando approvo io»): null finché non è stata chiesta, vero «Sì, di fila», falso «Lascia saltare»
 * @param off       i giorni in cui non vuole una disciplina, con le discipline (Luca, 08/11: «Domenica niente palestra», e
 *                  la pagina rispondeva «Non ho capito cosa cambiare»: l'elenco sapeva dire un giorno senza allenamenti, non
 *                  un giorno senza palestra). Le sedute di quello sport se ne vanno da quel giorno, e nessuna ci arriva
 * @param drops     le sedute da togliere dalla settimana (29/11, Luca: «Devo diminuire il volume della corsa, annulla una seduta
 *                  della settimana», e la pagina rispondeva «Non ho capito»): saltano, e si possono rimettere
 * @param easy      i giorni leggeri, senza sedute dure (29/11: «Domani donerò 500 ml di sangue», «domani devo essere fresco»):
 *                  le ripetute, il lungo e la corsa sotto fatica se ne vanno da lì, e nessuna ci arriva
 * @param why       perché la proposta è questa, in una o due frasi del coach nella lingua dell'atleta (29/11, Luca: «voglio che
 *                  il modello scriva la motivazione [...] in un piccolo box, facciamo capire che è intelligente»), già
 *                  controllata dal server; null quando non c'è
 * @param missing   le discipline volute in un giorno senza una seduta da metterci (06/12, Luca con la cattura: «lunedì,
 *                  mercoledì e venerdì corsa» con una corsa sola in settimana): la richiesta non le aggiunge, l'anteprima lo
 *                  dice. Le sedute che ci vanno sono in {@code moves}, scelte da Java ({@code WeekRequestReader})
 */
public record WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes,
        Boolean handMoved, Boolean doubles, Map<UUID, LocalDate> tests, Boolean alike,
        Map<LocalDate, Set<SportType>> off, Set<UUID> drops, Set<LocalDate> easy, String why, List<Missing> missing) {

    /**
     * Una disciplina voluta in un giorno, senza una seduta di quella disciplina da metterci (06/12).
     *
     * @param day   il giorno
     * @param sport la disciplina
     */
    public record Missing(LocalDate day, SportType sport) {

        /** Il giorno, con la maiuscola: «Lunedì». */
        public String dayName(java.util.Locale locale) {
            String name = day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale);
            return name.substring(0, 1).toUpperCase(locale) + name.substring(1);
        }

        /** La chiave del nome della disciplina, {@code sport.running}. */
        public String sportKey() {
            return "sport." + sport.id().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Quanto è lungo al più il perché: due frasi corte, il riquadro sopra l'anteprima. */
    public static final int WHY_MOST = 280;

    /** Pochi minuti non fanno un allenamento: sotto, il giorno vale come uno in cui non si può. */
    public static final int LEAST_MINUTES = 15;

    /** Un giorno intero, al più: il tetto che avevano i sette giorni degli orari fino al 13/11. */
    public static final int MOST_MINUTES = 600;

    public WeekRequest {
        cannot = cannot == null ? Set.of() : Set.copyOf(cannot);
        minutes = minutes == null ? Map.of() : Map.copyOf(minutes);
        moves = moves == null ? Map.of() : Map.copyOf(moves);
        tests = tests == null ? Map.of() : Map.copyOf(tests);
        Map<LocalDate, Set<SportType>> kept = new java.util.HashMap<>();
        if (off != null) {
            off.forEach((day, sports) -> {
                if (day != null && sports != null && !sports.isEmpty()) {
                    kept.put(day, Set.copyOf(sports));
                }
            });
        }
        off = Map.copyOf(kept);
        drops = drops == null ? Set.of() : Set.copyOf(drops);
        easy = easy == null ? Set.of() : Set.copyOf(easy);
        why = why == null || why.isBlank() ? null : why.strip().length() > WHY_MOST ? why.strip().substring(0, WHY_MOST)
                : why.strip();
        missing = missing == null ? List.of() : List.copyOf(missing);
    }

    /** Senza le discipline che mancano: com'era fino al 06/12. */
    public WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes,
            Boolean handMoved, Boolean doubles, Map<UUID, LocalDate> tests, Boolean alike,
            Map<LocalDate, Set<SportType>> off, Set<UUID> drops, Set<LocalDate> easy, String why) {
        this(cannot, moves, minutes, handMoved, doubles, tests, alike, off, drops, easy, why, List.of());
    }

    /** Senza sedute da togliere, giorni leggeri e perché: com'era fino al 29/11. */
    public WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes,
            Boolean handMoved, Boolean doubles, Map<UUID, LocalDate> tests, Boolean alike,
            Map<LocalDate, Set<SportType>> off) {
        this(cannot, moves, minutes, handMoved, doubles, tests, alike, off, Set.of(), Set.of(), null);
    }

    /** Senza i giorni senza una disciplina: com'era fino al 08/11. */
    public WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes,
            Boolean handMoved, Boolean doubles, Map<UUID, LocalDate> tests, Boolean alike) {
        this(cannot, moves, minutes, handMoved, doubles, tests, alike, Map.of());
    }

    /** Senza test da spostare. */
    public WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes,
            Boolean handMoved, Boolean doubles) {
        this(cannot, moves, minutes, handMoved, doubles, Map.of(), null);
    }

    /** Prima della domanda sulle attività uguali di fila. */
    public WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes,
            Boolean handMoved, Boolean doubles, Map<UUID, LocalDate> tests) {
        this(cannot, moves, minutes, handMoved, doubles, tests, null);
    }

    /** Prima della domanda sulle sedute spostate a mano. */
    public WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes) {
        this(cannot, moves, minutes, null, null);
    }

    /** Prima della domanda sulle due sedute nello stesso giorno. */
    public WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes,
            Boolean handMoved) {
        this(cannot, moves, minutes, handMoved, null);
    }

    /** La stessa richiesta con la risposta sulle sedute spostate a mano. */
    public WeekRequest answering(Boolean moveThem) {
        return new WeekRequest(cannot, moves, minutes, moveThem, doubles, tests, alike, off, drops, easy, why, missing);
    }

    /** La stessa richiesta con la risposta sulle due sedute nello stesso giorno. */
    public WeekRequest doubling(Boolean together) {
        return new WeekRequest(cannot, moves, minutes, handMoved, together, tests, alike, off, drops, easy, why, missing);
    }

    /** La stessa richiesta con la risposta sulle attività uguali di fila. */
    public WeekRequest allowingAlike(Boolean inARow) {
        return new WeekRequest(cannot, moves, minutes, handMoved, doubles, tests, inARow, off, drops, easy, why, missing);
    }

    /** Se l'atleta ha detto che stavolta due attività uguali possono stare di fila: «Sì, di fila». */
    public boolean allowsAlike() {
        return Boolean.TRUE.equals(alike);
    }

    /** Se l'atleta ha detto che due sedute nello stesso giorno vanno bene: «Due nello stesso giorno». */
    public boolean allowsDoubles() {
        return Boolean.TRUE.equals(doubles);
    }

    /** Se le sedute spostate a mano restano dove sono: «Lasciale così». */
    public boolean keepsTheHandMoved() {
        return Boolean.FALSE.equals(handMoved);
    }

    /** Se chiede di mettere questa seduta in un giorno preciso. */
    public boolean asksToMove(UUID session) {
        return moves.containsKey(session);
    }

    /** La stessa richiesta con i test da spostare. */
    public WeekRequest movingTests(Map<UUID, LocalDate> which) {
        return new WeekRequest(cannot, moves, minutes, handMoved, doubles, which, alike, off, drops, easy, why, missing);
    }

    /** La stessa richiesta con altre sedute da mettere in un giorno: quelle dei test spostati, che vanno con loro. */
    public WeekRequest moving(Map<UUID, LocalDate> sessions) {
        return new WeekRequest(cannot, sessions, minutes, handMoved, doubles, tests, alike, off, drops, easy, why, missing);
    }

    /** La stessa richiesta con i giorni senza una disciplina. */
    public WeekRequest keepingOff(Map<LocalDate, Set<SportType>> days) {
        return new WeekRequest(cannot, moves, minutes, handMoved, doubles, tests, alike, days, drops, easy, why, missing);
    }

    /** Se in quel giorno non vuole quella disciplina. */
    public boolean keepsOff(LocalDate day, SportType sport) {
        return sport != null && off.getOrDefault(day, Set.of()).contains(sport);
    }

    /** La stessa richiesta con le sedute da togliere, i giorni leggeri e il perché (29/11). */
    public WeekRequest dropping(Set<UUID> sessions, Set<LocalDate> light, String because) {
        return new WeekRequest(cannot, moves, minutes, handMoved, doubles, tests, alike, off, sessions, light, because, missing);
    }

    /** Se chiede di togliere questa seduta. */
    public boolean asksToDrop(UUID session) {
        return drops.contains(session);
    }

    /** La stessa richiesta con le discipline volute che non hanno una seduta da metterci (06/12). */
    public WeekRequest lacking(List<Missing> which) {
        return new WeekRequest(cannot, moves, minutes, handMoved, doubles, tests, alike, off, drops, easy, why, which);
    }

    /**
     * Se chiede qualcosa: senza, non c'è niente da ripianificare. Una disciplina voluta che non ha una seduta è una richiesta
     * anche lei: l'anteprima dice che manca, invece di «Non ho capito».
     */
    public boolean asksAnything() {
        return !cannot.isEmpty() || !moves.isEmpty() || !minutes.isEmpty() || !tests.isEmpty() || !off.isEmpty()
                || !drops.isEmpty() || !easy.isEmpty() || !missing.isEmpty();
    }
}
