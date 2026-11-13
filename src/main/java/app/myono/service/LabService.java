package app.myono.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.LabLine;
import app.myono.dto.LabReading;
import app.myono.dto.LabReportRow;
import app.myono.dto.LabTrendView;
import app.myono.dto.TextLimits;
import app.myono.model.LabAnalyte;
import app.myono.repository.LabRepository;
import app.myono.util.IdGenerator;

/**
 * Le analisi dell'atleta (25/10): il consenso, il salvataggio di quello che ha controllato, la pagina e la pagina di
 * un esame.
 *
 * <p><b>Il server ricontrolla tutto quello che il foglio manda.</b> Il foglio «Controlla i valori» è un modulo: i numeri
 * li ha scritti il modello e li può aver cambiati l'atleta, o chiunque mandi la richiesta a mano. Ogni numero si
 * rilegge ({@link LabLine#parse}), ogni testo si taglia alla sua colonna, la data non è nel futuro, e la chiave di un
 * esame la decide il server ({@link #keyOf}): quella nascosta nel modulo vale solo se è del catalogo e il nome è ancora
 * quello che il modello aveva letto.
 */
@Service
public class LabService {

    private static final Logger log = LoggerFactory.getLogger(LabService.class);

    /** Quanti valori al più in un referto: un check-up completo ne ha una cinquantina. */
    public static final int MAX_VALUES = 80;

    /** La forma di una chiave nell'indirizzo della pagina di un esame. */
    private static final Pattern KEY = Pattern.compile("[a-z0-9-]{1," + LabAnalyte.KEY_LENGTH + "}");

    /** Una riga del foglio, come arriva: tutto testo, e niente ancora controllato. */
    public record Row(String key, String read, String name, String value, String unit, String low, String high,
            boolean dropped) implements java.io.Serializable {

        /** Una riga letta dal modello, come il foglio la mostra: i numeri con la virgola della lingua. */
        public static Row of(LabLine line, java.util.Locale locale) {
            return new Row(line.key(), line.name(), line.name(), line.valueLabel(locale),
                    line.unit() == null ? "" : line.unit(), LabLine.label(line.refLow(), locale),
                    LabLine.label(line.refHigh(), locale), false);
        }

        /** Una riga vuota, da scrivere a mano («+ Integra referto», «Scrivi a mano»). */
        public static Row empty() {
            return new Row("", "", "", "", "", "", "", false);
        }

        /** La riga come numeri, perché il foglio dica il riferimento e se il valore ci cade fuori. */
        public LabLine asLine() {
            return new LabLine(key, name, LabLine.parse(value), unit, LabLine.parse(low), LabLine.parse(high),
                    LabLine.qualifierOf(value));
        }

        /**
         * La chiave che il server darà a questa riga ({@link LabService#keyOf}), perché il foglio dica quale valore della
         * voce sostituisce; vuota per una riga senza nome.
         */
        public String resolvedKey() {
            return keyOf(name == null ? "" : name.strip(), unit, givenKey());
        }

        /**
         * La chiave che la riga porta, per {@link #keyOf}: intera finché il nome è quello letto, e del campione soltanto
         * quando l'atleta l'ha cambiato - le urine restano urine anche con un nome corretto a mano.
         */
        String givenKey() {
            String clean = name == null ? "" : name.strip();
            if (clean.equals(read == null ? "" : read.strip())) {
                return key;
            }
            return key != null && key.startsWith(LabAnalyte.URINE_PREFIX) ? LabAnalyte.URINE_PREFIX : "";
        }

        /** Una riga che l'atleta non ha toccato: tutta vuota. Non si salva e non si rifiuta. */
        public boolean untouched() {
            return blank(name) && blank(value) && blank(unit) && blank(low) && blank(high);
        }
    }

    /**
     * Il foglio «Controlla i valori»: quello che il modello ha letto, o quello che l'atleta aveva scritto quando il
     * server l'ha rifiutato. Testo, perché torna nei campi com'era.
     *
     * @param name il nome della voce: quello proposto («Analisi del» e la data), o quello scritto
     * @param read quanti valori il modello aveva letto, per la riga sopra al titolo; zero per un foglio scritto a mano
     * @param reportId la voce a cui si aggiungono i valori («+ Integra referto»); nullo per una voce nuova
     */
    public record Sheet(String name, String takenOn, String lab, List<Row> rows, int read, UUID reportId)
            implements java.io.Serializable {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Sheet {
            rows = rows == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(rows));
        }

        /** Quante righe al più nel foglio scritto a mano: quante ne tiene un referto. */
        public static final int MOST_ROWS = MAX_VALUES;

        /** Il foglio scritto a mano per una voce che c'è: tre righe vuote, e «+ Un altro esame» ne aggiunge. */
        public static Sheet blank(UUID reportId) {
            return new Sheet("", "", "", List.of(Row.empty(), Row.empty(), Row.empty()), 0, reportId);
        }

        /** Lo stesso foglio con una riga vuota in più in fondo, fino al tetto. */
        public Sheet withOneMoreRow() {
            if (rows.size() >= MOST_ROWS) {
                return this;
            }
            List<Row> more = new ArrayList<>(rows);
            more.add(Row.empty());
            return new Sheet(name, takenOn, lab, List.copyOf(more), read, reportId);
        }

        /** Quante righe si salverebbero: quelle non tolte e non vuote, per «Salvati: N valori». */
        public long kept() {
            return rows.stream().filter(row -> !row.dropped() && !row.untouched()).count();
        }

        /** Se il foglio aggiunge valori a una voce che c'è, invece di crearne una. */
        public boolean adds() {
            return reportId != null;
        }

        /**
         * Il foglio di una lettura: la data del referto, o vuota se il referto non la dice - la sceglie l'atleta dal
         * calendario, e il foglio lo chiede - e il nome proposto, che l'atleta cambia se vuole (25/10, «Proposto, si
         * cambia»). Fino al 25/10 una data non letta diventava oggi, senza dirlo, e la voce finiva in cima all'elenco.
         */
        public static Sheet of(app.myono.dto.LabDraft draft, String proposedName, java.util.Locale locale) {
            return new Sheet(proposedName, draft.takenOn() == null ? "" : draft.takenOn().toString(),
                    draft.lab() == null ? "" : draft.lab(),
                    draft.lines().stream().map(line -> Row.of(line, locale)).toList(), draft.lines().size(), null);
        }

        /** Il foglio di una lettura che si aggiunge a una voce: nome, data e laboratorio restano quelli della voce. */
        public static Sheet adding(app.myono.dto.LabDraft draft, UUID reportId, java.util.Locale locale) {
            return new Sheet("", "", "", draft.lines().stream().map(line -> Row.of(line, locale)).toList(),
                    draft.lines().size(), reportId);
        }
    }

    /** Un gruppo della pagina di un referto: il suo nome e i valori dei suoi esami. */
    public record Group(LabAnalyte.Category category, List<LabReading> readings) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Group {
            readings = readings == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(readings));
        }
    }

    /** La pagina «Le tue analisi»: le voci e il consenso. */
    public record Overview(List<LabReportRow> reports, Optional<LabRepository.Consent> consent) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Overview {
            reports = reports == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(reports));
        }

        public boolean isEmpty() {
            return reports.isEmpty();
        }
    }

    /** Un esame per nome, per i passi della pagina di un esame. */
    public record Step(String key, String name) {
    }

    /** L'esame prima e quello dopo; nullo a un capo. */
    public record Steps(Step previous, Step next) {
    }

    /**
     * L'ordine della pagina di una voce, uno solo per la voce e per i passi fra gli esami: il gruppo, poi la voce del
     * catalogo, poi il nome (gli esami che il catalogo non ha).
     */
    static final Comparator<Step> IN_PLACE = Comparator
            .comparingInt((Step step) -> LabAnalyte.categoryOf(step.key()).ordinal())
            .thenComparingInt(step -> LabAnalyte.ofId(step.key()).map(Enum::ordinal).orElse(Integer.MAX_VALUE))
            .thenComparing(step -> step.name() == null ? "" : step.name().toLowerCase(java.util.Locale.ROOT));

    /** La pagina di un referto: la sua testata e i suoi valori per gruppo. */
    public record Report(LabReportRow head, List<Group> groups) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Report {
            groups = groups == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(groups));
        }

        /**
         * Il valore che la voce ha già per questo esame, o nullo: il foglio di «+ Integra referto» dice sulla riga quale
         * valore sostituisce.
         */
        public LabReading existing(String key) {
            if (key == null || key.isEmpty()) {
                return null;
            }
            return groups.stream().flatMap(group -> group.readings().stream())
                    .filter(reading -> key.equals(reading.line().key())).findFirst().orElse(null);
        }

        /** Un valore di questa voce per il suo id, o nullo: la penna di un valore apre solo i valori della voce. */
        public LabReading value(UUID id) {
            return id == null ? null : groups.stream().flatMap(group -> group.readings().stream())
                    .filter(reading -> id.equals(reading.id())).findFirst().orElse(null);
        }
    }

    /** Un salvataggio: il referto nuovo, o la chiave del messaggio che dice cosa correggere. */
    public record Saved(UUID reportId, String errorKey) {

        static Saved refused(String errorKey) {
            return new Saved(null, errorKey);
        }
    }

    private final LabRepository labs;
    private final IdGenerator ids;

    public LabService(LabRepository labs, IdGenerator ids) {
        this.labs = labs;
        this.ids = ids;
    }

    /**
     * La chiave di un esame: quella che Java riconosce dal nome, o quella che ha scelto il modello se è del catalogo, o
     * quella del nome stesso, con il campione e la percentuale ({@link LabAnalyte#keyOf}). Vuota per un nome senza
     * lettere né cifre.
     */
    public static String keyOf(String name, String unit, String modelKey) {
        return LabAnalyte.keyOf(name, unit, false, modelKey);
    }

    /** Se l'indirizzo nomina una chiave possibile: le altre non arrivano al database. */
    public static boolean isKey(String key) {
        return key != null && KEY.matcher(key).matches();
    }

    @Transactional(readOnly = true)
    public Optional<LabRepository.Consent> consent(UUID userId) {
        return labs.consent(userId);
    }

    /**
     * Il consenso alla lettura, chiesto dal foglio di caricamento alla prima volta: c'era già, o l'atleta ha spuntato la
     * casella adesso e si scrive con il suo momento. Prima della chiamata al modello, perché la foto ci va.
     *
     * @return falso senza consenso e senza casella: non si legge niente
     */
    @Transactional
    public boolean consentToRead(UUID userId, boolean ticked, Instant when) {
        if (labs.consent(userId).isPresent()) {
            return true;
        }
        if (!ticked) {
            return false;
        }
        labs.grant(userId, when);
        log.info("Lab results consent given by user {}", userId);
        return true;
    }

    /**
     * Salva quello che l'atleta ha confermato.
     *
     * @param name il nome della voce, che il foglio propone e l'atleta può cambiare: vuoto non si salva
     * @param takenOn la data del prelievo come la manda il campo, in ISO
     */
    @Transactional
    public Saved save(UUID userId, String name, String takenOn, String lab, List<Row> rows, LocalDate today,
            Instant when) {
        String errorKey = check(name, takenOn, today);
        if (errorKey != null) {
            return Saved.refused(errorKey);
        }
        Lines checked = linesOf(rows);
        if (checked.errorKey() != null) {
            return Saved.refused(checked.errorKey());
        }
        List<LabLine> lines = checked.lines();
        if (!labs.saveUnderConsent(userId, when)) {
            return Saved.refused("labs.consent.missing");
        }
        String place = TextLimits.clip(TextLimits.oneLine(lab), TextLimits.LAB_PLACE);
        UUID reportId = ids.newId();
        labs.insert(reportId, userId, nameOf(name), day(takenOn), blank(place) ? null : place,
                lines.stream().map(line -> ids.newId()).toList(), lines);
        log.info("Saved {} lab value(s) for user {}", lines.size(), userId);
        return new Saved(reportId, null);
    }

    /** Le righe del foglio come valori, o la chiave del messaggio che dice cosa correggere. */
    private record Lines(List<LabLine> lines, String errorKey) {
    }

    /**
     * Le righe del foglio, ricontrollate: quelle tolte con la X e quelle mai toccate (tutte vuote) non contano, ogni
     * numero si rilegge, la chiave la decide il server. Al più {@link #MAX_VALUES}.
     */
    private static Lines linesOf(List<Row> rows) {
        List<LabLine> lines = new ArrayList<>();
        for (Row row : rows == null ? List.<Row>of() : rows) {
            if (row.dropped() || row.untouched()) {
                continue;
            }
            String test = TextLimits.clip(TextLimits.oneLine(row.name()), TextLimits.LAB_NAME);
            if (test == null || test.isBlank()) {
                return new Lines(null, "labs.save.error.name");
            }
            // Le sostanze, le infezioni, la gravidanza, la genetica, i farmaci: non si tengono, anche scritti a mano.
            if (LabAnalyte.isLeftOut(test)) {
                return new Lines(null, "labs.save.error.leftOut");
            }
            BigDecimal value = LabLine.parse(row.value());
            if (value == null) {
                return new Lines(null, "labs.save.error.value");
            }
            BigDecimal low = LabLine.parse(row.low());
            BigDecimal high = LabLine.parse(row.high());
            if ((low == null && !blank(row.low())) || (high == null && !blank(row.high()))
                    || (low != null && high != null && low.compareTo(high) > 0)) {
                return new Lines(null, "labs.save.error.range");
            }
            String key = keyOf(test, row.unit(), row.givenKey());
            if (key.isEmpty()) {
                return new Lines(null, "labs.save.error.name");
            }
            String unit = TextLimits.clip(TextLimits.oneLine(row.unit()), TextLimits.LAB_UNIT);
            lines.add(new LabLine(key, test, value, blank(unit) ? null : unit, low, high, LabLine.qualifierOf(row.value())));
        }
        if (lines.isEmpty()) {
            return new Lines(null, "labs.save.error.none");
        }
        if (lines.size() > MAX_VALUES) {
            return new Lines(null, "labs.save.error.tooMany");
        }
        return new Lines(lines, null);
    }

    /**
     * Aggiunge valori a una voce che c'è («+ Integra referto», 25/10): letti da una foto o scritti a mano, ricontrollati
     * come al primo salvataggio. Un esame che la voce ha già è sostituito ({@link LabRepository#append}); nome, data e
     * laboratorio restano quelli della voce.
     */
    @Transactional
    public Saved add(UUID userId, UUID reportId, List<Row> rows, Instant when) {
        Lines checked = linesOf(rows);
        if (checked.errorKey() != null) {
            return Saved.refused(checked.errorKey());
        }
        if (!labs.saveUnderConsent(userId, when)) {
            return Saved.refused("labs.consent.missing");
        }
        List<LabLine> lines = checked.lines();
        if (!labs.append(reportId, userId, lines.stream().map(line -> ids.newId()).toList(), lines)) {
            return Saved.refused("labs.report.missing");
        }
        log.info("Added {} lab value(s) to a report of user {}", lines.size(), userId);
        return new Saved(reportId, null);
    }

    /** Il nome e la data del referto, prima dei valori: un nome vuoto, una data nel futuro o che non si legge no. */
    private static String check(String name, String takenOn, LocalDate today) {
        if (nameOf(name) == null) {
            return "labs.save.error.reportName";
        }
        LocalDate day = day(takenOn);
        if (day == null || day.getYear() < 1900 || day.isAfter(today)) {
            return "labs.save.error.date";
        }
        return null;
    }

    /** Il nome di una voce come si salva: su una riga, tagliato alla colonna; nullo se vuoto. */
    private static String nameOf(String typed) {
        String name = TextLimits.clip(TextLimits.oneLine(typed), TextLimits.LAB_REPORT_NAME);
        return blank(name) ? null : name;
    }



    /** La pagina: le voci, dalla più recente, e il consenso. Due query. */
    @Transactional(readOnly = true)
    public Overview overview(UUID userId) {
        return new Overview(labs.reports(userId), labs.consent(userId));
    }

    /**
     * La pagina di un referto: la testata e i valori nel loro gruppo, i gruppi nell'ordine del catalogo e gli esami
     * nell'ordine delle voci, quelli che il catalogo non ha in fondo, per nome. Niente per un id non suo.
     */
    @Transactional(readOnly = true)
    public Optional<Report> report(UUID userId, UUID reportId) {
        Optional<LabReportRow> head = labs.report(userId, reportId);
        if (head.isEmpty()) {
            return Optional.empty();
        }
        Map<LabAnalyte.Category, List<LabReading>> grouped = new EnumMap<>(LabAnalyte.Category.class);
        for (LabReading reading : labs.ofReport(userId, reportId)) {
            grouped.computeIfAbsent(LabAnalyte.categoryOf(reading.line().key()), category -> new ArrayList<>())
                    .add(reading);
        }
        List<Group> groups = new ArrayList<>();
        grouped.forEach((category, readings) -> {
            readings.sort(Comparator.comparing((LabReading reading) -> new Step(reading.line().key(),
                    reading.line().name()), IN_PLACE));
            groups.add(new Group(category, List.copyOf(readings)));
        });
        return Optional.of(new Report(head.get(), List.copyOf(groups)));
    }

    /**
     * L'esame prima e quello dopo di questo, per scorrere la pagina di un esame (26/10, Luca: «scorrendo la pagina a dx e
     * sx si passa da un valore al successivo/precedente»): fra tutti gli esami dell'atleta, nell'ordine della pagina di una
     * voce ({@link #IN_PLACE}). Una query; nulli ai due capi, e per una chiave che l'atleta non ha.
     */
    @Transactional(readOnly = true)
    public Steps steps(UUID userId, String key) {
        if (!isKey(key)) {
            return new Steps(null, null);
        }
        List<Step> all = labs.latestNames(userId).entrySet().stream()
                .map(entry -> new Step(entry.getKey(), entry.getValue())).sorted(IN_PLACE).toList();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).key().equals(key)) {
                return new Steps(i > 0 ? all.get(i - 1) : null, i + 1 < all.size() ? all.get(i + 1) : null);
            }
        }
        return new Steps(null, null);
    }

    /** L'andamento di un esame; vuoto per una chiave che questo atleta non ha. */
    @Transactional(readOnly = true)
    public LabTrendView trend(UUID userId, String key) {
        return LabTrendView.of(isKey(key) ? labs.history(userId, key) : List.of());
    }

    /**
     * «Modifica» di una voce, dalla sua pagina: il nome, la data del prelievo, il laboratorio (25/10, Luca: «aggiungi
     * un'opzione [...] per modificarla a posteriori») e gli appunti (26/10: «Aggiungi box testuale qua per inserire
     * considerazioni e appunti»). Una data, un laboratorio o degli appunti nulli - un modulo che non li manda - restano
     * com'erano; vuoti si tolgono. Gli appunti vanno a capo, e si tagliano alla loro colonna.
     *
     * @return nullo quando è cambiata (o l'id non è suo: non c'è niente da dire), o la chiave del messaggio
     */
    @Transactional
    public String edit(UUID userId, UUID reportId, String name, String takenOn, String lab, String notes,
            LocalDate today) {
        String clean = nameOf(name);
        if (clean == null) {
            return "labs.save.error.reportName";
        }
        LocalDate day = null;
        if (takenOn != null) {
            day = day(takenOn);
            if (day == null || day.getYear() < 1900 || day.isAfter(today)) {
                return "labs.save.error.date";
            }
        }
        String place = lab == null ? null : TextLimits.clip(TextLimits.oneLine(lab), TextLimits.LAB_PLACE);
        String kept = notes == null ? null : TextLimits.clip(notes.strip(), TextLimits.LAB_NOTES);
        labs.edit(userId, reportId, clean, day, lab != null, blank(place) ? null : place, notes != null,
                kept);
        return null;
    }

    /**
     * Un valore corretto dalla sua penna (25/10, la vitamina D con la fascia sbagliata): ricontrollato come al
     * salvataggio, con la chiave che il server decide - quella salvata, finché il nome non cambia.
     *
     * @param saved il valore com'è salvato, letto dal server: la chiave e il nome non vengono dal modulo
     * @return nullo quando è cambiato, o la chiave del messaggio
     */
    @Transactional
    public String editValue(UUID userId, UUID reportId, LabReading saved, Row typed) {
        Row row = new Row(saved.line().key(), saved.line().name(), typed.name(), typed.value(), typed.unit(),
                typed.low(), typed.high(), false);
        if (row.untouched()) {
            return "labs.save.error.name";
        }
        Lines checked = linesOf(List.of(row));
        if (checked.errorKey() != null) {
            return checked.errorKey();
        }
        return labs.updateValue(userId, reportId, saved.id(), checked.lines().get(0)) ? null : "labs.report.missing";
    }

    /** Toglie un valore solo da una voce. */
    @Transactional
    public boolean deleteValue(UUID userId, UUID reportId, UUID valueId) {
        return labs.deleteValue(userId, reportId, valueId);
    }

    @Transactional
    public boolean deleteReport(UUID userId, UUID reportId) {
        return labs.deleteReport(userId, reportId);
    }

    /** «Analisi al coach», da «I tuoi consensi». */
    @Transactional
    public void coach(UUID userId, boolean on, Instant when) {
        labs.coach(userId, on, when);
    }

    /** Il ritiro del consenso, con tutto quello che era stato salvato. */
    @Transactional
    public void withdraw(UUID userId) {
        int removed = labs.withdraw(userId);
        log.info("Lab results consent withdrawn by user {}: {} row(s) erased", userId, removed);
    }

    private static LocalDate day(String iso) {
        if (iso == null || iso.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(iso.strip());
        } catch (DateTimeParseException notADate) {
            return null;
        }
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }
}
