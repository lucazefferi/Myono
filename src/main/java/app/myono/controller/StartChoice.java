package app.myono.controller;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import app.myono.dto.AthleteNow;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.SportType;
import app.myono.service.LiveWorkoutService;

/**
 * «Scegli la scheda» (23/10, la soluzione A del mock di Luca): le discipline in pastiglie, le schede di ognuna, e il segno
 * di quella che tocca a lei. Prende il posto di «Che allenamento fai?» e delle pagine a cui portava - «Che disciplina
 * fai?» e le schede di uno sport -, che Luca ha chiesto di togliere: <i>«Questa pagina e le pagine intermedie che ottieni cliccando le varie voci
 * in questa pagina devono sparire»</i>. Un calcolo e basta, sulle letture del controller: si prova senza Spring.
 *
 * <p><b>Il segno di una scheda</b>: «Oggi» sulla scheda della seduta di oggi; se no, fra almeno due schede di una disciplina
 * senza GPS, «Tocca a lei» su quella fatta meno di recente - mai fatta prima di tutte -, e a pari merito sulla prima della
 * libreria. Niente e' gia' scelto, dal 26/10: la carta apre la scheda, e la si esegue da li' (Luca: «Voglio un mock per
 * togliere il bottone modifica, al click della card devo entrare e poterla eseguire»). Fino ad allora la pagina sceglieva
 * per INIZIA, con la penna accanto.
 *
 * <p><b>Le pastiglie</b> sono tutte le discipline delle schede, la bici, che di schede non ne ha ma si fa col GPS, e in fondo
 * «Altro sport» (08/11), che si scrive col suo nome e si fa a tempo: la
 * disciplina aperta per prima, perche' la pagina si apre con lei in vista (una fila che scorre nasce sul primo figlio, e a
 * rimetterla al posto giusto sarebbe uno script che misura); poi quelle che hanno schede, poi le altre, nell'ordine della
 * libreria.
 *
 * @param disciplines le discipline, nell'ordine delle pastiglie
 * @param open        quella aperta all'arrivo
 */
public record StartChoice(List<Discipline> disciplines, SportType open) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public StartChoice {
        disciplines = disciplines == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(disciplines));
    }

    /**
     * L'ordine delle pastiglie: quello della libreria, e in fondo «Altro sport» (senza schede, a tempo). La bici, dopo il trail
     * fino al 12/12, è uscita dalle scelte con il nuoto (Luca: «Nuoto bici escono dall'app»); un giro già salvato resta.
     */
    static final List<SportType> ORDER = order();

    private static List<SportType> order() {
        List<SportType> order = new ArrayList<>(TrainingPlanController.LIBRARY_ORDER);
        // In fondo, «Altro sport»: lo sport che l'app non ha, scritto dall'atleta e misurato a tempo (08/11, il motocross).
        order.add(SportType.OTHER);
        return List.copyOf(order);
    }

    /** Perche' una scheda porta un segno: la seduta di oggi, o tocca a lei. */
    public enum Mark {
        NONE, DUE, TODAY
    }

    /**
     * Una scheda della disciplina, la carta che la apre.
     *
     * @param daysAgo quanti giorni fa e' stata fatta l'ultima volta, nel giorno dell'atleta; {@code null} se mai
     */
    public record Option(TrainingPlanView plan, Integer daysAgo, Mark mark) {

        public boolean isDue() {
            return mark == Mark.DUE;
        }

        public boolean isToday() {
            return mark == Mark.TODAY;
        }
    }

    /**
     * Una disciplina, la sua pastiglia e quello che c'e' sotto.
     *
     * @param gps          se si fa anche senza scheda, col GPS del telefono (la prima carta)
     * @param schedulable  se ha schede, e quindi «+ Nuova scheda»: la bici no
     */
    public record Discipline(SportType sport, boolean gps, boolean schedulable, List<Option> plans) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Discipline {
            plans = plans == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(plans));
        }

        /** Niente da far partire: nessuna scheda, e niente GPS. Resta «+ Nuova scheda». */
        public boolean isEmpty() {
            return !gps && plans.isEmpty();
        }

        /**
         * Le schede scritte dall'atleta - a mano, copiate - nell'ordine della libreria (08/11, Luca: «metti una separazione
         * tra le schede create dall'utente e le schede create da Myono»). Dal 06/12 le fotografate stanno fra le
         * {@link #imported() importate}.
         */
        public List<Option> mine() {
            return plans.stream().filter(option -> !option.plan().myonoWrote() && !option.plan().imported()).toList();
        }

        /**
         * Le schede nate da una foto letta (06/12, V275; Luca: «suddivisione "creata da te" "creata da myono"
         * "importata"»), nell'ordine della libreria, sotto quelle di Myono. Quelle fotografate prima del
         * 06/12 non lo sapevano, e restano fra quelle dell'atleta.
         */
        public List<Option> imported() {
            return plans.stream().filter(option -> !option.plan().myonoWrote() && option.plan().imported()).toList();
        }

        /** Le schede scritte da Myono (V220), nell'ordine della libreria, sotto quelle dell'atleta. */
        public List<Option> fromMyono() {
            return plans.stream().filter(option -> option.plan().myonoWrote()).toList();
        }
    }

    /**
     * La scelta di un atleta adesso.
     *
     * @param library  le sue schede, nell'ordine della libreria
     * @param lastDone l'inizio della seduta finita piu' recente, per scheda
     * @param now      il suo giorno e il suo fuso
     * @param today    la seduta di oggi ancora da fare, o {@code null}
     * @param asked    la disciplina chiesta dall'indirizzo ({@code ?sport=}, da «Inizia l'attivita'» della home), o
     *                 {@code null}; un valore che non e' una disciplina della scelta non conta
     */
    public static StartChoice of(List<TrainingPlanView> library, Map<UUID, Instant> lastDone, AthleteNow now,
            PlannedSessionView today, String asked) {
        return of(library, lastDone, now, today, asked, Scope.ALL);
    }

    /**
     * Lo stesso, con le sole discipline di una voce del menu ({@link Scope}): la palestra, o tutte le altre.
     */
    public static StartChoice of(List<TrainingPlanView> library, Map<UUID, Instant> lastDone, AthleteNow now,
            PlannedSessionView today, String asked, Scope scope) {
        UUID todaysPlan = today != null && today.hasPlan() ? today.planId() : null;
        List<Discipline> all = new ArrayList<>();
        for (SportType sport : ORDER.stream().filter(scope::shows).toList()) {
            List<TrainingPlanView> mine = library.stream().filter(plan -> plan.sport() == sport).toList();
            all.add(discipline(sport, mine, lastDone, now, todaysPlan));
        }
        // Uno sport uscito dalle scelte (il nuoto, 12/12) con schede già salvate: la sua pastiglia resta, perché sono il solo
        // posto da cui una scheda si apre, si sposta e si cancella; senza «+ Nuova scheda» (forSchedules non lo ha più).
        // Senza schede sue non c'è. Trovato dalla revisione del ramo: un nuotatore apriva «Scegli la scheda» e non le vedeva.
        library.stream().map(TrainingPlanView::sport).distinct()
                .filter(sport -> !ORDER.contains(sport) && scope.shows(sport))
                .forEach(sport -> all.add(discipline(sport,
                        library.stream().filter(plan -> plan.sport() == sport).toList(), lastDone, now, todaysPlan)));
        SportType open = opened(all, today, todaysPlan, asked);
        List<Discipline> ordered = new ArrayList<>();
        all.stream().filter(one -> one.sport() == open).forEach(ordered::add);
        all.stream().filter(one -> one.sport() != open && !one.plans().isEmpty()).forEach(ordered::add);
        all.stream().filter(one -> one.sport() != open && one.plans().isEmpty()).forEach(ordered::add);
        return new StartChoice(List.copyOf(ordered), open);
    }

    private static Discipline discipline(SportType sport, List<TrainingPlanView> mine, Map<UUID, Instant> lastDone,
            AthleteNow now, UUID todaysPlan) {
        boolean gps = LiveWorkoutService.LIVE_SPORTS.contains(sport);
        // Tocca a lei: la meno recente, mai fatta prima di tutte; a pari merito la prima della libreria (min tiene la prima).
        // Una scheda vuota non si esegue («Esegui» la rimanda a se' stessa): a lei non tocca mai.
        Optional<TrainingPlanView> due = mine.stream().filter(plan -> !plan.isEmpty())
                .min(Comparator.comparing((TrainingPlanView plan) -> lastDone.get(plan.id()),
                        Comparator.nullsFirst(Comparator.naturalOrder())));
        Optional<TrainingPlanView> ofToday = mine.stream().filter(plan -> plan.id().equals(todaysPlan)).findFirst();
        // Fra almeno due: con una scheda sola non tocca a nessuna. Non dove c'e' la scheda di oggi, ne' col GPS, dove la
        // prima carta e' l'attivita' libera.
        UUID dueMarked = ofToday.isEmpty() && !gps && mine.size() > 1 ? due.map(TrainingPlanView::id).orElse(null) : null;
        List<Option> options = mine.stream().map(plan -> new Option(plan, daysAgo(lastDone.get(plan.id()), now),
                plan.id().equals(todaysPlan) ? Mark.TODAY : plan.id().equals(dueMarked) ? Mark.DUE : Mark.NONE))
                .toList();
        // «Altro» has its «+ Nuova scheda» since 12/12: the sport is written by hand on the next page.
        return new Discipline(sport, gps, SportType.forSchedules().contains(sport) || sport == SportType.OTHER, options);
    }

    /** Quanti giorni del calendario dell'atleta fa: oggi 0, ieri 1. Mai fatta, {@code null}. */
    static Integer daysAgo(Instant when, AthleteNow now) {
        if (when == null) {
            return null;
        }
        long days = ChronoUnit.DAYS.between(when.atZone(now.zone()).toLocalDate(), now.today());
        return (int) Math.max(0, days);
    }

    /**
     * Quali discipline mostra la pagina (06/11, Davide, sotto «Le tue schede» del menu: «Schede palestra: dedicato solo alla
     * palestra / Altre discipline: tutte le altre schede»). Dall'indirizzo, {@code ?schede=palestra} o {@code ?schede=altre};
     * senza, tutte, come «Inizia un allenamento» della Home. Un valore chiuso.
     */
    public enum Scope {
        ALL, GYM, OTHERS;

        public static Scope of(String asked) {
            return "palestra".equals(asked) ? GYM : "altre".equals(asked) ? OTHERS : ALL;
        }

        boolean shows(SportType sport) {
            return this == ALL || (this == GYM) == (sport == SportType.STRENGTH);
        }

        /** La seduta di oggi in cima alla pagina, se è di una disciplina della voce: un allenamento generico è palestra. */
        public boolean showsToday(SportType sport) {
            return shows(sport == SportType.TRAINING ? SportType.STRENGTH : sport);
        }
    }

    /**
     * The disciplines in the fixed order of the tiles on «Avvia un'attività» (14/12): the opened one does not jump first,
     * and a sport with saved schedules but out of the choices goes last.
     */
    public List<Discipline> tiles() {
        return disciplines.stream()
                .sorted(Comparator.comparingInt((Discipline one) -> ORDER.contains(one.sport())
                        ? ORDER.indexOf(one.sport()) : ORDER.size()))
                .toList();
    }

    /** The opened discipline: the only one «Scegli la scheda» shows since 14/12. */
    public Discipline opened() {
        return disciplines.stream().filter(one -> one.sport() == open).findFirst().orElse(disciplines.get(0));
    }

    /** Una disciplina sola (le schede di palestra): niente tessere, c'e' solo lei. */
    public boolean single() {
        return disciplines.size() == 1;
    }

    /** La disciplina aperta, fra quelle della voce del menu ({@link #openedAmongAll}). */
    private static SportType opened(List<Discipline> all, PlannedSessionView today, UUID todaysPlan, String asked) {
        SportType found = openedAmongAll(all, today, todaysPlan, asked);
        // Fra le discipline della voce del menu: la seduta di oggi di un'altra disciplina non apre una pastiglia che non c'e'.
        return all.stream().anyMatch(one -> one.sport() == found) ? found
                : all.stream().filter(one -> !one.plans().isEmpty()).map(Discipline::sport).findFirst()
                        .orElse(all.get(0).sport());
    }

    /**
     * La disciplina aperta all'arrivo: quella chiesta, quella della scheda di oggi, quella della seduta di oggi (la palestra
     * per un circuito, come le foto della home), la prima che ha schede, la corsa.
     */
    private static SportType openedAmongAll(List<Discipline> all, PlannedSessionView today, UUID todaysPlan,
            String asked) {
        Optional<SportType> wanted = all.stream().map(Discipline::sport).filter(sport -> sport.id().equals(asked))
                .findFirst();
        if (wanted.isPresent()) {
            return wanted.get();
        }
        Optional<SportType> ofThePlan = all.stream()
                .filter(one -> one.plans().stream().anyMatch(option -> option.plan().id().equals(todaysPlan)))
                .map(Discipline::sport).findFirst();
        if (ofThePlan.isPresent()) {
            return ofThePlan.get();
        }
        if (today != null) {
            SportType sport = today.sport() == SportType.TRAINING ? SportType.STRENGTH : today.sport();
            if (ORDER.contains(sport)) {
                return sport;
            }
        }
        return all.stream().filter(one -> !one.plans().isEmpty()).map(Discipline::sport).findFirst()
                .orElse(SportType.RUNNING);
    }
}
