package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.myono.dto.BoxAdvice;
import app.myono.dto.MedicalReport;
import app.myono.dto.TextLimits;
import app.myono.model.DashboardBox;
import app.myono.repository.MedicalReportRepository;

/**
 * A report never stops the training of its area (21/12: cards «with no legs until you are cleared» for a knee scan, and the
 * app has no clearance to give): the area is trained with control, and the asked exercises stay.
 *
 * <p>I referti medici dell'atleta, detti al coach (20/11, Luca: <i>«il coach deve SEMPRE tenerne conto»</i>): il testo clinico dei più
 * recenti, con la zona, il tipo e quanto è vecchio, nel blocco dei fatti della chat, di chi scrive un piano o una scheda
 * ({@link LabFacts}, che lo chiama) e dei riquadri della home che consigliano ({@code DashboardCommentService}).
 *
 * <p><b>Con il consenso ai referti acceso</b>, in «I tuoi consensi» (29/11; fino ad allora sempre, senza un interruttore): un referto salvato lo conosce
 * ogni consiglio, e spento non esce niente ({@link MedicalReportRepository#latestForTheCoach}). Il blocco ha un tetto - pochi referti,
 * un testo tagliato, i farmaci senza nome (25/12: in chat il blocco sta fra le istruzioni, che {@link UnnamedMedicines} non
 * rilegge) - perché i referti sono dati dell'atleta e il prompt ha un costo (<i>«docs/prodotto/LIMITI.md»</i>), e un
 * referto vecchio si dice vecchio: i giorni li conta Java.
 */
@Component
public class ReportFacts {

    /** Quanti referti al più col testo: i più recenti. Gli altri si nominano soltanto. */
    static final int FULL = 4;
    /** Quanti referti al più nel blocco, col testo o solo nominati. */
    static final int MOST = 8;
    /** Quanto testo di ciascuno: un referto di risonanza sta quasi tutto qui. */
    static final int CHARS_EACH = 1_600;

    /** Come leggere il blocco: un'istruzione, non un fatto. */
    static final String INSTRUCTIONS =
            "  - These are the athlete's own medical reports, as their doctors wrote them. ALWAYS take them into account when you"
            + " advise on training, load, exercise choice, recovery and pain in the area they are about - the athlete expects it, so"
            + " do not wait to be asked, and say plainly which report you rely on (\"visto il referto della risonanza al"
            + " ginocchio destro\"). They are not a diagnosis and you do not make one: say what they report, never what the athlete"
            + " \"has\"; what it means for them they ask their doctor or physiotherapist. A report NEVER stops the training of"
            + " the area it is about and never waits for a clearance: the app has no clearance to give, and what the athlete"
            + " must not do the server already leaves out (their open pains and injuries). Train that area with control -"
            + " supported, controlled exercises, nothing heavy on it - keep every exercise the athlete asked for, and never"
            + " write that something waits for a doctor's go-ahead. Never repeat a report back at length. Name a report ONLY when what you are talking about - the pain, the exercise, the session, the question - is in the area the report is about: a knee report says nothing about a thigh muscle or a shoulder, and it is never a general closing precaution (\"visto il referto, confrontati col fisioterapista\") on an unrelated subject. An old report is"
            + " old: say how old it is. Never record a finding of a report as a new note.\n";

    private final MedicalReportRepository reports;

    public ReportFacts(MedicalReportRepository reports) {
        this.reports = reports;
    }

    /** When «Analisi e referti» was switched off; empty while it is on. What the coach wrote before is asked of {@link #kept}. */
    Optional<Instant> offSince(UUID userId) {
        return reports.papersOffSince(userId);
    }

    /**
     * Whether something the coach wrote may go back to the model (25/12). With the papers switched off, what it wrote before
     * may tell what they said: it stays on the athlete's screen and out of the prompt. Switched on again, it all returns.
     */
    static boolean kept(Instant writtenAt, Optional<Instant> offSince) {
        return offSince.isEmpty() || writtenAt != null && writtenAt.isAfter(offSince.get());
    }

    /** The home's cards that may go back to the model: {@link #kept(Instant, Optional)}, card by card. */
    static Map<DashboardBox, BoxAdvice> kept(Map<DashboardBox, BoxAdvice> cards, Optional<Instant> offSince) {
        if (offSince.isEmpty()) {
            return cards;
        }
        Map<DashboardBox, BoxAdvice> kept = new EnumMap<>(DashboardBox.class);
        cards.forEach((box, card) -> {
            if (kept(card.writtenAt(), offSince)) {
                kept.put(box, card);
            }
        });
        return kept;
    }

    /** Il blocco per questo atleta, o niente: senza referti. */
    public void appendTo(StringBuilder text, UUID userId, LocalDate today) {
        appendTo(text, reports.latestForTheCoach(userId, MOST), today);
    }

    static void appendTo(StringBuilder text, List<MedicalReport> latest, LocalDate today) {
        if (latest.isEmpty()) {
            return;
        }
        text.append("\nMEDICAL REPORTS (photographed and confirmed by the athlete; the clinical text as written, most recent first)\n");
        int index = 0;
        for (MedicalReport report : latest) {
            long days = ChronoUnit.DAYS.between(report.takenOn(), today);
            text.append("- ").append(TextLimits.oneLine(CoachTopicPolicy.withoutMedicineNames(report.name()))).append(" (").append(report.kind().name());
            if (report.area() != null) {
                text.append(", ").append(report.area().name().toLowerCase(Locale.ROOT).replace('_', ' '));
                if (report.side() != app.myono.model.BodyArea.Side.NONE) {
                    text.append(' ').append(report.side().name().toLowerCase(Locale.ROOT));
                }
            }
            if (report.injuryName() != null) {
                text.append(", linked to the injury \"").append(TextLimits.oneLine(CoachTopicPolicy.withoutMedicineNames(report.injuryName())))
                        .append('"');
            }
            text.append("), exam ").append(days <= 0 ? "today" : days == 1 ? "yesterday" : days + " days ago");
            if (index < FULL) {
                // Before the cut: half a name would pass.
                String body = CoachTopicPolicy.withoutMedicineNames(report.body());
                body = body.length() <= CHARS_EACH ? body : body.substring(0, CHARS_EACH) + "...";
                text.append(":\n  ").append(body.replace("\n", "\n  ")).append('\n');
            } else {
                text.append(" (text not shown here)\n");
            }
            index++;
        }
        text.append(INSTRUCTIONS);
    }
}
