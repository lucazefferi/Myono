package app.hybrx.service;

import app.hybrx.dto.Pages;
import app.hybrx.dto.TextLimits;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.GymRecord;
import app.hybrx.dto.PersonalRecord;
import app.hybrx.dto.RecordMine;
import app.hybrx.dto.RecordRow;
import app.hybrx.model.AthleteInjury;
import app.hybrx.model.AthleteRecord;
import app.hybrx.model.RecordArea;
import app.hybrx.model.RunDistance;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.AthleteInjuryRepository;
import app.hybrx.repository.AthleteRecordRepository;
import app.hybrx.repository.GymRecordRepository;
import app.hybrx.repository.HiddenRecordRepository;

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

    public HistoryAndRecordsService(ActivityQueryRepository activities, GymRecordRepository lifts,
            AthleteRecordRepository declared, AthleteInjuryRepository injuries,
            HiddenRecordRepository hidden) {
        this.activities = activities;
        this.lifts = lifts;
        this.declared = declared;
        this.injuries = injuries;
        this.hidden = hidden;
    }

    // ---------------------------------------------------------------- i record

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
        Map<RecordArea, List<AthleteRecord>> byHand = declared
                .findByUserIdOrderByAreaAscLabelAsc(userId).stream()
                .collect(Collectors.groupingBy(AthleteRecord::getArea,
                        java.util.LinkedHashMap::new, Collectors.toList()));

        // Quello che l'atleta ha tolto, letto una volta: una query, non una per riga.
        Map<RecordArea, java.util.Set<String>> tolti = new java.util.EnumMap<>(RecordArea.class);
        for (var gone : hidden.findByUserId(userId)) {
            tolti.computeIfAbsent(gone.getArea(), a -> new java.util.HashSet<>())
                    .add(key(gone.getLabel()));
        }

        Map<RecordArea, List<RecordRow>> everything = new java.util.LinkedHashMap<>();
        for (RecordArea area : RecordArea.values()) {
            List<RecordRow> rows = switch (area) {
                case RUN -> runRows(activities.records(userId, zone), byHand.get(area), zone);
                case GYM -> gymRows(lifts.bestLifts(userId, zone, TrainingPlanService.NEW_EXERCISE_NAME), byHand.get(area), zone);
                default -> handRows(byHand.get(area), zone);
            };
            // Il nascondiglio vale solo su ciò che è CALCOLATO: una riga scritta a mano si toglie
            // togliendola, e se l'atleta la riscrive deve ricomparire. Altrimenti "elimina" su un
            // record scritto a mano diventerebbe un divieto a scriverlo di nuovo.
            java.util.Set<String> gone = tolti.getOrDefault(area, java.util.Set.of());
            rows = rows.stream()
                    .filter(row -> row.isMine() || !gone.contains(key(row.name())))
                    .toList();
            if (!rows.isEmpty()) {
                everything.put(area, rows);
            }
        }
        return everything;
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
                    BigDecimal.valueOf(distance.metres())));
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
    private static List<RecordRow> gymRows(List<GymRecord> lifted, List<AthleteRecord> byHand,
            java.time.ZoneId zone) {
        Map<String, RecordMine> mine = new java.util.LinkedHashMap<>();
        Map<String, AthleteRecord> rawMine = new java.util.LinkedHashMap<>();
        for (AthleteRecord written : byHand == null ? List.<AthleteRecord>of() : byHand) {
            mine.put(key(written.getLabel()), mineOf(written));
            rawMine.put(key(written.getLabel()), written);
        }

        List<RecordRow> rows = new java.util.ArrayList<>();
        java.util.Set<String> paired = new java.util.HashSet<>();
        for (GymRecord lift : lifted) {
            String key = key(lift.exercise());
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
                    handWins ? written.getValue() : lift.weightKg()));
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
        return new RecordRow(null, written.getLabel(),
                written.getMeasure().format(written.getValue()),
                writtenOn(written, zone), PersonalRecord.HAND, mineOf(written), written.getValue());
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
                written.getMeasure() == app.hybrx.model.RecordMeasure.TIME
                        ? written.getValue().intValue() : null,
                written.getAchievedOn());
    }

    /** La stessa chiave della query dei massimali: senza maiuscole e senza spazi ai bordi. */
    private static String key(String name) {
        return name == null ? "" : name.strip().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Ne scrive uno a mano.
     *
     * <p>Il numero arriva come testo e <b>illeggibile vuol dire «non l'ha detto»</b>: un tempo
     * battuto {@code 42:07} e un carico battuto {@code 82,5} sono due formati diversi della stessa
     * casella, e rifiutare il modulo per uno dei due è il modo di non ricevere mai il record.
     *
     * @return vuoto quando non c'è né un nome né un numero leggibile
     */
    @Transactional
    public java.util.Optional<UUID> declare(UUID userId, String area, String label, String distance,
            String value, String hours, String minutes, String seconds, LocalDate achievedOn) {
        RecordArea where = RecordArea.from(area);
        // Dove l'elenco e' chiuso vale il menu, e la casella di testo - che senza script e' ancora
        // li' - viene ignorata: due nomi per la stessa cosa sono due righe per la stessa cosa, ed e'
        // esattamente il difetto che il menu e' li' per chiudere.
        String named = where.fixedLabels().isEmpty()
                ? label
                : java.util.Optional.ofNullable(RunDistance.from(distance))
                        .map(RunDistance::id).orElse(null);
        if (named == null || named.isBlank()) {
            return java.util.Optional.empty();
        }
        Integer fromParts = secondsFromParts(hours, minutes, seconds);
        BigDecimal number = where.measure() == app.hybrx.model.RecordMeasure.TIME
                && fromParts != null
                ? BigDecimal.valueOf(fromParts)
                // Piu' lungo di quanto la pagina lascia scrivere non e' un valore da leggere.
                : TextLimits.fits(value, TextLimits.RECORD_VALUE) ? numberFor(where, value) : null;
        if (number == null) {
            return java.util.Optional.empty();
        }
        // Tagliato come lo taglia la pagina (TextLimits): senza, una richiesta scritta a mano
        // arrivava a label VARCHAR(120) e diventava un 500.
        AthleteRecord record = new AthleteRecord(userId, where,
                TextLimits.clip(named, TextLimits.RECORD_LABEL), number, achievedOn);
        declared.save(record);
        return java.util.Optional.of(record.getId());
    }

    /**
     * Ne corregge uno scritto a mano.
     *
     * <p>Chiesto così: <i>«pennina per modificarlo, se faccio un nuovo record devo poterlo
     * scrivere»</i>. Un record si batte, e ribatterlo non deve voler dire cancellare la riga e
     * riscriverla da capo con la sua data.
     *
     * <p><b>Un campo illeggibile lascia stare quel campo</b>, non rifiuta il modulo: è la stessa
     * regola del modulo che lo crea e di quello del risultato di una gara. Correggere la data e
     * sbagliare a ribattere il numero deve salvare la data, non perdere tutto.
     *
     * <p>L'area non si cambia: è lei a decidere la misura, e spostare un tempo di Hyrox in palestra
     * vorrebbe dire un carico di 4360 kg. Chi ha sbagliato area toglie e riscrive — due gesti per
     * una cosa che si fa una volta.
     *
     * @return falso quando quel record non è di questo atleta, o non esiste
     */
    @Transactional
    public boolean rewrite(UUID userId, UUID recordId, String label, String distance, String value,
            String hours, String minutes, String seconds, LocalDate achievedOn) {
        return declared.findByIdAndUserId(recordId, userId).map(record -> {
            String named = record.getArea().fixedLabels().isEmpty()
                    ? label
                    : java.util.Optional.ofNullable(RunDistance.from(distance))
                            .map(RunDistance::id).orElse(null);
            Integer fromParts = secondsFromParts(hours, minutes, seconds);
            BigDecimal number = record.getMeasure() == app.hybrx.model.RecordMeasure.TIME
                    && fromParts != null
                    ? BigDecimal.valueOf(fromParts)
                    : numberFor(record.getArea(), value);
            record.rewrite(named == null || named.isBlank() ? null : named.trim(), number,
                    achievedOn);
            return true;
        }).orElse(false);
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
     */
    @Transactional
    public void forget(UUID userId, UUID recordId, String area, String label) {
        if (recordId != null) {
            declared.deleteByIdAndUserId(recordId, userId);
        }
        RecordArea where = RecordArea.from(area);
        if (label != null && !label.isBlank()
                && !hidden.existsByUserIdAndAreaAndLabelIgnoreCase(userId, where, label.strip())) {
            hidden.save(new app.hybrx.model.HiddenRecord(userId, where, label.strip()));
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
        if (name == null || name.isBlank() || startedOn == null || !hasRoomForAnOpenInjury(userId)) {
            return java.util.Optional.empty();
        }
        // Tagliati come li taglia la pagina (TextLimits): senza, una richiesta scritta a mano
        // arrivava a name VARCHAR(120) e note VARCHAR(1000) e diventava un 500.
        AthleteInjury injury = new AthleteInjury(userId,
                TextLimits.clip(name, TextLimits.INJURY_NAME), startedOn,
                TextLimits.clip(note, TextLimits.INJURY_NOTE));
        injuries.save(injury);
        return java.util.Optional.of(injury.getId());
    }

    /**
     * Lo segna guarito, o lo riapre.
     *
     * <p>Riaprirlo deve essere possibile: una spunta messa con il pollice su un infortunio che non
     * è passato è un errore normale, e un'applicazione che non lo lascia disfare costringe a
     * cancellare e riscrivere tutto. Ma riaprirne uno è averne uno aperto in più, quindi con
     * {@value #MOST_OPEN_INJURIES} già aperti non si riapre.
     *
     * @return falso quando non è suo, o quando riaprirlo passerebbe il tetto
     */
    @Transactional
    public boolean healed(UUID userId, UUID injuryId, LocalDate when) {
        return injuries.findByIdAndUserId(injuryId, userId).map(injury -> {
            if (when == null && injury.isResolved() && !hasRoomForAnOpenInjury(userId)) {
                return false;
            }
            injury.resolvedOn(when);
            return true;
        }).orElse(false);
    }

    @Transactional
    public void forgetInjury(UUID userId, UUID injuryId) {
        injuries.deleteByIdAndUserId(injuryId, userId);
    }

    /**
     * Il numero di quest'area, letto dal testo — o {@code null}, che vuol dire «non l'ha detto».
     *
     * <p>In un posto solo perché lo chiedono in due, chi scrive e chi corregge: due letture dello
     * stesso campo divergono al primo formato aggiunto da una parte sola, e il formato di questi
     * campi è l'unica cosa che decide se un record entra o sparisce.
     */
    private static BigDecimal numberFor(RecordArea area, String value) {
        return switch (area.measure()) {
            case TIME -> {
                Integer seconds = Durations.secondsFrom(value);
                yield seconds == null ? null : BigDecimal.valueOf(seconds);
            }
            case LOAD -> positive(value, 1000);
            case DISTANCE -> positive(value, 1000000);
        };
    }

    /**
     * Il tempo battuto in tre caselle: ore, minuti, secondi.
     *
     * <p><i>«"Il numero" non vuol dire niente; con discipline di velocità deve chiedere "il tuo
     * tempo" e tre sezioni apposite h:m:s.»</i> Tre caselle non hanno un formato da indovinare — non
     * c'è differenza fra {@code 42:07} e {@code 1:42}, e non c'è modo di scrivere un tempo che il
     * server legga come un altro.
     *
     * <p><b>Tutte e tre vuote vuol dire «non l'ha detto»</b>, e si torna al campo unico: il modulo
     * che corregge un carico manda un numero solo, e questo metodo deve poter dire «qui non c'è un
     * tempo» senza inventarne uno da zero.
     *
     * <p>Nessun vincolo sui minuti e sui secondi: chi scrive «90» nei minuti intende un'ora e
     * mezza, e rifiutarlo vorrebbe dire rimandarlo a fare una divisione a mano.
     */
    private static Integer secondsFromParts(String hours, String minutes, String seconds) {
        Integer h = digits(hours);
        Integer m = digits(minutes);
        Integer s = digits(seconds);
        if (h == null && m == null && s == null) {
            return null;
        }
        long total = (h == null ? 0L : h) * 3600L + (m == null ? 0L : m) * 60L
                + (s == null ? 0L : s);
        return total > 0 && total <= 24 * 3600L ? (int) total : null;
    }

    private static Integer digits(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            int value = Integer.parseInt(typed.strip());
            return value >= 0 && value <= 86400 ? value : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static BigDecimal positive(String typed, int most) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            BigDecimal value = app.hybrx.dto.Decimals.parse(typed);
            return value.signum() > 0 && value.compareTo(BigDecimal.valueOf(most)) <= 0
                    ? value : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
