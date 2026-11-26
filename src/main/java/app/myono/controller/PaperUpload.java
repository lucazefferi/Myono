package app.myono.controller;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import jakarta.servlet.http.HttpSession;

import app.myono.dto.LabDraft;
import app.myono.dto.ReportDraft;
import app.myono.service.LabService;
import app.myono.service.MedicalPaperReader;
import app.myono.service.MedicalReportService;

/**
 * Il caricamento unico di referti e analisi (24/11, DA-FARE §107 punto 7): lo stesso giro per le due pagine che lo
 * aprono, «Le tue analisi» e «Referti».
 *
 * <p><b>Perché una classe.</b> Luca, 23/11: <i>«ci deve essere una sezione unica per caricare sia referti che analisi»</i>.
 * Il giro era scritto due volte, una per controller, e ognuno leggeva solo la sua metà. Qui è uno: il consenso, il tetto
 * delle foto, la lettura ({@link MedicalPaperReader}, che smista), e ogni parte al suo foglio «Controlla» - i valori a
 * quello delle analisi, il testo a quello dei referti - da qualunque pagina si sia partiti.
 *
 * <p><b>Il consenso resta di ogni sezione.</b> Per leggere serve quello della pagina da cui si carica, come prima. Una
 * parte dell'altra sezione si porta al suo foglio solo se l'atleta ha già dato il consenso di quella sezione: altrimenti
 * non si tiene, e la frase dice dove darlo. Un consenso ritirato per i referti non rientra da un caricamento delle
 * analisi.
 *
 * <p><b>Con tutti e due</b> si apre prima il foglio della pagina di partenza; l'altra parte aspetta nella sessione
 * ({@link #NEXT}, una sola, piccola: testo già tagliato ai limiti delle colonne) e si apre dopo il salvataggio della
 * prima ({@link #next}), solo allo stesso atleta. Si butta alla lettura dopo, e quando l'atleta torna alla pagina senza un foglio aperto
 * ({@link #forget}): una parte dimenticata non salta fuori un'ora dopo sopra a un altro salvataggio.
 */
@Component
public class PaperUpload {

    /** L'attributo di sessione con la parte che aspetta il suo foglio. */
    static final String NEXT = "paperNext";

    /** Da quale pagina si carica, e dove torna un rifiuto. */
    public enum From {
        LABS("/analisi", "labScanError", "labs.consent.needed"),
        REPORTS("/referti", "reportScanError", "reports.consent.needed");

        private final String page;
        private final String errorAttribute;
        private final String consentKey;

        From(String page, String errorAttribute, String consentKey) {
            this.page = page;
            this.errorAttribute = errorAttribute;
            this.consentKey = consentKey;
        }

        private From other() {
            return this == LABS ? REPORTS : LABS;
        }
    }

    /**
     * La parte che aspetta: di chi è, di quale sezione, e il suo foglio già pronto. Di chi è, perché l'accesso copia gli
     * attributi della sessione di prima ({@code migrateSession}): senza, un secondo account entrato nella stessa sessione
     * senza uscire aprirebbe al suo primo salvataggio il referto dell'altro (revisione del 24/11).
     */
    private record Waiting(UUID userId, From section, Serializable sheet, int leftOut) implements Serializable {
        private static final long serialVersionUID = 1L;
    }

    private final LabService labs;
    private final MedicalReportService reports;
    private final MedicalPaperReader reader;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final MessageSource messages;

    public PaperUpload(LabService labs, MedicalReportService reports, MedicalPaperReader reader,
            PhotoUploadLimit photoLimit, PhotoIntake intake, MessageSource messages) {
        this.labs = labs;
        this.reports = reports;
        this.reader = reader;
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.messages = messages;
    }

    /** Se il caricamento vale la pena di disegnarlo: un'installazione senza modello non legge foto. */
    public boolean isAvailable() {
        return reader.isAvailable();
    }

    /**
     * Legge le foto e manda ogni parte al suo foglio «Controlla».
     *
     * @param ticked la casella del consenso della pagina di partenza, spuntata adesso
     * @return dove andare: il foglio della prima parte, o il foglio di caricamento con il motivo del rifiuto
     */
    public String handOver(From from, UUID userId, List<MultipartFile> photos, boolean ticked,
            RedirectAttributes redirect, HttpSession session) {
        // Più pagine di quelle che una lettura prende: fermata prima del consenso e del tetto, senza aprirne una (25/11).
        String tooMany = PhotoIntake.overTheMost(photos, PhotoIntake.PAPER);
        if (tooMany != null) {
            return refused(from, tooMany, redirect);
        }
        Instant now = Instant.now();
        boolean consented = from == From.LABS ? labs.consentToRead(userId, ticked, now)
                : reports.consentToRead(userId, ticked, now);
        if (!consented) {
            return refused(from, from.consentKey, redirect);
        }
        if (photoLimit.blocks(userId, photos)) {
            return refused(from, "photo.error.tooMany", redirect);
        }
        PhotoIntake.Taken taken = intake.from(photos, PhotoIntake.PAPER);
        if (taken.refused()) {
            return refused(from, taken.errorKey(), redirect);
        }
        MedicalPaperReader.Read read = reader.read(userId, taken.images());
        if (read.errorKey() != null) {
            return refused(from, read.errorKey(), redirect);
        }
        forget(session);
        // Una parte dell'altra sezione si tiene solo con il consenso di quella sezione, già dato: mai dato da qui.
        boolean labsKept = read.labs() != null && labs.consentToRead(userId, false, now);
        boolean reportKept = read.report() != null && reports.consentToRead(userId, false, now);
        if (!labsKept && !reportKept) {
            // Letta, ma non si tiene niente: la foto torna disponibile (una foto che non arriva da nessuna parte non conta).
            reader.giveBack(read);
            return refused(from, from == From.LABS ? "paper.scan.error.reportNeedsConsent"
                    : "paper.scan.error.labsNeedConsent", redirect);
        }
        From first = (from == From.LABS ? labsKept : reportKept) ? from : from.other();
        Serializable labSheet = labsKept ? labSheetOf(read.labs()) : null;
        Serializable reportSheet = reportKept ? reports.withTheLikelyInjury(userId, read.report()) : null;
        int leftOut = labsKept ? read.labs().leftOut() : 0;
        if (first == From.LABS) {
            redirect.addFlashAttribute("labSheet", labSheet);
            redirect.addFlashAttribute("labLeftOut", leftOut);
        } else {
            redirect.addFlashAttribute("reportSheet", reportSheet);
        }
        if (labsKept && reportKept) {
            session.setAttribute(NEXT, new Waiting(userId, first.other(), first == From.LABS ? reportSheet : labSheet, leftOut));
            redirect.addFlashAttribute("paperAlso", true);
        } else if (read.labs() != null && read.report() != null) {
            redirect.addFlashAttribute("paperLeftBehind", true);
        }
        if (first != from) {
            redirect.addFlashAttribute("paperMoved", true);
        }
        return "redirect:" + first.page + "?controlla#controlla";
    }

    /**
     * Dopo il salvataggio di una parte: il foglio dell'altra, se aspettava, o null. La parte esce dalla sessione qui.
     *
     * @param saved  la sezione appena salvata
     * @param userId chi ha salvato: la parte di un altro atleta rimasta nella sessione si butta, non si apre
     */
    public String next(From saved, UUID userId, RedirectAttributes redirect, HttpSession session) {
        Object waiting = session.getAttribute(NEXT);
        session.removeAttribute(NEXT);
        if (!(waiting instanceof Waiting next) || next.section() == saved || !next.userId().equals(userId)) {
            return null;
        }
        if (next.section() == From.LABS) {
            redirect.addFlashAttribute("labSheet", next.sheet());
            redirect.addFlashAttribute("labLeftOut", next.leftOut());
        } else {
            redirect.addFlashAttribute("reportSheet", next.sheet());
        }
        redirect.addFlashAttribute("paperSecond", true);
        return "redirect:" + next.section().page + "?controlla#controlla";
    }

    /** Butta la parte che aspettava: l'atleta ha lasciato il giro, o ne comincia un altro. */
    public void forget(HttpSession session) {
        if (session != null) {
            session.removeAttribute(NEXT);
        }
    }

    /** Il foglio dei valori, con il nome proposto: porta la data letta, o senza data se il foglio non ne aveva. */
    private Serializable labSheetOf(LabDraft draft) {
        Locale locale = LocaleContextHolder.getLocale();
        LocalDate day = draft.takenOn();
        String proposed = day == null ? messages.getMessage("labs.report.defaultNameUndated", null, locale)
                : messages.getMessage("labs.report.defaultName",
                        new Object[] {day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}, locale);
        return LabService.Sheet.of(draft, proposed, locale);
    }

    private static String refused(From from, String errorKey, RedirectAttributes redirect) {
        redirect.addFlashAttribute(from.errorAttribute, errorKey);
        return "redirect:" + from.page + "?carica#carica";
    }
}
