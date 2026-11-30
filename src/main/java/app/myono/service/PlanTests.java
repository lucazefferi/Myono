package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.PlanEvent;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.PlanEventRepository;

/**
 * <b>I test di un piano sono date «Test» del calendario</b>, legate al piano (Luca, 03/11: *«crea una card apposita in "in
 * programma" [...] e trattalo come fosse una gara»*; `docs/lavoro/SCHEDE-A-BLOCCHI.md` §3.4). Una data «Test» ha già quello
 * che serve a una gara: la carta dei risultati, il modulo, l'abbinamento con l'allenamento dell'orologio
 * ({@code RacesWaitingForAResult}, {@code AthleteResultService}, {@code RaceRuns}). Prima il test era solo la nota di una
 * seduta («Segna il tempo»), e il tempo non aveva un posto dove andare.
 *
 * <p>La seduta di test resta nel calendario (conta nella settimana, e si chiude con l'allenamento come le altre); la data la
 * affianca. Riscritto o chiuso il piano, le date dei test da oggi in poi senza un risultato se ne vanno, e si rimettono con
 * le sedute nuove: un risultato scritto non si perde mai.
 */
@Service
public class PlanTests {

    /** Quanto tiene la nota di una data ({@code athlete_events.note}). */
    static final int MOST_NOTE = 300;

    private final AthleteEventService events;
    private final AthleteEventRepository dates;
    private final PlanEventRepository links;
    private final MessageSource messages;

    public PlanTests(AthleteEventService events, AthleteEventRepository dates, PlanEventRepository links,
            MessageSource messages) {
        this.events = events;
        this.dates = dates;
        this.links = links;
        this.messages = messages;
    }

    /**
     * Una seduta di test del piano, come la scrive {@link PlanCalendar}.
     *
     * @param args    gli argomenti della seduta: la distanza del test per corsa e nuoto
     * @param note    la nota della seduta, che diventa quella della data: cosa fare
     * @param minutes la durata prevista, o null
     */
    public record Test(LocalDate day, SportType sport, PlanWriter.Workout workout, List<Object> args, String note,
            Integer minutes) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Test {
            args = args == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(args));
        }

        /** Se una seduta del generatore e' un test: le voci {@code *_TEST} di {@link PlanWriter.Workout}. */
        public static boolean is(PlanWriter.Workout workout) {
            return workout != null && workout.name().endsWith("_TEST");
        }
    }

    /**
     * Segna le date dei test di un piano da {@code from} in poi: prima toglie quelle che il piano aveva da lì in avanti senza
     * un risultato, poi una data per test, riusata se c'è già ({@link AthleteEventService#markOnce}) e legata al piano.
     */
    @Transactional
    public void mark(UUID userId, UUID planId, LocalDate from, List<Test> tests, Locale locale) {
        mark(userId, planId, from, tests, Set.of(), locale);
    }

    /**
     * Lo stesso, tenendo le date «Test» dei giorni {@code keep}: quelle dei test che l'atleta ha spostato a mano, che la
     * riscrittura tiene (30/11) - senza, la seduta restava e la sua data «Test» se ne andava.
     */
    @Transactional
    public void mark(UUID userId, UUID planId, LocalDate from, List<Test> tests, Set<LocalDate> keep, Locale locale) {
        if (userId == null || planId == null || from == null) {
            return;
        }
        if (keep == null || keep.isEmpty()) {
            dates.forgetPlanTestsFrom(userId, planId, from);
        } else {
            dates.deleteAll(dates.planTestsOpenFrom(userId, planId, from).stream()
                    .filter(test -> !keep.contains(test.getEventOn())).toList());
        }
        for (Test test : tests) {
            if (test.day().isBefore(from)) {
                continue;
            }
            Short minutes = test.minutes() == null ? null : (short) Math.min(Short.MAX_VALUE, test.minutes());
            events.markOnce(userId, test.day(), EventKind.TEST, titleOf(test, locale), clip(test.note()), test.sport(),
                    null, minutes)
                    .filter(id -> !links.existsByUserIdAndCycleIdAndEventId(userId, planId, id))
                    .ifPresent(id -> links.save(new PlanEvent(userId, planId, id)));
        }
    }

    /**
     * Le settimane (il loro lunedì) in cui il test di uno sport del piano c'è già stato - prima di {@code from}, o con un
     * risultato - per {@link PlanWriter.Spec#tested}: riscrivere il piano da oggi non lo rimette nella stessa settimana.
     */
    @Transactional(readOnly = true)
    public Map<SportType, Set<LocalDate>> behind(UUID userId, UUID planId, LocalDate from) {
        Map<SportType, Set<LocalDate>> weeks = new EnumMap<>(SportType.class);
        if (userId == null || planId == null || from == null) {
            return weeks;
        }
        for (AthleteEvent test : dates.planTestsBehind(userId, planId, from)) {
            if (test.getSport() != null && test.getEventOn() != null) {
                weeks.computeIfAbsent(test.getSport(), sport -> new HashSet<>())
                        .add(test.getEventOn().with(DayOfWeek.MONDAY));
            }
        }
        return weeks;
    }

    /**
     * Le date «Test» di questo piano da {@code from} in poi e senza risultato, come giorni e sport: quale seduta tenuta
     * dalla riscrittura è un test del piano (30/11, le sedute spostate a mano).
     */
    @Transactional(readOnly = true)
    public List<Marked> openOf(UUID userId, UUID planId, LocalDate from) {
        if (userId == null || planId == null || from == null) {
            return List.of();
        }
        return dates.planTestsOpenFrom(userId, planId, from).stream()
                .map(event -> new Marked(event.getEventOn(), event.getKind(), event.getSport())).toList();
    }

    /** Un test che si può sostituire con una seduta normale: il suo giorno, la disciplina, e il piano che l'ha scritto, o null. */
    public record Replaceable(UUID eventId, LocalDate day, SportType sport, UUID planId) {
    }

    /** La data «Test» dell'atleta da oggi in poi e senza risultato, con il suo piano; vuoto per tutto il resto. */
    @Transactional(readOnly = true)
    public java.util.Optional<Replaceable> replaceable(UUID userId, UUID eventId, LocalDate today) {
        if (userId == null || eventId == null || today == null) {
            return java.util.Optional.empty();
        }
        return dates.openTest(userId, eventId, today).map(test -> new Replaceable(test.getId(), test.getEventOn(),
                test.getSport(), links.findByUserIdAndEventId(userId, test.getId()).stream().findFirst()
                        .map(PlanEvent::getCycleId).orElse(null)));
    }

    /** Toglie una data «Test» segnata a mano, che nessun piano riscrive. */
    @Transactional
    public void forget(UUID userId, UUID eventId) {
        events.remove(userId, eventId);
    }

    /**
     * Quanto indietro un test fatto basta a un piano nuovo (Luca, 07/11: «Se c'è un test già fatto negli ultimi 2 mesi, non deve
     * rimettere i test, ma deve partire da quello»).
     */
    public static final int STILL_FRESH_DAYS = 60;

    /**
     * Le discipline con un test fatto nei {@link #STILL_FRESH_DAYS} giorni prima di {@code start}, di qualunque piano o segnato a
     * mano: il piano che comincia lì non apre con il suo test. Fino al 07/11 contavano solo i test del piano stesso, e un piano
     * nuovo non ne ha: creato il sabato dopo il test di forza del venerdì e la corsa del sabato, rimetteva tutti e due il lunedì.
     * Da quello il piano parte davvero: il passo e i carichi di un test confermato con «Applica» sono già dell'atleta.
     */
    @Transactional(readOnly = true)
    public Set<SportType> recentlyDone(UUID userId, LocalDate start) {
        if (userId == null || start == null) {
            return Set.of();
        }
        Set<SportType> sports = java.util.EnumSet.noneOf(SportType.class);
        // Una finestra di due mesi: poche righe, lette per data e non intere.
        for (AthleteEvent one : dates.findByUserIdAndEventOnBetweenOrderByEventOnAsc(userId,
                start.minusDays(STILL_FRESH_DAYS), start.minusDays(1))) {
            if (one.getKind() == EventKind.TEST && one.getSport() != null) {
                sports.add(one.getSport());
            }
        }
        return sports;
    }

    /** Una data «Test» o «Gara» che non è di questo piano: il giorno, che cos'è, e lo sport (null quando non si sa). */
    public record Marked(LocalDate day, EventKind kind, SportType sport) {

        public boolean isTest() {
            return kind == EventKind.TEST;
        }
    }

    /**
     * Le date «Test» e «Gara» da {@code from} alla gara del piano (esclusa) che non sono sue (05/11, Luca: «I test adesso
     * devono essere trattati come un allenamento. Quindi non esiste che nel calendario lui mi metta allo stesso giorno un
     * allenamento e un test»): segnate a mano, o di un altro piano. {@link PlanCalendar} non scrive niente in quei giorni, e
     * un test della disciplina del piano conta come una sua seduta.
     */
    @Transactional(readOnly = true)
    public List<Marked> ofOthers(UUID userId, UUID planId, LocalDate from, LocalDate to) {
        if (userId == null || planId == null || from == null || to == null || !from.isBefore(to)) {
            return List.of();
        }
        return dates.testsAndRacesOutsidePlan(userId, planId, from, to).stream()
                .map(event -> new Marked(event.getEventOn(), event.getKind(), event.getSport())).toList();
    }

    /**
     * La seduta del generatore che somiglia a un test segnato di questo sport, per le regole fra i giorni: un test di corsa è
     * una seduta di qualità della corsa, uno di forza una palestra.
     */
    static PlanWriter.Workout workoutOf(SportType sport) {
        if (sport == null) {
            return PlanWriter.Workout.OTHER_TEST;
        }
        return switch (sport) {
            case RUNNING, TRAIL -> PlanWriter.Workout.RUN_TEST;
            case SWIMMING -> PlanWriter.Workout.SWIM_TEST;
            case STRENGTH -> PlanWriter.Workout.GYM_TEST;
            case WALKING -> PlanWriter.Workout.WALK_TEST;
            case HIKING -> PlanWriter.Workout.HIKE_TEST;
            case HYROX, OCR, CROSSFIT -> PlanWriter.Workout.HYB_TEST;
            default -> PlanWriter.Workout.OTHER_TEST;
        };
    }

    /** Toglie le date dei test del piano da {@code from} in poi che non hanno un risultato: il piano è chiuso o sostituito. */
    @Transactional
    public void forget(UUID userId, UUID planId, LocalDate from) {
        if (userId != null && planId != null && from != null) {
            dates.forgetPlanTestsFrom(userId, planId, from);
        }
    }

    /**
     * Il nome della data: «Test dei 5 km», «Test di forza» (le chiavi {@code planTest.title.*}, per la parola prima del
     * trattino basso: {@code RUN_TEST} è {@code run}). Gli argomenti sono quelli della seduta: la distanza del test.
     */
    String titleOf(Test test, Locale locale) {
        String name = test.workout().name();
        String suffix = name.substring(0, name.indexOf('_')).toLowerCase(Locale.ROOT);
        Object[] args = test.args() == null ? new Object[0] : test.args().toArray();
        return messages.getMessage("planTest.title." + suffix, args, "Test", locale);
    }

    private static String clip(String note) {
        return note == null || note.length() <= MOST_NOTE ? note : note.substring(0, MOST_NOTE - 1) + "…";
    }
}
