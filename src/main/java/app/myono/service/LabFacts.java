package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.myono.dto.LabLine;
import app.myono.dto.LabReading;
import app.myono.model.LabAnalyte;
import app.myono.repository.LabRepository;

/**
 * Le analisi dell'atleta, dette al coach (25/10, Luca: «Mandalo al coach e aggiungi switch nei consensi»).
 *
 * <p><b>Una classe, per due superfici</b>: la chat e chi scrive un piano o una scheda ({@link AthletePortrait}), per la
 * regola dei blocchi del prompt ({@code src/main/java/app/myono/service/CLAUDE.md}). Non i riquadri della home: le analisi cambiano a mesi, e il
 * tetto delle query della home ({@code TheHomeCountsItsQueriesIT}) è già pieno - una ferritina bassa si discute in chat,
 * non si ripete in cinque riquadri ogni mattina.
 *
 * <p><b>Solo con il consenso alle analisi acceso</b>, in «I tuoi consensi»: la query lo chiede nella sua condizione
 * ({@link LabRepository#latestForTheCoach}), e spento non esce niente.
 *
 * <p><b>Solo gli esami del catalogo, per chiave.</b> Il blocco sta nel messaggio di sistema, che è nostro e non si
 * riscrive ({@code UnnamedMedicines}): un esame che il catalogo non ha porta il nome scritto dall'atleta, e può essere il
 * dosaggio di un farmaco («digossinemia»). Quelli si contano e basta. I giorni li conta Java, e «sotto il riferimento»
 * lo dice Java dal riferimento del laboratorio: il modello non deriva un numero.
 */
@Component
public class LabFacts {

    /** Quanti esami al più, dal prelievo più recente: un check-up intero, e non di più. */
    static final int MOST = 40;

    /**
     * Come leggere il blocco. Un'istruzione e non un fatto: chi scrive dopo di lei sa che un valore fuori dal
     * riferimento si dice, e non si cura.
     */
    static final String INSTRUCTIONS =
            "  - These are the athlete's own results, read against their laboratory's own range. They are not a"
            + " diagnosis and you do not make one: never a supplement, a dose of iron or vitamins, or a medicine."
            + " Where a value outside the range matters for training - iron, haemoglobin, CK, vitamin D - say"
            + " plainly that it is outside the laboratory's range, that their doctor is the one to read it, and"
            + " relate it only to training (recovery, load, how they feel). Old results are old: say how old.\n";

    private final LabRepository labs;
    /** I referti medici (20/11): dopo le analisi, nello stesso blocco di chi li legge; nullo nelle prove che costruiscono a mano. */
    private ReportFacts reportFacts;

    public LabFacts(LabRepository labs) {
        this.labs = labs;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public LabFacts(LabRepository labs, ReportFacts reportFacts) {
        this(labs);
        this.reportFacts = reportFacts;
    }

    /** When «Analisi e referti» was switched off: {@link ReportFacts#offSince}. */
    Optional<Instant> offSince(UUID userId) {
        return reportFacts == null ? Optional.empty() : reportFacts.offSince(userId);
    }

    /**
     * Il blocco per questo atleta, o niente: senza analisi, o con l'interruttore spento. E i referti medici (20/11, Luca: «il
     * coach deve SEMPRE tenerne conto»), che non hanno un interruttore: la chat e chi scrive un piano li ricevono da qui.
     */
    public void appendTo(StringBuilder text, UUID userId, LocalDate today) {
        appendTo(text, labs.latestForTheCoach(userId), today);
        if (reportFacts != null) {
            reportFacts.appendTo(text, userId, today);
        }
    }

    static void appendTo(StringBuilder text, List<LabReading> latest, LocalDate today) {
        if (latest.isEmpty()) {
            return;
        }
        List<LabReading> known = latest.stream()
                .filter(reading -> LabAnalyte.ofId(reading.line().key()).isPresent())
                .sorted(Comparator.comparing(LabReading::takenOn).reversed()
                        .thenComparing(reading -> LabAnalyte.ofId(reading.line().key()).orElseThrow().ordinal()))
                .limit(MOST)
                .toList();
        long others = latest.size() - known.size();
        text.append("\nLAB RESULTS (blood tests the athlete photographed and confirmed; latest value of each)\n");
        for (LabReading reading : known) {
            LabLine line = reading.line();
            long days = ChronoUnit.DAYS.between(reading.takenOn(), today);
            text.append("- ").append(line.key()).append(": ").append(line.valueLabel(Locale.ROOT));
            if (line.unit() != null) {
                text.append(' ').append(app.myono.dto.TextLimits.oneLine(line.unit()));
            }
            text.append(", taken ").append(days <= 0 ? "today" : days == 1 ? "yesterday" : days + " days ago");
            String range = line.rangeLabel(Locale.ROOT);
            if (!range.isEmpty()) {
                text.append("; laboratory range ").append(range).append(switch (line.flag()) {
                    case LOW -> " - BELOW the range";
                    case HIGH -> " - ABOVE the range";
                    default -> " - within the range";
                });
            }
            text.append('\n');
        }
        if (others > 0) {
            text.append("- and ").append(others).append(" other test").append(others == 1 ? "" : "s")
                    .append(" not listed here\n");
        }
        text.append(INSTRUCTIONS);
    }
}
