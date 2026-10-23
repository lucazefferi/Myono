package app.hybrx.controller;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.SportType;
import app.hybrx.service.LiveWorkoutService;

/**
 * «Scegli la scheda» (23/10, la soluzione A del mock di Luca): le discipline in pastiglie, le schede di ognuna, e quale e'
 * gia' scelta. Prende il posto di «Che allenamento fai?» e delle pagine a cui portava - «Che disciplina fai?» e le schede di
 * uno sport -, che Luca ha chiesto di togliere: <i>«Questa pagina e le pagine intermedie che ottieni cliccando le varie voci
 * in questa pagina devono sparire»</i>. Un calcolo e basta, sulle letture del controller: si prova senza Spring.
 *
 * <p><b>Cosa e' gia' scelto</b>, in ogni disciplina, perche' INIZIA sia un tocco solo: la scheda della seduta di oggi; se
 * no, in una disciplina col GPS, l'attivita' libera (la corsa senza scheda, la prima carta); se no la scheda che <i>tocca a
 * lei</i>, quella fatta meno di recente - mai fatta prima di tutte -, e a pari merito la prima della libreria.
 *
 * <p><b>Le pastiglie</b> sono tutte le discipline delle schede, e la bici, che di schede non ne ha ma si fa col GPS: la
 * disciplina aperta per prima, perche' la pagina si apre con lei in vista (una fila che scorre nasce sul primo figlio, e a
 * rimetterla al posto giusto sarebbe uno script che misura); poi quelle che hanno schede, poi le altre, nell'ordine della
 * libreria.
 *
 * @param disciplines le discipline, nell'ordine delle pastiglie
 * @param open        quella aperta all'arrivo
 */
public record StartChoice(List<Discipline> disciplines, SportType open) {

    /** Il valore della scelta per l'attivita' libera col GPS: «gps:» e lo sport. Una scheda e' il suo id. */
    public static final String FREE = "gps:";

    /** L'ordine delle pastiglie: quello della libreria, con la bici dopo il trail (col GPS, senza schede). */
    static final List<SportType> ORDER = order();

    private static List<SportType> order() {
        List<SportType> order = new ArrayList<>(TrainingPlanController.LIBRARY_ORDER);
        order.add(order.indexOf(SportType.TRAIL) + 1, SportType.CYCLING);
        return List.copyOf(order);
    }

    /** Perche' una scheda porta un segno: la seduta di oggi, o tocca a lei. */
    public enum Mark {
        NONE, DUE, TODAY
    }

    /**
     * Una scheda da scegliere.
     *
     * @param daysAgo quanti giorni fa e' stata fatta l'ultima volta, nel giorno dell'atleta; {@code null} se mai
     */
    public record Option(TrainingPlanView plan, Integer daysAgo, Mark mark) {

        /** Il valore della scelta: l'id della scheda. */
        public String value() {
            return plan.id().toString();
        }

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
     * @param chosen       il valore gia' scelto quando la si apre, o {@code null} se non c'e' niente da scegliere
     */
    public record Discipline(SportType sport, boolean gps, boolean schedulable, List<Option> plans, String chosen) {

        /** Il valore dell'attivita' libera di questa disciplina. */
        public String freeValue() {
            return FREE + sport.id();
        }

        /** Niente da far partire: nessuna scheda, e niente GPS. Resta «+ Nuova scheda». */
        public boolean isEmpty() {
            return !gps && plans.isEmpty();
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
        UUID todaysPlan = today != null && today.hasPlan() ? today.planId() : null;
        List<Discipline> all = new ArrayList<>();
        for (SportType sport : ORDER) {
            List<TrainingPlanView> mine = library.stream().filter(plan -> plan.sport() == sport).toList();
            all.add(discipline(sport, mine, lastDone, now, todaysPlan));
        }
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
        // Una scheda vuota non si esegue («Esegui» la rimanda a se' stessa): non e' mai la scelta fatta per l'atleta.
        Optional<TrainingPlanView> due = mine.stream().filter(plan -> !plan.isEmpty())
                .min(Comparator.comparing((TrainingPlanView plan) -> lastDone.get(plan.id()),
                        Comparator.nullsFirst(Comparator.naturalOrder())));
        Optional<TrainingPlanView> ofToday = mine.stream().filter(plan -> plan.id().equals(todaysPlan)).findFirst();
        String chosen = ofToday.map(plan -> plan.id().toString())
                .orElseGet(() -> gps ? FREE + sport.id() : due.map(plan -> plan.id().toString()).orElse(null));
        // Il segno «tocca a lei» solo dov'e' la scelta, e fra almeno due: con una scheda sola non tocca a nessuna.
        UUID dueMarked = ofToday.isEmpty() && !gps && mine.size() > 1 ? due.map(TrainingPlanView::id).orElse(null) : null;
        List<Option> options = mine.stream().map(plan -> new Option(plan, daysAgo(lastDone.get(plan.id()), now),
                plan.id().equals(todaysPlan) ? Mark.TODAY : plan.id().equals(dueMarked) ? Mark.DUE : Mark.NONE))
                .toList();
        return new Discipline(sport, gps, SportType.forSchedules().contains(sport), options, chosen);
    }

    /** La disciplina aperta all'arrivo, la prima delle pastiglie. */
    public Discipline opened() {
        return disciplines.stream().filter(one -> one.sport() == open).findFirst().orElseThrow();
    }

    /** La scheda gia' scelta all'arrivo, per INIZIA; vuoto quando la scelta e' l'attivita' libera, o non c'e'. */
    public Optional<Option> chosenPlan() {
        Discipline opened = opened();
        return opened.plans().stream().filter(option -> option.value().equals(opened.chosen())).findFirst();
    }

    /** Se la scelta all'arrivo e' l'attivita' libera col GPS della disciplina aperta. */
    public boolean chosenIsFree() {
        return opened().gps() && opened().freeValue().equals(opened().chosen());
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
     * La disciplina aperta all'arrivo: quella chiesta, quella della scheda di oggi, quella della seduta di oggi (la palestra
     * per un circuito, come le foto della home), la prima che ha schede, la corsa.
     */
    private static SportType opened(List<Discipline> all, PlannedSessionView today, UUID todaysPlan, String asked) {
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
