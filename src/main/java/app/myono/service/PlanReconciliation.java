package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.service.WeekRearranger.Session;
import app.myono.service.WeekRearranger.Weight;

/**
 * Il piano lungo comanda, e quando non si può si dice (fase B2, seconda parte: docs/lavoro/SETTIMANA-ADATTIVA.md §3.8; Luca,
 * 29/10: «Fai B2 seconda parte»).
 *
 * <p>Una responsabilità che nessuna classe aveva: <b>tenere il volume della settimana del piano, e quando una seduta chiave
 * non sta, dire di quanto manca e cosa si può fare</b>. {@link WeekRearranger} mette le sedute nei giorni e sceglie cosa
 * salta; qui si guarda la settimana che ne esce rispetto a quella che il piano chiedeva:
 *
 * <ul>
 *   <li><b>il volume si recupera</b>: i chilometri di un lento tolto o accorciato vanno, dove le regole lo permettono, sugli
 *       altri lenti del piano della settimana, ognuno al più del {@link #MOST_EXTRA} in più e solo nei minuti del suo giorno;
 *   <li><b>lo scarico non si tocca</b>: nelle settimane prima di una gara ({@link #TAPER_DAYS}) niente si allunga;
 *   <li><b>una seduta chiave che salta</b> (il lungo, le ripetute) apre «Il piano non torna»: il motivo in numeri («senza,
 *       arrivi a 24 km dei 42 che chiede il piano») e le soluzioni di un elenco chiuso, che Java calcola e l'atleta sceglie -
 *       spostarla, accorciarla, accettare la settimana più leggera, ripianificare il resto del blocco.
 * </ul>
 *
 * <p>Una soluzione che non tiene le regole non si propone mai: un giorno di riposo, un giorno senza il tempo, un giorno che ha
 * già una seduta, due giorni duri di fila. Pura come {@link WeekAdaptation}: niente database, niente atleta.
 */
final class PlanReconciliation {

    /**
     * Quanto si può allungare un lento per recuperare il volume perso: un quinto, la stessa misura del 20% in meno di un dolore
     * moderato, all'indietro. Proposta di Claude il 29/10, da rivedere con Davide: oltre, un lento smette di essere facile.
     */
    static final BigDecimal MOST_EXTRA = new BigDecimal("0.20");

    /**
     * Quanti giorni prima di una gara la settimana è dello scarico, e non si recupera niente: tre settimane, lo scarico più
     * lungo che i piani scrivono (la maratona, {@code Periodisation}). Per una mezza o un Hyrox è una settimana di prudenza in
     * più, e va bene: il volume perso a ridosso di una gara non si rimette.
     */
    static final int TAPER_DAYS = 21;

    /**
     * Quanto resta di una seduta chiave accorciata invece di saltare, il mattino: la metà, come il mock approvato da Luca il
     * 29/10 (il lungo da 18 a 9 km). Con la stanchezza il limite non è il tempo del giorno, è quanto si regge.
     */
    static final BigDecimal MORNING_KEEPS = new BigDecimal("0.5");

    /** Sotto questi chilometri una seduta accorciata non è più la seduta: non si propone. */
    static final BigDecimal LEAST_KM = new BigDecimal("3");

    /** Sotto questi minuti, lo stesso, per una seduta a tempo. */
    static final int LEAST_MINUTES = 20;

    private PlanReconciliation() {
    }

    // ---------- il volume ----------

    /** I chilometri di corsa di un elenco di sedute: il volume della settimana come lo conta un piano di corsa. */
    static BigDecimal runKm(List<Session> sessions) {
        return sessions.stream().filter(s -> s.sport() != null && s.sport().isRun() && s.km() != null).map(Session::km)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Se il giorno sta nello scarico di una gara: una gara fra il giorno e {@link #TAPER_DAYS} giorni dopo.
     *
     * @param races i giorni delle gare: quella del piano e quelle segnate
     */
    static boolean inTaper(LocalDate day, Set<LocalDate> races) {
        return races.stream().anyMatch(race -> !race.isBefore(day) && ChronoUnit.DAYS.between(day, race) <= TAPER_DAYS);
    }

    /**
     * Un lento allungato per recuperare il volume perso.
     *
     * @param minutes i minuti nuovi, in proporzione; null quando la seduta non ne aveva
     */
    record Extension(Session session, BigDecimal km, Integer minutes) {
    }

    /**
     * I lenti allungati per rimettere {@code lost} chilometri, in ordine di giorno, finché bastano.
     *
     * @param after   la settimana com'è dopo i cambiamenti: le sedute che restano, nei loro giorni nuovi
     * @param movable gli id che si possono toccare: le sedute di un piano ancora da fare, da oggi in poi, non già cambiate
     * @param minutes i minuti detti a parole per un giorno; un giorno che non c'è non ha limite
     */
    static List<Extension> recover(BigDecimal lost, List<Session> after, Set<UUID> movable,
            Map<LocalDate, Integer> minutes, Set<LocalDate> races) {
        List<Extension> extensions = new ArrayList<>();
        BigDecimal missing = lost;
        List<Session> easy = after.stream()
                .filter(s -> movable.contains(s.id()) && s.kind() == SessionKind.EASY_RUN && s.km() != null
                        && s.km().signum() > 0)
                .sorted(Comparator.comparing(Session::day))
                .toList();
        for (Session run : easy) {
            if (missing.signum() <= 0) {
                break;
            }
            if (inTaper(run.day(), races) || hardOn(after, run.day().plusDays(1))) {
                // Il giorno prima del lungo o delle ripetute un lento resta com'è: le gambe arrivano fresche.
                continue;
            }
            BigDecimal most = halfDown(run.km().multiply(BigDecimal.ONE.add(MOST_EXTRA)));
            BigDecimal longer = halfDown(run.km().add(missing)).min(most);
            if (longer.compareTo(run.km()) <= 0) {
                continue;
            }
            Integer newMinutes = run.minutes() == null ? null
                    : BigDecimal.valueOf(run.minutes()).multiply(longer).divide(run.km(), 0, RoundingMode.CEILING)
                            .intValue();
            Integer room = minutes.get(run.day());
            if (room != null && newMinutes != null && newMinutes > room) {
                continue;
            }
            extensions.add(new Extension(run, longer, newMinutes));
            missing = missing.subtract(longer.subtract(run.km()));
        }
        return extensions;
    }

    // ---------- «Il piano non torna» ----------

    /** Le soluzioni, in quest'ordine: l'elenco chiuso del piano (§3.8). */
    enum Kind {
        /** Un altro giorno della settimana, con il tempo e il posto. */
        MOVE,
        /**
         * Lo stesso, nel giorno accanto a un'attività uguale: «Sì, di fila», solo per chi ha scelto «Quando approvo io» in
         * «Organizza» (05/11, Luca: «La domanda, sì, di fila deve arrivare anche dal controllo del mattino»).
         */
        MOVE_IN_A_ROW,
        /** Più corta: oggi la metà (il mattino), o quanto ci sta nel giorno con più tempo (un giorno stretto a parole). */
        SHORTEN,
        /** La settimana più leggera, e il piano va avanti com'è. */
        ACCEPT,
        /** Il resto del blocco riscritto dalla settimana dopo, con la gara al suo posto. */
        REPLAN
    }

    /**
     * Una soluzione.
     *
     * @param day     il giorno dove va (MOVE) o dove si fa più corta (SHORTEN); null per le altre
     * @param km      i chilometri nuovi, per SHORTEN di una seduta con i chilometri
     * @param minutes i minuti nuovi, per SHORTEN di una seduta a tempo
     * @param room    i minuti del giorno, per dirlo («che ha 2 h»); null se il giorno non ha limite
     */
    record Solution(Kind kind, LocalDate day, BigDecimal km, Integer minutes, Integer room) {

        /** Come la pagina la manda indietro: un nome dell'elenco chiuso, mai un dato. */
        String code() {
            return kind.name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Se è una seduta chiave: quella che apre «Il piano non torna» quando salta. La gara non salta mai. */
    static boolean isKey(Session session) {
        return isKey(session.kind());
    }

    /** Se una seduta di questo tipo è chiave: il lungo e le ripetute. Una regola sola, anche per la carta in home. */
    static boolean isKey(SessionKind kind) {
        return kind == SessionKind.LONG_RUN || kind == SessionKind.QUALITY;
    }

    /**
     * Le soluzioni per una seduta chiave che salta.
     *
     * @param key        la seduta, com'era prima di saltare
     * @param after      la settimana senza di lei
     * @param minutes    0 per un riposo, e i minuti detti a parole per un giorno; un giorno che non c'è non ha limite
     * @param firstDay   il primo giorno dove può andare
     * @param lastDay    l'ultimo, la domenica della settimana
     * @param halfToday  il mattino: accorciarla vuol dire farla oggi a metà, non cercarle un giorno
     * @param replan     se ripianificare il blocco si può (un piano scritto dal generatore, settimane perse più d'una)
     * @param races      i giorni delle gare segnate: non prendono la seduta chiave, né intera né accorciata (30/10, l'anteprima
     *                   di «Ripianifica» proponeva «Spostarlo a domenica» con la 10k di domenica)
     */
    static List<Solution> solutions(Session key, List<Session> after, Map<LocalDate, Integer> minutes, LocalDate firstDay,
            LocalDate lastDay, boolean halfToday, boolean replan, Set<LocalDate> races) {
        return solutions(key, after, minutes, firstDay, lastDay, halfToday, replan, races, Alike.FREE);
    }

    /**
     * Come l'atleta ha risposto a «Due attività uguali di fila» in «Organizza», per il giorno dove spostare la seduta chiave.
     * Il mattino lo guarda dal 05/11; l'anteprima di «Riorganizza» ancora no ({@link #FREE}), perché lì la regola
     * la tiene il riorganizzatore e la domanda è la loro.
     */
    enum Alike {
        /** «Si può», o non ha risposto: il giorno più vicino che la prende. */
        FREE,
        /** «Mai»: mai accanto a un'attività uguale. */
        APART,
        /** «Quando approvo io»: come «Mai», e il giorno accanto si propone a parte, «Sì, di fila». */
        ASKS
    }

    /** Le soluzioni, con la regola delle attività uguali di fila ({@link Alike}). */
    static List<Solution> solutions(Session key, List<Session> after, Map<LocalDate, Integer> minutes, LocalDate firstDay,
            LocalDate lastDay, boolean halfToday, boolean replan, Set<LocalDate> races, Alike alike) {
        // Per cercare un giorno libero un giorno di gara vale come un riposo: zero minuti per un'altra seduta.
        Map<LocalDate, Integer> room = new java.util.HashMap<>(minutes);
        races.forEach(day -> room.put(day, 0));
        minutes = room;
        List<Solution> found = new ArrayList<>();
        Optional<Solution> apart = moveTo(key, after, minutes, firstDay, lastDay, alike != Alike.FREE);
        apart.ifPresent(found::add);
        if (alike == Alike.ASKS) {
            // Il giorno che si sarebbe preso senza la regola, se è un altro: è accanto a un'attività uguale, e lo sceglie lui.
            moveTo(key, after, minutes, firstDay, lastDay, false)
                    .filter(near -> apart.isEmpty() || !near.day().equals(apart.get().day()))
                    .map(near -> new Solution(Kind.MOVE_IN_A_ROW, near.day(), null, null, near.room()))
                    .ifPresent(found::add);
        }
        (halfToday ? half(key) : shorterOn(key, after, minutes, firstDay, lastDay)).ifPresent(found::add);
        found.add(new Solution(Kind.ACCEPT, null, null, null, null));
        if (replan) {
            found.add(new Solution(Kind.REPLAN, null, null, null, null));
        }
        return found;
    }

    /** Il giorno più vicino dopo il suo, poi prima, che la prende intera. */
    private static Optional<Solution> moveTo(Session key, List<Session> after, Map<LocalDate, Integer> minutes,
            LocalDate firstDay, LocalDate lastDay, boolean apart) {
        return free(key, after, minutes, firstDay, lastDay).stream()
                .filter(day -> !day.equals(key.day()))
                .filter(day -> !apart || !(alikeOn(key, after, day.minusDays(1)) || alikeOn(key, after, day.plusDays(1))))
                .filter(day -> roomOn(minutes, day) == null || key.minutes() == null || roomOn(minutes, day) >= key.minutes())
                .min(Comparator.comparingLong((LocalDate day) -> Math.abs(ChronoUnit.DAYS.between(key.day(), day)))
                        .thenComparing(day -> day.isBefore(key.day())))
                .map(day -> new Solution(Kind.MOVE, day, null, null, roomOn(minutes, day)));
    }

    /** Oggi, la metà: il mattino, con la stanchezza. */
    private static Optional<Solution> half(Session key) {
        if (key.km() != null && key.km().signum() > 0) {
            BigDecimal km = halfDown(key.km().multiply(MORNING_KEEPS));
            return km.compareTo(LEAST_KM) < 0 ? Optional.empty()
                    : Optional.of(new Solution(Kind.SHORTEN, key.day(), km, null, null));
        }
        if (key.minutes() != null) {
            int min = key.minutes() / 2;
            return min < LEAST_MINUTES ? Optional.empty()
                    : Optional.of(new Solution(Kind.SHORTEN, key.day(), null, min, null));
        }
        return Optional.empty();
    }

    /**
     * Quanto ci sta nel giorno libero con più tempo, in proporzione ai minuti: la seduta che non stava in nessun giorno, fatta
     * più corta - il suo giorno compreso, se non è un riposo. Senza i minuti della seduta non si sa quanto ci starebbe, e non
     * si propone.
     */
    private static Optional<Solution> shorterOn(Session key, List<Session> after, Map<LocalDate, Integer> minutes,
            LocalDate firstDay, LocalDate lastDay) {
        if (key.minutes() == null || key.minutes() <= 0) {
            return Optional.empty();
        }
        return free(key, after, minutes, firstDay, lastDay).stream()
                .filter(day -> roomOn(minutes, day) != null && roomOn(minutes, day) < key.minutes())
                .max(Comparator.comparingInt((LocalDate day) -> roomOn(minutes, day))
                        .thenComparing(day -> -Math.abs(ChronoUnit.DAYS.between(key.day(), day))))
                .flatMap(day -> {
                    int room = roomOn(minutes, day);
                    if (key.km() != null && key.km().signum() > 0) {
                        BigDecimal km = halfDown(key.km().multiply(BigDecimal.valueOf(room))
                                .divide(BigDecimal.valueOf(key.minutes()), 2, RoundingMode.FLOOR));
                        return km.compareTo(LEAST_KM) < 0 ? Optional.empty()
                                : Optional.of(new Solution(Kind.SHORTEN, day, km, null, room));
                    }
                    return room < LEAST_MINUTES ? Optional.empty()
                            : Optional.of(new Solution(Kind.SHORTEN, day, null, room, room));
                });
    }

    // ---------- a parole ----------

    /**
     * Il riquadro, a parole: il motivo con i numeri della settimana e una frase per soluzione. Le frasi sono di Java, mai del
     * modello: è un elenco chiuso, e la pagina rimanda solo il codice.
     *
     * @param asks    i chilometri di corsa che il piano chiede alla settimana
     * @param without quelli che restano senza la seduta chiave
     */
    static app.myono.dto.PlanConflict conflict(Session key, BigDecimal asks, BigDecimal without, List<Solution> solutions,
            org.springframework.context.MessageSource messages, java.util.Locale locale) {
        String kind = key.kind().name();
        // I km si dicono solo se mancano (02/11): ripresi tutti sui lenti, «arrivi a 28,5 km, e il piano ne chiede 28,5» non
        // diceva niente. Allora resta la frase senza numeri: la seduta chiave conta lo stesso.
        // Una seduta già saltata (M1b, 02/11) lo dice con il suo giorno, e si rifà invece di spostarsi.
        String skipped = key.open() ? "" : "skipped.";
        Object[] dayOf = {dayName(key.day(), locale)};
        String why = !key.open()
                ? (asks.signum() > 0 && key.km() != null && without.compareTo(asks) < 0
                        ? messages.getMessage("conflict.why.skipped.km." + kind, new Object[] {dayOf[0],
                                app.myono.dto.PlannedSessionView.kilometres(without, locale),
                                app.myono.dto.PlannedSessionView.kilometres(asks, locale)}, locale)
                        : messages.getMessage("conflict.why.skipped." + kind, dayOf, locale))
                : asks.signum() > 0 && key.km() != null && without.compareTo(asks) < 0
                ? messages.getMessage("conflict.why.km." + kind, new Object[] {
                        app.myono.dto.PlannedSessionView.kilometres(without, locale),
                        app.myono.dto.PlannedSessionView.kilometres(asks, locale)}, locale)
                : messages.getMessage("conflict.why." + kind, null, locale);
        List<app.myono.dto.PlanConflict.Option> options = new ArrayList<>();
        for (Solution solution : solutions) {
            String room = solution.room() == null ? ""
                    : messages.getMessage("conflict.room", new Object[] {app.myono.dto.AdaptedWeek.longLabel(solution.room())},
                            locale);
            String text = switch (solution.kind()) {
                case MOVE -> messages.getMessage("conflict." + (skipped.isEmpty() ? "move." : "redo.") + kind,
                        new Object[] {dayName(solution.day(), locale), room}, locale);
                case MOVE_IN_A_ROW -> messages.getMessage("conflict.inARow." + (skipped.isEmpty() ? "move." : "redo.") + kind,
                        new Object[] {dayName(solution.day(), locale), room}, locale);
                case SHORTEN -> messages.getMessage("conflict.shorten." + kind, new Object[] {
                        new app.myono.dto.AdaptedWeek.Item(key.sport(), solution.km(), solution.minutes(), null, false,
                                false).label(locale),
                        solution.day().equals(key.day()) && solution.room() == null
                                ? messages.getMessage("conflict.today", null, locale)
                                : messages.getMessage("conflict.day", new Object[] {dayName(solution.day(), locale)}, locale),
                        room}, locale);
                case ACCEPT -> messages.getMessage("conflict.accept", null, locale);
                case REPLAN -> messages.getMessage("conflict.replan", null, locale);
            };
            options.add(new app.myono.dto.PlanConflict.Option(solution.code(), text));
        }
        return new app.myono.dto.PlanConflict(why, options);
    }

    private static String dayName(LocalDate day, java.util.Locale locale) {
        return day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale);
    }

    /** La soluzione con quel codice, se è ancora fra quelle che valgono: la pagina rimanda un nome, mai un giorno o un numero. */
    static Optional<Solution> chosen(List<Solution> solutions, String code) {
        return code == null ? Optional.empty()
                : solutions.stream().filter(solution -> solution.code().equals(code)).findFirst();
    }

    /**
     * I passi di una soluzione, al posto del {@code DROP} della seduta chiave: spostarla, accorciarla (anche in un altro
     * giorno), o lasciarla saltare - per accettare la settimana più leggera e per ripianificare, che riscrive le settimane dopo.
     */
    static List<WeekRearrangementService.Step> stepsOf(Session key, Solution solution) {
        String day = key.day().toString();
        if (!key.open()) {
            // Già saltata (M1b, 02/11): rifarla la riapre nel giorno nuovo; lasciarla la segna ripresa, e non si chiede più.
            return List.of(solution.kind() == Kind.MOVE || solution.kind() == Kind.MOVE_IN_A_ROW
                    ? new WeekRearrangementService.Step("REOPEN", key.id(), day, key.km(), solution.day().toString(), null)
                    : new WeekRearrangementService.Step("RECOVERED", key.id(), day, null, null, null));
        }
        return switch (solution.kind()) {
            case MOVE, MOVE_IN_A_ROW -> List.of(new WeekRearrangementService.Step("MOVE", key.id(), day, key.km(),
                    solution.day().toString(), null));
            case SHORTEN -> {
                List<WeekRearrangementService.Step> steps = new ArrayList<>();
                if (!solution.day().equals(key.day())) {
                    steps.add(new WeekRearrangementService.Step("MOVE", key.id(), day, key.km(), solution.day().toString(),
                            null));
                }
                steps.add(solution.km() != null
                        ? new WeekRearrangementService.Step("SHORTEN", key.id(), day, key.km(), null, solution.km())
                        : WeekRearrangementService.Step.minutes("SHORTEN_MIN", key.id(), day, key.minutes(),
                                solution.minutes()));
                yield steps;
            }
            case ACCEPT, REPLAN -> List.of(new WeekRearrangementService.Step("DROP", key.id(), day, key.km(), null, null));
        };
    }

    /**
     * I giorni dove la seduta può stare senza rompere una regola: non un riposo, senza un'altra seduta, e senza una seduta
     * dura il giorno prima o il giorno dopo. Il suo giorno compreso: per spostarla lo toglie chi chiama.
     */
    private static List<LocalDate> free(Session key, List<Session> after, Map<LocalDate, Integer> minutes,
            LocalDate firstDay, LocalDate lastDay) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate day = firstDay; !day.isAfter(lastDay); day = day.plusDays(1)) {
            Integer room = roomOn(minutes, day);
            if (room != null && room == 0) {
                continue;
            }
            LocalDate on = day;
            boolean busy = after.stream().anyMatch(s -> !s.id().equals(key.id()) && s.day().equals(on));
            if (!busy && !hardOn(after, day.minusDays(1)) && !hardOn(after, day.plusDays(1))) {
                days.add(day);
            }
        }
        return days;
    }

    /** Un'attività uguale alla seduta chiave quel giorno: lo stesso sport, non una camminata (la regola del riorganizzatore). */
    private static boolean alikeOn(Session key, List<Session> week, LocalDate day) {
        return week.stream().anyMatch(s -> !s.id().equals(key.id()) && s.day().equals(day) && s.sport() == key.sport()
                && s.weight() != Weight.LIGHT);
    }

    private static boolean hardOn(List<Session> week, LocalDate day) {
        return week.stream().anyMatch(s -> s.day().equals(day)
                && (s.weight() == Weight.HARD || s.weight() == Weight.RACE));
    }

    private static Integer roomOn(Map<LocalDate, Integer> minutes, LocalDate day) {
        return minutes.get(day);
    }

    /** In giù al mezzo chilometro, come {@code PainAdaptation.reduced}. */
    static BigDecimal halfDown(BigDecimal km) {
        return km.multiply(BigDecimal.TWO).setScale(0, RoundingMode.FLOOR).divide(BigDecimal.TWO, 1, RoundingMode.UNNECESSARY);
    }
}
