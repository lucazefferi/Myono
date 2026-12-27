package app.myono.service;

import app.myono.dto.Pages;
import app.myono.dto.TextLimits;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.BeatenLift;
import app.myono.dto.BeatenRecord;
import app.myono.dto.BeatenRun;
import app.myono.dto.GymRecord;
import app.myono.dto.PersonalRecord;
import app.myono.dto.RecordForm;
import app.myono.dto.RecordMine;
import app.myono.dto.RecordRow;
import app.myono.model.AthleteInjury;
import app.myono.model.AthleteRecord;
import app.myono.model.RecordArea;
import app.myono.model.RunDistance;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.AthleteInjuryRepository;
import app.myono.repository.AthleteRecordRepository;
import app.myono.repository.GymRecordRepository;
import app.myono.repository.HiddenRecordRepository;

/**
 * Lo storico e i record: quello che è già successo, letto da dove già sta.
 *
 * <p><b>Tre sorgenti e nessuna copia.</b> I record di corsa si calcolano dalle attività e dai
 * risultati di gara dichiarati; i massimali di palestra si calcolano dalle serie spuntate; e solo
 * ciò che l'applicazione <i>non ha visto</i> è scritto a mano. Una tabella dei record che
 * raccogliesse tutto sarebbe una seconda copia, e il giorno che diverge nessuno sa quale ha
 * ragione.
 */
@Service
public class HistoryAndRecordsService {

    /**
     * Quante righe mostra una pagina di uno storico. <b>Dieci</b>, chiesto così.
     *
     * <p>Lo stesso numero per tutti e tre gli elenchi — gare, record, infortuni — perché sono la
     * stessa cosa vista tre volte e un pager che conta dieci di qua e cinquanta di là è un pager da
     * imparare due volte.
     *
     * <p><b>È un numero per lo SCHERMO, non per il modello.</b> Quello che il coach legge non passa
     * di qui: le date segnate hanno la loro finestra ({@code AthleteEventService.forThePrompt}), e
     * gli infortuni aperti hanno {@code openInjuries}, che li legge tutti e che {@link OpenInjuries}
     * scrive per ogni coach. Paginare quello che va nel prompt vorrebbe dire un coach che ignora il decimo infortunio perché sta sulla seconda
     * pagina di una schermata che non apre.
     */
    public static final int A_PAGE = 10;

    private final ActivityQueryRepository activities;
    private final GymRecordRepository lifts;
    private final AthleteRecordRepository declared;
    private final AthleteInjuryRepository injuries;
    private final HiddenRecordRepository hidden;
    /** The athlete's workouts, read by id for {@link #againstTheRecord}. */
    private final app.myono.repository.ActivityRepository workoutRows;

    /** Il nome di un record scritto a mano letto come esercizio del catalogo, per accoppiarlo a quello calcolato. */
    private final ExerciseCatalog catalog;

    /**
     * Chi sente che un infortunio nato da un dolore non c'è più ({@link app.myono.event.InjuryHealed}, 04/11): un evento e
     * non il servizio delle sedute, che sta sopra a questo e lo leggerebbe in cerchio.
     */
    private final org.springframework.context.ApplicationEventPublisher published;

    public HistoryAndRecordsService(ActivityQueryRepository activities, GymRecordRepository lifts,
            AthleteRecordRepository declared, AthleteInjuryRepository injuries,
            HiddenRecordRepository hidden, ExerciseCatalog catalog,
            org.springframework.context.ApplicationEventPublisher published,
            app.myono.repository.ActivityRepository workoutRows) {
        this.published = published;
        this.workoutRows = workoutRows;
        this.activities = activities;
        this.lifts = lifts;
        this.declared = declared;
        this.injuries = injuries;
        this.hidden = hidden;
        this.catalog = catalog;
    }

    // ---------------------------------------------------------------- i record

    /**
     * A run against the record on its distance (26/12): its total time, and the record as the records page shows it.
     *
     * @param seconds the run's total time, the measure of {@link ActivityQueryRepository#records}
     * @param recordSeconds the record, this run included: equal to {@code seconds} when this run is the record
     * @param recordOn the day of the record
     */
    public record AgainstTheRecord(RunDistance distance, int seconds, int recordSeconds, LocalDate recordOn) {

        /** This run is the record on its distance, or beats the one the page shows. */
        public boolean isTheRecord() {
            return seconds <= recordSeconds;
        }
    }

    /**
     * A run of the athlete against their record on the same distance, or nothing (26/12; a 5 km test in 25:12 was
     * judged without the 23:12 of September: «dovrebbe vedere che sono calato, dovrebbe dirmelo»). Total time against
     * total time, as {@link #records} counts it, and only a run on one of the five distances: a 7 km run has no record
     * to be held against.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<AgainstTheRecord> againstTheRecord(UUID userId, java.time.ZoneId zone, UUID activityId) {
        if (activityId == null) {
            return java.util.Optional.empty();
        }
        var run = workoutRows.findByIdAndUserId(activityId, userId).orElse(null);
        if (run == null || !"RUNNING".equals(run.getSportType()) || run.getDistanceMeters() == null
                || run.getDurationSeconds() == null || run.getDurationSeconds() <= 0) {
            return java.util.Optional.empty();
        }
        return againstTheRecord(runRecords(userId, zone), run.getDistanceMeters().doubleValue(), run.getDurationSeconds());
    }

    /**
     * A time over {@code metres} against the record of its distance, from records read once ({@link #runRecords}), or
     * nothing off the five distances or without a record: for a run, and for the result of a test or a race (26/12, the
     * observations: «Perché non c'è una nuova osservazione "hai peggiorato il tempo sui 5km"»).
     */
    public static java.util.Optional<AgainstTheRecord> againstTheRecord(Map<RunDistance, Best> records, double metres,
            int seconds) {
        RunDistance distance = RunDistance.ofMetres(metres);
        Best best = distance == null ? null : records.get(distance);
        return best == null ? java.util.Optional.empty()
                : java.util.Optional.of(new AgainstTheRecord(distance, seconds, best.seconds(), best.on()));
    }

    /** The best time on one of the five distances, and the day it was run. */
    public record Best(int seconds, LocalDate on) {
    }

    /** The athlete's record on each of the five distances, as {@link #records} shows them: one read for many times. */
    @Transactional(readOnly = true)
    public Map<RunDistance, Best> runRecords(UUID userId, java.time.ZoneId zone) {
        Map<RunDistance, Best> out = new java.util.EnumMap<>(RunDistance.class);
        List<RecordRow> rows = records(userId, zone).getOrDefault(RecordArea.RUN, List.of());
        for (RunDistance distance : RunDistance.values()) {
            String key = "records." + distance.id();
            rows.stream().filter(row -> key.equals(row.labelKey())).findFirst().ifPresent(row -> {
                Integer seconds = Durations.secondsFrom(row.value());
                if (seconds != null) {
                    out.put(distance, new Best(seconds, row.when()));
                }
            });
        }
        return out;
    }

    /**
     * Tutti i record dell'atleta, area per area, con una riga per cosa.
     *
     * <p><b>Il rilevato sostituisce lo scritto a mano</b>, che è la regola chiesta: <i>«se rilevato
     * da app deve sostituirsi automaticamente»</i>. Un massimale battuto a mano e poi visto davvero
     * in una seduta è <b>lo stesso record</b>, e due righe per lo stesso esercizio — una con 110 e
     * una con 140 — sono una pagina che si contraddice da sola.
     *
     * <p><b>Ma quello scritto a mano non sparisce.</b> La riga se lo porta dietro
     * ({@code mine}), quindi la matita lo corregge e la X lo toglie anche quando a vincere è
     * l'altro: un record superato resta una cosa che l'atleta ha scritto, e una pagina che la
     * nasconde è una pagina da cui non si può più cancellare.
     *
     * <p><b>L'accoppiamento è esatto o non è.</b> In palestra la chiave è il nome dell'esercizio
     * senza maiuscole e senza spazi ai bordi — la stessa che usa la query dei massimali, quindi
     * combaciano per costruzione. Per la corsa non c'è accoppiamento fra un tempo calcolato e uno
     * scritto a mano, ed è <b>deliberato</b>: il nome lì è testo dell'atleta, e indovinare che
     * «10k Manesseno» sia la distanza di dieci chilometri vuol dire, il giorno che si sbaglia,
     * nascondere un record dietro un altro. I tempi di corsa si sostituiscono già fra loro, dentro
     * alla query: attività e tempi di gara dichiarati finiscono nelle stesse cinque distanze e
     * vince il più basso.
     *
     * <p><b>La data di una riga è il giorno in cui è entrata in elenco</b>, non quello in cui la
     * prestazione è successa: per un numero calcolato è la seduta da cui viene, per uno scritto a
     * mano è quando è stato scritto — o corretto, se lo è stato. <i>«Metti una piccola data sotto
     * il nome: la data di inserimento o modifica nel caso sia stata modificata.»</i> Il giorno
     * dell'atleta e non quello del server: la zona arriva da fuori, letta una volta per richiesta,
     * perché un istante salvato alle 23:30 di Roma è ancora il giorno prima per chi sta a New York.
     *
     * <p>Quattro query in tutto, nessuna per riga.
     */
    @Transactional(readOnly = true)
    public Map<RecordArea, List<RecordRow>> records(UUID userId, java.time.ZoneId zone) {
        Map<RecordArea, List<AthleteRecord>> byHand = byHandInAreas(userId);
        Map<RecordArea, Set<String>> tolti = hiddenInAreas(userId);

        Map<RecordArea, List<RecordRow>> everything = new java.util.LinkedHashMap<>();
        for (RecordArea area : RecordArea.values()) {
            List<RecordRow> rows = switch (area) {
                case RUN -> runRows(activities.records(userId, zone), byHand.get(area), zone);
                case GYM -> gymRows(lifts.bestLifts(userId, zone, TrainingPlanService.NEW_EXERCISE_NAME), byHand.get(area),
                        zone, catalog);
                default -> handRows(byHand.get(area), zone);
            };
            // Il nascondiglio vale solo su ciò che è CALCOLATO: una riga scritta a mano si toglie
            // togliendola, e se l'atleta la riscrive deve ricomparire. Altrimenti "elimina" su un
            // record scritto a mano diventerebbe un divieto a scriverlo di nuovo.
            Set<String> gone = tolti.getOrDefault(area, Set.of());
            rows = rows.stream()
                    .filter(row -> row.isMine() || !gone.contains(key(row.name())))
                    .toList();
            if (!rows.isEmpty()) {
                everything.put(area, rows);
            }
        }
        return everything;
    }

    /** The records the athlete wrote, by area: one read. */
    private Map<RecordArea, List<AthleteRecord>> byHandInAreas(UUID userId) {
        return declared.findByUserIdOrderByAreaAscLabelAsc(userId).stream()
                .collect(Collectors.groupingBy(AthleteRecord::getArea, java.util.LinkedHashMap::new, Collectors.toList()));
    }

    /** The keys of the lines the athlete took away, by area: one read, not one per line. */
    private Map<RecordArea, Set<String>> hiddenInAreas(UUID userId) {
        Map<RecordArea, Set<String>> gone = new java.util.EnumMap<>(RecordArea.class);
        for (var line : hidden.findByUserId(userId)) {
            gone.computeIfAbsent(line.getArea(), area -> new java.util.HashSet<>()).add(key(line.getLabel()));
        }
        return gone;
    }

    /**
     * The lines of the records page whose best was set in {@code year} and beats an earlier one, the largest gain first
     * (27/12, «Il tuo 2026»). The rows are made by the page's own rules, one at a time so that each keeps the value it beat:
     * a line taken away stays away, and one where the hand-written number is better is not here, because nothing says what
     * that number beat, or when.
     */
    @Transactional(readOnly = true)
    public List<BeatenRecord> recordsBeaten(UUID userId, java.time.ZoneId zone, int year) {
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = from.plusYears(1);
        Map<RecordArea, List<AthleteRecord>> byHand = byHandInAreas(userId);
        Map<RecordArea, Set<String>> gone = hiddenInAreas(userId);
        List<BeatenRecord> beaten = new java.util.ArrayList<>();
        for (BeatenRun run : activities.runsBeaten(userId, zone, from, to)) {
            double gain = (run.wasSeconds() - run.record().seconds()) / (double) run.wasSeconds();
            detected(runRows(List.of(run.record()), byHand.get(RecordArea.RUN), zone), gone.get(RecordArea.RUN))
                    .ifPresent(row -> beaten.add(new BeatenRecord(row, BigDecimal.valueOf(run.wasSeconds()), gain)));
        }
        for (BeatenLift lift : lifts.liftsBeaten(userId, zone, TrainingPlanService.NEW_EXERCISE_NAME, from, to)) {
            double gain = lift.record().weightKg().doubleValue() / lift.wasKg().doubleValue() - 1;
            detected(gymRows(List.of(lift.record()), byHand.get(RecordArea.GYM), zone, catalog), gone.get(RecordArea.GYM))
                    .ifPresent(row -> beaten.add(new BeatenRecord(row, lift.wasKg(), gain)));
        }
        beaten.sort(java.util.Comparator.comparingDouble(BeatenRecord::gain).reversed());
        return List.copyOf(beaten);
    }

    /**
     * The one row that shows a number the application saw, unless the athlete took it away or it only equals a record they
     * wrote down with an earlier day.
     */
    private static java.util.Optional<RecordRow> detected(List<RecordRow> rows, Set<String> gone) {
        return rows.stream().filter(row -> !row.isMine() && !equalsAnOlderOne(row))
                .filter(row -> gone == null || !gone.contains(key(row.name()))).findFirst();
    }

    /** Written on the same day it may be this very performance, and without a day nothing says it came first. */
    private static boolean equalsAnOlderOne(RecordRow row) {
        RecordMine mine = row.mine();
        if (mine == null || mine.achievedOn() == null || row.when() == null || !mine.achievedOn().isBefore(row.when())) {
            return false;
        }
        return row.value().equals(mine.typed()) || row.value().equals(mine.typed() + " kg");
    }

    /**
     * Una pagina di record per area, più quanti ce ne sono in tutto.
     *
     * <p><b>La fetta si taglia qui e non nella query</b>, ed è una decisione. Le righe di un'area
     * non sono righe di una tabella: sono il risultato della fusione di tre sorgenti — le attività,
     * le serie spuntate e quello che l'atleta ha scritto a mano — e l'ordine finale lo decide la
     * fusione. Paginare in SQL vorrebbe dire paginare tre query che poi si mescolano, cioè una
     * pagina che può contenere nove righe o dodici a seconda di quante si accoppiano.
     *
     * <p>Quello che questo protegge è <b>la pagina</b>: dieci righe rese vogliono dire dieci fogli
     * nel documento invece di trecento. La lettura resta una query per sorgente, indicizzata e su
     * un solo atleta — un elenco di seicento massimali è centinaia di righe, non centinaia di
     * query, ed è la differenza che conta.
     *
     * <p><b>Nessun tetto sulla lettura</b>, di proposito: un tetto senza pager nasconde le righe e
     * non lo dice, ed è il difetto che gli infortuni avevano. Il pager è il tetto.
     *
     * @param open l'area che si sta sfogliando; le altre restano sulla prima pagina, perché il
     *     numero di pagina nell'indirizzo è uno solo e appartiene alla carta che si è aperta
     */
    @Transactional(readOnly = true)
    public RecordsOnScreen recordsPage(UUID userId, java.time.ZoneId zone, String open, int page) {
        Map<RecordArea, List<RecordRow>> everything = records(userId, zone);
        Map<RecordArea, List<RecordRow>> shown = new java.util.LinkedHashMap<>();
        Map<RecordArea, Integer> total = new java.util.LinkedHashMap<>();
        int shownPage = Pages.within(page);

        for (var entry : everything.entrySet()) {
            List<RecordRow> rows = entry.getValue();
            total.put(entry.getKey(), rows.size());
            int from = entry.getKey().id().equals(open) ? Pages.within(page) * A_PAGE : 0;
            // Una pagina oltre la fine non è un errore: è un indirizzo vecchio, o una riga
            // cancellata mentre la si guardava. Si torna alla prima invece di mostrare il vuoto - e
            // lo si dice al pager, che portava il numero chiesto: «pagina 10.000» sulle prime righe,
            // senza «Successivi» (scan, giro 5).
            if (from >= rows.size()) {
                from = 0;
                if (entry.getKey().id().equals(open)) {
                    shownPage = 0;
                }
            }
            shown.put(entry.getKey(), rows.subList(from, Math.min(from + A_PAGE, rows.size())));
        }
        return new RecordsOnScreen(shown, total, shownPage);
    }

    /** Quello che la schermata dei record riceve: le righe da mostrare, quante sono, dove siamo. */
    public record RecordsOnScreen(Map<RecordArea, List<RecordRow>> rows,
            Map<RecordArea, Integer> total, int page) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public RecordsOnScreen {
            rows = rows == null ? null : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(rows));
            total = total == null ? null : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(total));
        }
    }

    /**
     * Una riga per distanza, dal chilometro alla maratona.
     *
     * <p><b>Adesso si accoppiano.</b> Finché il nome di un record di corsa era testo dell'atleta non
     * c'era modo di sapere che «1 Km» fosse la stessa cosa del chilometro misurato, e infatti sullo
     * schermo erano due righe. Il modulo offre le cinque distanze in un menu, quindi quello che
     * viene salvato è l'id di una di esse e l'accoppiamento è <b>esatto</b>, come in palestra.
     *
     * <p>L'ordine è quello delle distanze — <i>«valori ordinati dal più piccolo al più grande,
     * sempre»</i> — e non quello in cui capita: i tempi calcolati arrivano già in fila dalla query,
     * ma uno scritto a mano che si aggiunge in coda spezzava la fila.
     *
     * <p>Quello che un elenco chiuso non copre resta in fondo: i record scritti prima che il menu
     * esistesse portano un nome libero («10k Manesseno»), e indovinare che sia una distanza vuol
     * dire, il giorno che si sbaglia, nascondere un record dietro un altro.
     */
    private static List<RecordRow> runRows(List<PersonalRecord> calculated,
            List<AthleteRecord> byHand, java.time.ZoneId zone) {
        Map<String, AthleteRecord> mine = new java.util.LinkedHashMap<>();
        List<AthleteRecord> freeText = new java.util.ArrayList<>();
        for (AthleteRecord written : byHand == null ? List.<AthleteRecord>of() : byHand) {
            RunDistance distance = RunDistance.from(written.getLabel());
            if (distance == null) {
                freeText.add(written);
            } else {
                mine.put(distance.id(), written);
            }
        }

        Map<String, PersonalRecord> measured = new java.util.LinkedHashMap<>();
        for (PersonalRecord best : calculated) {
            measured.put(best.distance(), best);
        }

        List<RecordRow> rows = new java.util.ArrayList<>();
        for (RunDistance distance : RunDistance.values()) {
            PersonalRecord best = measured.get(distance.id());
            AthleteRecord written = mine.get(distance.id());
            if (best == null && written == null) {
                continue;
            }
            // Il piu' basso vince: un tempo e' un record quando nessun altro e' migliore, da
            // qualunque parte venga.
            boolean handWins = best == null
                    || (written != null && written.getValue().intValue() < best.seconds());
            rows.add(new RecordRow("records." + distance.id(), null,
                    handWins ? written.getMeasure().format(written.getValue())
                            : best.timeAsWritten(),
                    handWins ? writtenOn(written, zone) : best.when(),
                    handWins ? PersonalRecord.HAND : best.origin(),
                    written == null ? null : mineOf(written),
                    // L'ordine della corsa sono i METRI, non il tempo: le cinque distanze si
                    // leggono dalla piu' corta alla piu' lunga, e il tempo di una maratona e' il
                    // numero piu' grande ma la maratona non e' il record "piu' grande" di nessuno.
                    BigDecimal.valueOf(distance.metres()), app.myono.model.RecordMeasure.TIME));
        }
        rows.addAll(handRows(freeText, zone));
        return rows;
    }

    /**
     * Un esercizio, una riga: il carico più alto fra quello spuntato e quello dichiarato.
     *
     * <p>L'ordine è il <b>carico</b> — <i>«valori ordinati dal più piccolo al più grande,
     * sempre»</i> — e non il nome: un elenco alfabetico di trentuno massimali non risponde a
     * nessuna domanda.
     */
    static List<RecordRow> gymRows(List<GymRecord> lifted, List<AthleteRecord> byHand,
            java.time.ZoneId zone, ExerciseCatalog catalog) {
        Map<String, RecordMine> mine = new java.util.LinkedHashMap<>();
        Map<String, AthleteRecord> rawMine = new java.util.LinkedHashMap<>();
        for (AthleteRecord written : byHand == null ? List.<AthleteRecord>of() : byHand) {
            // Un nome del catalogo, o un suo sinonimo, è l'esercizio: «Bench press» scritto a mano e la «Panca piana
            // con bilanciere» spuntata in palestra sono una riga (05/10, lotto 6). Il menu a tendina del modulo dà
            // proprio uno di quei nomi.
            String key = catalog.named(written.getLabel()).map(exercise -> "c:" + exercise.id())
                    .filter(exercise -> !rawMine.containsKey(exercise))
                    // Due scritti a mano per lo stesso esercizio restano due righe: con la stessa chiave il secondo
                    // coprirebbe il primo, e un record dell'atleta sparirebbe dalla pagina.
                    .orElse(key(written.getLabel()));
            mine.put(key, mineOf(written));
            rawMine.put(key, written);
        }

        List<RecordRow> rows = new java.util.ArrayList<>();
        java.util.Set<String> paired = new java.util.HashSet<>();
        for (GymRecord lift : lifted) {
            String key = lift.catalogId() != null ? "c:" + lift.catalogId() : key(lift.exercise());
            AthleteRecord written = rawMine.get(key);
            paired.add(key);
            boolean handWins = written != null
                    && written.getValue().compareTo(lift.weightKg()) > 0;
            rows.add(new RecordRow(null, lift.exercise(),
                    handWins ? RecordArea.GYM.measure().format(written.getValue())
                            : lift.loadAsWritten(),
                    handWins ? writtenOn(written, zone) : lift.when(),
                    handWins ? PersonalRecord.HAND : PersonalRecord.DETECTED,
                    mine.get(key),
                    handWins ? written.getValue() : lift.weightKg(), app.myono.model.RecordMeasure.LOAD));
        }
        // Quelli che l'applicazione non ha mai visto restano righe loro.
        for (var entry : rawMine.entrySet()) {
            if (!paired.contains(entry.getKey())) {
                rows.add(rowOf(entry.getValue(), zone));
            }
        }
        rows.sort(java.util.Comparator.comparing(RecordRow::numberForOrder,
                java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));
        return rows;
    }

    /** Quelli scritti a mano e basta, dal piu' piccolo al piu' grande. */
    private static List<RecordRow> handRows(List<AthleteRecord> byHand, java.time.ZoneId zone) {
        if (byHand == null) {
            return List.of();
        }
        return byHand.stream()
                .sorted(java.util.Comparator.comparing(AthleteRecord::getValue))
                .map(written -> rowOf(written, zone))
                .toList();
    }

    private static RecordRow rowOf(AthleteRecord written, java.time.ZoneId zone) {
        // La distanza piu' lunga ha un nome fisso, detto nella lingua dell'atleta (records.longest).
        boolean longest = app.myono.model.RecordChoice.LONGEST.equals(written.getLabel());
        return new RecordRow(longest ? "records.longest" : null, longest ? null : written.getLabel(),
                written.getMeasure().format(written.getValue()),
                writtenOn(written, zone), PersonalRecord.HAND, mineOf(written), written.getValue(),
                written.getMeasure());
    }

    /**
     * Il giorno in cui la riga è entrata in elenco, nel fuso dell'atleta.
     *
     * <p>Non {@code achievedOn}, che è il giorno in cui la prestazione è SUCCESSA e può essere di
     * dieci anni fa: quello si legge e si corregge dentro al foglio, in un campo suo.
     */
    private static java.time.LocalDate writtenOn(AthleteRecord written, java.time.ZoneId zone) {
        return written.getWrittenAt().atZone(zone).toLocalDate();
    }

    private static RecordMine mineOf(AthleteRecord written) {
        return new RecordMine(written.getId(), written.getMeasure().asTyped(written.getValue()),
                written.getMeasure() == app.myono.model.RecordMeasure.TIME
                        ? written.getValue().intValue() : null,
                written.getAchievedOn());
    }

    /** La stessa chiave della query dei massimali: senza maiuscole e senza spazi ai bordi. */
    private static String key(String name) {
        return name == null ? "" : name.strip().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Com'è finito un salvataggio di un record, e quale frase lo dice.
     *
     * <p>Nasce il 27/09 (taglio 8, D4): {@code declare} rispondeva «vuoto» a ogni rifiuto e il
     * controller non lo guardava, quindi un «110 kg» nel carico, o il foglio di un record calcolato
     * salvato con la sola data, tornavano alla carta come salvati - niente scritto, niente detto.
     */
    public enum RecordOutcome {
        SAVED(null),
        /** Il nome manca, o la distanza del menu non è una delle cinque. */
        NO_NAME("records.error.name"),
        /** Un campo di numero non ha la sua forma. */
        UNREADABLE("records.error.shape"),
        /** Il numero della misura dell'area manca, o non è un record possibile (zero, oltre il tetto). */
        NO_NUMBER("records.error.number"),
        /** Il record da correggere non c'è, o non è dell'atleta. */
        NOT_FOUND(null);

        private final String sentence;

        RecordOutcome(String sentence) {
            this.sentence = sentence;
        }

        /** La chiave della frase, o null dove non c'è niente da dire. */
        public String sentence(app.myono.model.RecordMeasure measure) {
            return this == NO_NUMBER ? sentence + "." + measure.id() : sentence;
        }
    }

    /**
     * Ne scrive uno a mano.
     *
     * <p><b>Un rifiuto non scrive niente, e dice perché</b> (27/09, taglio 8, D4). Era «il numero
     * arriva come testo e illeggibile vuol dire non l'ha detto», e un record illeggibile spariva in
     * silenzio; adesso la forma sta in {@link RecordForm}, la pagina la chiede con un {@code pattern}, e
     * quello che non la rispetta torna nel foglio com'era scritto, con la frase.
     *
     * <p>Il numero lo sceglie l'area: il carico dove è a carico, i metri dove è a distanza, le tre
     * caselle dove è a tempo. Due campi con lo stesso nome {@code value} partivano tutti e due, e Spring
     * li univa con la virgola: un nuoto da 1500 m si salvava 0,15 m (critica al piano, E1).
     */
    @Transactional
    public RecordOutcome declare(UUID userId, RecordForm typed) {
        // La voce della tendina: l'area, o la sua distanza piu' lunga (05/10), che ha un nome fisso e la misura in metri.
        app.myono.model.RecordChoice choice = app.myono.model.RecordChoice.from(typed.area());
        RecordArea where = choice.area();
        // Dove l'elenco e' chiuso vale il menu, e la casella di testo - che senza script e' ancora
        // li' - viene ignorata: due nomi per la stessa cosa sono due righe per la stessa cosa, ed e'
        // esattamente il difetto che il menu e' li' per chiudere.
        String named = choice.longest() ? app.myono.model.RecordChoice.LONGEST : nameIn(where, typed);
        if (named == null) {
            return RecordOutcome.NO_NAME;
        }
        if (!typed.readable()) {
            return RecordOutcome.UNREADABLE;
        }
        BigDecimal number = typed.numberFor(choice.measure());
        if (number == null) {
            return RecordOutcome.NO_NUMBER;
        }
        // Tagliato come lo taglia la pagina (TextLimits): senza, una richiesta scritta a mano
        // arrivava a label VARCHAR(120) e diventava un 500.
        declared.save(new AthleteRecord(userId, choice,
                TextLimits.clip(named, TextLimits.RECORD_LABEL), number, typed.achievedOn()));
        return RecordOutcome.SAVED;
    }

    /**
     * Ne corregge uno scritto a mano.
     *
     * <p>Chiesto così: <i>«pennina per modificarlo, se faccio un nuovo record devo poterlo
     * scrivere»</i>. Un record si batte, e ribatterlo non deve voler dire cancellare la riga e
     * riscriverla da capo con la sua data.
     *
     * <p><b>La stessa regola del modulo che lo crea</b>: un campo che non ha la sua forma, o il numero
     * che manca, rifiutano tutto e non scrivono niente. Fino al 27/09 qui «un campo illeggibile lascia
     * stare quel campo», e «1.0» nelle ore con 30 minuti scriveva 0:30:00 sopra al tempo - un numero
     * sbagliato scritto, non un campo lasciato stare (critica al piano, E6). Chi corregge la data e
     * sbaglia il numero ritrova il foglio com'era scritto, con la frase.
     *
     * <p>L'area non si cambia: è lei a decidere la misura, e spostare un tempo di Hyrox in palestra
     * vorrebbe dire un carico di 4360 kg. Chi ha sbagliato area toglie e riscrive — due gesti per
     * una cosa che si fa una volta.
     */
    @Transactional
    public RecordOutcome rewrite(UUID userId, UUID recordId, RecordForm typed) {
        var found = declared.findByIdAndUserId(recordId, userId);
        if (found.isEmpty()) {
            return RecordOutcome.NOT_FOUND;
        }
        AthleteRecord record = found.get();
        if (!typed.readable()) {
            return RecordOutcome.UNREADABLE;
        }
        BigDecimal number = typed.numberFor(record.getMeasure());
        if (number == null) {
            return RecordOutcome.NO_NUMBER;
        }
        // La distanza piu' lunga tiene il suo nome fisso: il foglio di correzione non lo manda, e non si rinomina.
        String named = app.myono.model.RecordChoice.LONGEST.equals(record.getLabel()) ? null : nameIn(record.getArea(), typed);
        record.rewrite(named == null ? null : TextLimits.clip(named, TextLimits.RECORD_LABEL), number,
                typed.achievedOn());
        return RecordOutcome.SAVED;
    }

    /** Il nome del record in quest'area: la distanza del menu dove l'elenco è chiuso, se no quello scritto. */
    private static String nameIn(RecordArea where, RecordForm typed) {
        String named = where.fixedLabels().isEmpty()
                ? typed.label()
                : java.util.Optional.ofNullable(RunDistance.from(typed.distance()))
                        .map(RunDistance::id).orElse(null);
        return named == null || named.isBlank() ? null : named.strip();
    }

    /**
     * Toglie un record, scritto a mano o calcolato.
     *
     * <p>Chiesto così: <i>«inserisci bottone "elimina record" da tutti i record»</i>. I due casi
     * sono due cose diverse e il bottone è uno solo, che è come deve essere — chi lo preme vuole
     * che quella riga non ci sia più, e non gli interessa da dove veniva:
     *
     * <ul>
     *   <li><b>Scritto a mano:</b> si cancella la riga. Se domani lo riscrive, ricompare.</li>
     *   <li><b>Calcolato:</b> non c'è nessuna riga da cancellare — è il risultato di una query
     *       sulle attività e sulle serie spuntate. Cancellarlo vorrebbe dire buttare
     *       l'allenamento per togliere un numero sbagliato. Si registra invece la decisione, che
     *       è quello che l'atleta ha davvero espresso.</li>
     * </ul>
     *
     * <p>Le due cose insieme e non in alternativa: su una riga dove il calcolato e lo scritto a mano
     * parlano della stessa cosa, toglierne uno solo la lascerebbe lì con l'altro numero.
     *
     * <p><b>Due volte è una volta</b>: la decisione si scrive con {@link HiddenRecordRepository#hideOnce},
     * e la X premuta due volte non è più una pagina d'errore (taglio 8, D8).
     */
    @Transactional
    public void forget(UUID userId, UUID recordId, String area, String label) {
        if (recordId != null) {
            declared.deleteByIdAndUserId(recordId, userId);
        }
        RecordArea where = RecordArea.from(area);
        String named = TextLimits.clip(label, TextLimits.RECORD_LABEL);
        if (named != null) {
            hidden.hideOnce(UUID.randomUUID(), userId, where.name(), named);
        }
    }

    // ------------------------------------------------------------- gli infortuni

    /**
     * Una pagina di infortuni, dal più recente.
     *
     * <p>Erano cinquanta e senza pager, quindi il cinquantunesimo non esisteva per nessuno.
     */
    @Transactional(readOnly = true)
    public List<AthleteInjury> injuries(UUID userId, int page) {
        return injuries.findByUserIdOrderByStartedOnDescIdDesc(userId,
                PageRequest.of(Pages.within(page), A_PAGE));
    }

    /** Gli id degli infortuni di una pagina, per chi cerca quello che vi è legato (i referti, 20/11). */
    public static List<UUID> idsOf(List<AthleteInjury> rows) {
        return rows.stream().map(AthleteInjury::getId).toList();
    }

    /**
     * L'infortunio di questa pagina che l'indirizzo chiede ({@code ?infortunio=<id>}), se c'è. Qui e non
     * nel controller, che le entità non le vede; e sulle righe già lette per l'atleta, quindi un id non
     * suo, o non di questa pagina, o che non è un id, non trova niente e non costa una query.
     */
    public static java.util.Optional<UUID> onThePage(List<AthleteInjury> page, String asked) {
        return page.stream().map(AthleteInjury::getId)
                .filter(id -> id.toString().equals(asked)).findFirst();
    }

    /** Quanti ne ha in tutto: è il numero che dice se c'è una pagina dopo. */
    @Transactional(readOnly = true)
    public long injuryCount(UUID userId) {
        return injuries.countByUserId(userId);
    }

    /**
     * Quelli ancora aperti: è la domanda che serve al coach, ed è diversa dall'elenco. La legge
     * {@link OpenInjuries}, per tutti i coach.
     */
    @Transactional(readOnly = true)
    public List<AthleteInjury> openInjuries(UUID userId) {
        return injuries.findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc(userId);
    }

    /**
     * «Ci convivo, mi alleno normalmente» (30/11, V268, DA-FARE §115 F): da lì l'infortunio non alleggerisce e non porta
     * cautele, resta solo il divieto del carico pesante sulla sua zona.
     *
     * @return se l'infortunio era aperto e suo
     */
    @Transactional
    public boolean liveWith(UUID userId, UUID injuryId) {
        return injuryId != null && injuries.markLivesWith(injuryId, userId) == 1;
    }

    /**
     * Quanti infortuni aperti può avere un atleta. Deciso da Luca il 25/09: <i>«Massimo 10
     * infortuni aperti, poi ti dice che non puoi»</i>. Quelli guariti non contano: restano nello
     * storico. Senza un tetto la home e ogni coach li leggevano tutti a ogni richiesta (scan S-237).
     */
    public static final int MOST_OPEN_INJURIES = 10;

    /** Vero finché ne ha meno di {@value #MOST_OPEN_INJURIES} aperti. */
    @Transactional(readOnly = true)
    public boolean hasRoomForAnOpenInjury(UUID userId) {
        return injuries.countByUserIdAndResolvedOnIsNull(userId) < MOST_OPEN_INJURIES;
    }

    /**
     * Ne scrive uno nuovo, aperto - o niente, quando il nome o la data mancano o quando ne ha già
     * {@value #MOST_OPEN_INJURIES} aperti. Il tetto sta qui e non nella pagina, così vale per il
     * coach e per ogni strada che verrà. Due richieste nello stesso istante possono passarlo di uno:
     * un undicesimo scritto con due dita contemporaneamente non vale un lucchetto.
     */
    @Transactional
    public java.util.Optional<UUID> hurt(UUID userId, String name, LocalDate startedOn,
            String note) {
        return hurt(userId, name, startedOn, note, null, null);
    }

    /**
     * Lo stesso, con la zona e il lato del dolore da cui nasce (lotto 3, 06/10): un dolore di sette giorni segnato fra
     * gli infortuni, e il consiglio in palestra che continua (V145).
     */
    public java.util.Optional<UUID> hurt(UUID userId, String name, LocalDate startedOn, String note,
            app.myono.model.BodyArea area, app.myono.model.BodyArea.Side side) {
        if (name == null || name.isBlank() || startedOn == null || !hasRoomForAnOpenInjury(userId)) {
            return java.util.Optional.empty();
        }
        // Tagliati come li taglia la pagina (TextLimits): senza, una richiesta scritta a mano
        // arrivava a name VARCHAR(120) e note VARCHAR(1000) e diventava un 500.
        AthleteInjury injury = new AthleteInjury(userId,
                TextLimits.clip(name, TextLimits.INJURY_NAME), startedOn,
                TextLimits.clip(note, TextLimits.INJURY_NOTE));
        injury.locate(area, side);
        injuries.save(injury);
        // The coach reads it now, in the background: how often to ask, what it is and where to mark it on the silhouette.
        published.publishEvent(new app.myono.event.InjuryToRead(userId, injury.getId()));
        return java.util.Optional.of(injury.getId());
    }

    /** Com'è finito «Segna risolto» o «No, è ancora aperto». */
    public enum Healing {
        DONE,
        /** Riaprirlo passerebbe i {@value HistoryAndRecordsService#MOST_OPEN_INJURIES} aperti. */
        FULL,
        /** Il giorno della guarigione viene prima di quello in cui è cominciato. */
        BEFORE_START,
        /** Non c'è, o non è dell'atleta. */
        NOT_FOUND
    }

    /**
     * Lo segna guarito, o lo riapre.
     *
     * <p>Riaprirlo deve essere possibile: una spunta messa con il pollice su un infortunio che non
     * è passato è un errore normale, e un'applicazione che non lo lascia disfare costringe a
     * cancellare e riscrivere tutto. Ma riaprirne uno è averne uno aperto in più, quindi con
     * {@value #MOST_OPEN_INJURIES} già aperti non si riapre.
     *
     * <p><b>Un giorno prima dell'inizio si rifiuta prima di toccare la riga</b> (27/09, taglio 8, D6).
     * L'entità lo scriveva {@code null}, cioè «ancora aperto»: su un infortunio aperto non succedeva
     * niente, e su uno guarito lo <i>riapriva</i> in silenzio - e il coach tornava a tenerne conto.
     *
     * <p><b>Uno aperto, nato da un dolore, che guarisce rimette le sedute del dolore</b> (04/11, DA-FARE §54 difetto b):
     * {@link #noLongerOpen}. Vale per ogni strada che arriva qui - la spunta della pagina, il coach, il decimo infortunio.
     */
    @Transactional
    public Healing healed(UUID userId, UUID injuryId, LocalDate when) {
        return injuries.findByIdAndUserId(injuryId, userId).map(injury -> {
            if (when != null && when.isBefore(injury.getStartedOn())) {
                return Healing.BEFORE_START;
            }
            if (when == null && injury.isResolved() && !hasRoomForAnOpenInjury(userId)) {
                return Healing.FULL;
            }
            boolean wasOpen = !injury.isResolved();
            injury.resolvedOn(when);
            if (wasOpen && when != null) {
                noLongerOpen(userId, injury);
            }
            return Healing.DONE;
        }).orElse(Healing.NOT_FOUND);
    }

    /**
     * Lo toglie. Uno aperto nato da un dolore rimette le sedute del dolore come uno guarito ({@link #noLongerOpen}): la X
     * di un dolore lo fa dal 03/11, e un infortunio tolto lascerebbe le sue alleggerite senza più nessuno che le rimetta.
     */
    @Transactional
    public void forgetInjury(UUID userId, UUID injuryId) {
        injuries.findByIdAndUserId(injuryId, userId).filter(injury -> !injury.isResolved())
                .ifPresent(injury -> noLongerOpen(userId, injury));
        injuries.deleteByIdAndUserId(injuryId, userId);
    }

    /**
     * Un infortunio aperto con la zona e il lato di un dolore (V145) non lo è più: lo si dice con
     * {@link app.myono.event.InjuryHealed}, e le sedute che quel dolore aveva alleggerito o tolto tornano com'erano
     * (04/11). Il dolore, diventato infortunio, se n'era andato senza rimetterle: l'infortunio governava, e quando
     * guariva non le rimetteva nessuno. Uno scritto per nome non ha sedute legate: niente da dire.
     */
    private void noLongerOpen(UUID userId, AthleteInjury injury) {
        if (injury.getBodyArea() != null && injury.getBodySide() != null) {
            published.publishEvent(new app.myono.event.InjuryHealed(userId, injury.getBodyArea(),
                    injury.getBodySide()));
        }
    }
}
