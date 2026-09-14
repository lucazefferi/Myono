package app.hybrx.service;

import app.hybrx.dto.ProgrammeSetup;
import app.hybrx.dto.WeekProgramme;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.ProgrammeFeedback;
import app.hybrx.repository.MacroCycleRepository;
import app.hybrx.repository.ProgrammeFeedbackRepository;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Il programma dell'atleta: le settimane riempite, e il feedback che le riscrive.
 *
 * <p>NON SALVA NIENTE DEL PROGRAMMA. Le dodici settimane si ricalcolano a ogni lettura da quattro
 * numeri e due date. È la stessa scelta del blocco, portata avanti di un passo, e qui rende
 * possibile la cosa che l'atleta ha chiesto: <i>"chiedere feedback all'utente per poter fare
 * modifiche"</i>. Con un programma salvato, "meno volume" vorrebbe dire riscrivere ottantaquattro
 * righe e sperare che nessuna resti indietro; con un programma calcolato vuol dire spostare un
 * numero. La modifica è immediata, gratuita, e soprattutto <b>prevedibile</b>: cambia quello che
 * dipende dal numero mosso e niente altro.
 *
 * <p>Il costo è ricalcolare a ogni pagina. Dodici settimane sono qualche centinaio di operazioni su
 * BigDecimal: meno di quanto costa leggere le stesse righe da una tabella.
 */
@Service
public class ProgrammeService {

    private final MacroCycleService cycles;
    private final MacroCycleRepository repository;
    private final ProgrammeFeedbackRepository feedback;

    /**
     * Quando l'atleta non ha detto quanti giorni ha.
     *
     * <p>Cinque. Era quattro, con la logica che il ripiego si sbaglia per difetto — ed era il
     * ragionamento giusto applicato alla pagina sbagliata: <i>"chi prepara gare difficilmente sta
     * sotto i 5"</i>. Qui non si chiede a un atleta qualunque quanto si allena, si chiede a uno che
     * ha appena deciso di preparare una gara, e per lui quattro non è prudente, è sotto.
     */
    private static final short DAYS_IF_UNSAID = 5;

    /** Quando non ha detto quanto correva. Venti chilometri è poco per chiunque punti a una gara. */
    private static final BigDecimal KM_IF_UNSAID = new BigDecimal("20");

    /** E quando non ha detto a che passo. 5:00 al chilometro, che è il centro della distribuzione. */
    private static final short PACE_IF_UNSAID = 300;

    public ProgrammeService(MacroCycleService cycles, MacroCycleRepository repository,
            ProgrammeFeedbackRepository feedback) {
        this.cycles = cycles;
        this.repository = repository;
        this.feedback = feedback;
    }

    public boolean isAvailable() {
        return cycles.isAvailable();
    }

    /**
     * Il blocco aperto, come lo vede una pagina.
     *
     * <p>Una vista e non l'entità: {@code LayeredArchitectureTest} vieta alle entità JPA di
     * raggiungere un controller, e la regola ha fermato la prima stesura di questa pagina.
     */
    @Transactional(readOnly = true)
    public Optional<app.hybrx.dto.CycleView> view(UUID userId, java.util.Locale locale) {
        return cycles.current(userId).map(cycle -> viewOf(cycle, locale));
    }

    static app.hybrx.dto.CycleView viewOf(MacroCycle cycle, java.util.Locale locale) {
        ProgrammeSetup setup = setupOf(cycle);
        return new app.hybrx.dto.CycleView(
                cycle.getId(), cycle.getGoal(), cycle.getStartedOn(), cycle.getRaceOn(),
                java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", locale)
                        .format(cycle.getRaceOn()),
                setup.daysPerWeek(), setup.volumeFactor(), setup.unavailable());
    }

    /** Tutte le settimane del programma. Vuoto se non c'è un blocco aperto o se è spento. */
    @Transactional(readOnly = true)
    public List<WeekProgramme> programme(UUID userId) {
        return cycles.current(userId)
                .map(cycle -> ProgrammeWriter.write(cycle.getGoal(), cycles.blockFor(userId),
                        cycle.getRaceOn(), setupOf(cycle)))
                .orElse(List.of());
    }

    /**
     * Una settimana sola, per numero.
     *
     * <p><i>"Visionabili una ad una."</i> Il numero arriva da un parametro della pagina, quindi
     * fuori intervallo non è un errore da segnalare: è una freccia premuta una volta di troppo, e la
     * risposta giusta è la prima o l'ultima.
     */
    @Transactional(readOnly = true)
    public Optional<WeekProgramme> week(UUID userId, int number) {
        List<WeekProgramme> all = programme(userId);
        if (all.isEmpty()) {
            return Optional.empty();
        }
        int clamped = Math.max(1, Math.min(all.size(), number));
        return Optional.of(all.get(clamped - 1));
    }

    /** La settimana in cui si è oggi, che è quella su cui la pagina si apre. */
    @Transactional(readOnly = true)
    public int weekNumberOn(UUID userId, LocalDate day) {
        return cycles.weekOn(userId, day).map(week -> week.number()).orElse(1);
    }

    /**
     * Applica quello che l'atleta ha detto.
     *
     * <p>La correzione muove un ingresso e il programma si riscrive da sé; la nota viene salvata in
     * ogni caso, anche quando la correzione non ha potuto muovere niente perché era già al bordo.
     * Salvarla comunque è il punto: <i>"ho premuto meno volume tre volte"</i> è esattamente
     * l'informazione che dice che il programma è sbagliato dall'inizio, e si vede solo se le tre
     * pressioni sono tutte registrate.
     *
     * @return se qualcosa nei numeri si è mosso davvero
     */
    @Transactional
    public boolean applyFeedback(UUID userId, int weekNumber, ProgrammeAdjustment adjustment,
            String note) {
        if (adjustment == null) {
            return false;
        }
        Optional<MacroCycle> open = cycles.current(userId);
        if (open.isEmpty()) {
            return false;
        }
        MacroCycle cycle = open.get();

        boolean moved = false;
        if (adjustment.movesVolume()) {
            moved = cycle.nudgeVolume(adjustment == ProgrammeAdjustment.LESS_VOLUME
                    ? ProgrammeAdjustment.VOLUME_STEP.negate()
                    : ProgrammeAdjustment.VOLUME_STEP);
        } else if (adjustment.movesDays()) {
            moved = cycle.nudgeDays(adjustment == ProgrammeAdjustment.FEWER_DAYS ? -1 : 1);
        }

        String trimmed = note == null || note.isBlank() ? null : note.trim();
        feedback.save(new ProgrammeFeedback(cycle.getId(), (short) weekNumber, adjustment, trimmed));
        repository.save(cycle);
        return moved;
    }

    /** I giorni in cui l'atleta ha detto che non può. */
    @Transactional
    public void setUnavailable(UUID userId, Set<DayOfWeek> days) {
        cycles.current(userId).ifPresent(cycle -> {
            cycle.setUnavailableDays(days == null || days.isEmpty() ? null
                    : days.stream().map(Enum::name).sorted().collect(Collectors.joining(",")));
            repository.save(cycle);
        });
    }

    @Transactional(readOnly = true)
    public List<ProgrammeFeedback> feedbackFor(UUID userId) {
        return cycles.current(userId)
                .map(cycle -> feedback.findByCycleIdOrderByCreatedAtDesc(cycle.getId()))
                .orElse(List.of());
    }

    /**
     * I numeri con cui si scrive il programma, presi dal ciclo.
     *
     * <p>Ogni valore di ripiego è qui e in nessun altro posto. Sparsi nel generatore sarebbero tre
     * punti in cui un atleta che ha saltato il modulo riceve tre programmi diversi a seconda di quale
     * ramo del codice ha risposto per primo.
     */
    public static ProgrammeSetup setupOf(MacroCycle cycle) {
        return new ProgrammeSetup(
                cycle.getDaysPerWeek() == null ? DAYS_IF_UNSAID : cycle.getDaysPerWeek(),
                cycle.getBaselineKmPerWeek() == null ? KM_IF_UNSAID : cycle.getBaselineKmPerWeek(),
                cycle.getBaselinePaceSecPerKm() == null ? PACE_IF_UNSAID
                        : cycle.getBaselinePaceSecPerKm(),
                cycle.getVolumeFactor() == null ? BigDecimal.ONE : cycle.getVolumeFactor(),
                readDays(cycle.getUnavailableDays()));
    }

    /**
     * Dalla stringa all'insieme, ignorando in silenzio quello che non riconosce.
     *
     * <p>In silenzio di proposito: la colonna la scrive solo questa applicazione, quindi un valore
     * illeggibile è un dato corrotto e non l'errore di un atleta. Far fallire il disegno di una
     * pagina per una virgola di troppo vorrebbe dire che un programma di dodici settimane diventa
     * irraggiungibile per una stringa.
     */
    static Set<DayOfWeek> readDays(String stored) {
        if (stored == null || stored.isBlank()) {
            return Set.of();
        }
        EnumSet<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        Arrays.stream(stored.split(",")).map(String::trim).filter(one -> !one.isEmpty())
                .forEach(one -> {
                    try {
                        days.add(DayOfWeek.valueOf(one.toUpperCase(java.util.Locale.ROOT)));
                    } catch (IllegalArgumentException ignored) {
                        // Vedi sopra: un giorno illeggibile vale come non dichiarato.
                    }
                });
        return Set.copyOf(days);
    }
}
