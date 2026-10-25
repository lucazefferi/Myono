package app.hybrx.service;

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

import app.hybrx.dto.LabLine;
import app.hybrx.dto.LabReading;
import app.hybrx.dto.LabReportRow;
import app.hybrx.dto.LabTrendView;
import app.hybrx.dto.TextLimits;
import app.hybrx.model.LabAnalyte;
import app.hybrx.repository.LabRepository;
import app.hybrx.util.IdGenerator;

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

        /** La riga come numeri, perché il foglio dica il riferimento e se il valore ci cade fuori. */
        public LabLine asLine() {
            return new LabLine(key, name, LabLine.parse(value), unit, LabLine.parse(low), LabLine.parse(high));
        }
    }

    /**
     * Il foglio «Controlla i valori»: quello che il modello ha letto, o quello che l'atleta aveva scritto quando il
     * server l'ha rifiutato. Testo, perché torna nei campi com'era.
     *
     * @param read quanti valori il modello aveva letto, per la riga sopra al titolo
     */
    public record Sheet(String takenOn, String lab, List<Row> rows, int read) implements java.io.Serializable {

        /** Il foglio di una lettura: la data del referto, o oggi se il foglio non la dice. */
        public static Sheet of(app.hybrx.dto.LabDraft draft, LocalDate today, java.util.Locale locale) {
            return new Sheet((draft.takenOn() == null ? today : draft.takenOn()).toString(),
                    draft.lab() == null ? "" : draft.lab(),
                    draft.lines().stream().map(line -> Row.of(line, locale)).toList(), draft.lines().size());
        }
    }

    /** Un gruppo della pagina: il suo nome e gli ultimi valori dei suoi esami. */
    public record Group(LabAnalyte.Category category, List<LabReading> readings) {
    }

    /** La pagina «Le tue analisi»: i gruppi, i referti e il consenso. */
    public record Overview(List<Group> groups, List<LabReportRow> reports, Optional<LabRepository.Consent> consent) {

        public boolean isEmpty() {
            return groups.isEmpty();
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
     * quella del nome stesso ({@link LabAnalyte#ownKey}). Vuota per un nome senza lettere né cifre.
     */
    public static String keyOf(String name, String modelKey) {
        Optional<LabAnalyte> known = LabAnalyte.recognise(name);
        if (known.isPresent()) {
            return known.get().id();
        }
        Optional<LabAnalyte> chosen = LabAnalyte.ofId(modelKey == null ? "" : modelKey.strip());
        return chosen.map(LabAnalyte::id).orElseGet(() -> LabAnalyte.ownKey(name));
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
     * @param takenOn la data del prelievo come la manda il campo, in ISO
     * @return nullo quando è salvato, o la chiave del messaggio che dice cosa correggere
     */
    @Transactional
    public String save(UUID userId, String takenOn, String lab, List<Row> rows, LocalDate today, Instant when) {
        LocalDate day = day(takenOn);
        if (day == null || day.getYear() < 1900 || day.isAfter(today)) {
            return "labs.save.error.date";
        }
        List<LabLine> lines = new ArrayList<>();
        for (Row row : rows == null ? List.<Row>of() : rows) {
            if (row.dropped()) {
                continue;
            }
            String name = TextLimits.clip(TextLimits.oneLine(row.name()), TextLimits.LAB_NAME);
            if (name == null || name.isBlank()) {
                return "labs.save.error.name";
            }
            BigDecimal value = LabLine.parse(row.value());
            if (value == null) {
                return "labs.save.error.value";
            }
            BigDecimal low = LabLine.parse(row.low());
            BigDecimal high = LabLine.parse(row.high());
            if ((low == null && !blank(row.low())) || (high == null && !blank(row.high()))
                    || (low != null && high != null && low.compareTo(high) > 0)) {
                return "labs.save.error.range";
            }
            String read = row.read() == null ? "" : row.read().strip();
            String key = keyOf(name, read.equals(name) ? row.key() : "");
            if (key.isEmpty()) {
                return "labs.save.error.name";
            }
            String unit = TextLimits.clip(TextLimits.oneLine(row.unit()), TextLimits.LAB_UNIT);
            lines.add(new LabLine(key, name, value, blank(unit) ? null : unit, low, high));
        }
        if (lines.isEmpty()) {
            return "labs.save.error.none";
        }
        if (lines.size() > MAX_VALUES) {
            return "labs.save.error.tooMany";
        }
        if (!labs.saveUnderConsent(userId, when)) {
            return "labs.consent.missing";
        }
        String place = TextLimits.clip(TextLimits.oneLine(lab), TextLimits.LAB_PLACE);
        labs.insert(ids.newId(), userId, day, blank(place) ? null : place,
                lines.stream().map(line -> ids.newId()).toList(), lines);
        log.info("Saved {} lab value(s) for user {}", lines.size(), userId);
        return null;
    }

    /**
     * La pagina: l'ultimo valore di ogni esame nel suo gruppo, i gruppi nell'ordine del catalogo e gli esami nell'ordine
     * delle voci, quelli che il catalogo non ha in fondo, per nome. Due query, quale che sia il numero degli esami.
     */
    @Transactional(readOnly = true)
    public Overview overview(UUID userId) {
        Map<LabAnalyte.Category, List<LabReading>> grouped = new EnumMap<>(LabAnalyte.Category.class);
        for (LabReading reading : labs.latestPerAnalyte(userId)) {
            grouped.computeIfAbsent(LabAnalyte.categoryOf(reading.line().key()), category -> new ArrayList<>())
                    .add(reading);
        }
        List<Group> groups = new ArrayList<>();
        grouped.forEach((category, readings) -> {
            readings.sort(Comparator.comparingInt((LabReading reading) -> LabAnalyte.ofId(reading.line().key())
                    .map(Enum::ordinal).orElse(Integer.MAX_VALUE))
                    .thenComparing(reading -> reading.line().name().toLowerCase(java.util.Locale.ROOT)));
            groups.add(new Group(category, List.copyOf(readings)));
        });
        return new Overview(List.copyOf(groups), labs.reports(userId), labs.consent(userId));
    }

    /** L'andamento di un esame; vuoto per una chiave che questo atleta non ha. */
    @Transactional(readOnly = true)
    public LabTrendView trend(UUID userId, String key) {
        return LabTrendView.of(isKey(key) ? labs.history(userId, key) : List.of());
    }

    /** I valori di un referto di questo atleta; vuoto per un id non suo. */
    @Transactional(readOnly = true)
    public List<LabReading> report(UUID userId, UUID reportId) {
        return labs.ofReport(userId, reportId);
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
