package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.LabDraft;
import app.myono.dto.LabLine;
import app.myono.dto.MedicalReport;
import app.myono.dto.ReportDraft;
import app.myono.dto.UploadedImage;
import app.myono.model.BodyArea;
import app.myono.service.LabService;
import app.myono.service.MedicalPaperReader;
import app.myono.service.MedicalReportService;

/**
 * Lo stesso caricamento dalle due pagine, e ogni parte al suo foglio (24/11, DA-FARE §107 punto 7).
 *
 * <p>Luca, 23/11: <i>«ci deve essere una sezione unica per caricare sia referti che analisi [...] se è un referto scritto lo
 * copia, se sono analisi lo mette nelle analisi»</i>. Un referto caricato da «Le tue analisi» costava una foto e non
 * arrivava da nessuna parte.
 */
class OneUploadForReportsAndLabsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID CALL = UUID.randomUUID();
    private static final LabDraft LABS = new LabDraft(LocalDate.of(2026, 10, 21), "Analisi Verona", List.of(
            new LabLine("ferritin", "Ferritina", new BigDecimal("28"), "ng/mL", new BigDecimal("30"),
                    new BigDecimal("400"), null)), 0);
    private static final ReportDraft REPORT = new ReportDraft("RM ginocchio destro", MedicalReport.Kind.MRI, BodyArea.KNEE,
            BodyArea.Side.RIGHT, LocalDate.of(2026, 11, 16), null, null, "REFERTO: menisco regolare.", null);

    private final LabService labs = mock(LabService.class);
    private final MedicalReportService reports = mock(MedicalReportService.class);
    private final MedicalPaperReader reader = mock(MedicalPaperReader.class);
    private final PhotoUploadLimit limit = mock(PhotoUploadLimit.class);
    private final PhotoIntake intake = mock(PhotoIntake.class);
    private final MockHttpSession session = new MockHttpSession();
    private PaperUpload paper;

    @BeforeEach
    void wire() {
        StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        paper = new PaperUpload(labs, reports, reader, limit, intake, messages);
        when(intake.from(any(), any())).thenReturn(new PhotoIntake.Taken(
                List.of(new UploadedImage("image/jpeg", new byte[] {1})), null));
        when(reports.withTheLikelyInjury(any(), any())).thenAnswer(call -> call.getArgument(1));
    }

    private void consents(boolean forLabs, boolean forReports) {
        when(labs.consentToRead(eq(ATHLETE), anyBoolean(), any())).thenReturn(forLabs);
        when(reports.consentToRead(eq(ATHLETE), anyBoolean(), any())).thenReturn(forReports);
    }

    /** Il flash come una mappa di oggetti: {@code Map<String, ?>} non si confronta con un valore. */
    private static java.util.Map<String, Object> flash(RedirectAttributes redirect) {
        return new java.util.HashMap<>(redirect.getFlashAttributes());
    }

    private void read(LabDraft labsRead, ReportDraft reportRead) {
        when(reader.read(eq(ATHLETE), any())).thenReturn(new MedicalPaperReader.Read(labsRead, reportRead, null, CALL));
    }

    @Test
    @DisplayName("un referto caricato da «Le tue analisi» arriva al foglio dei referti, e il foglio dice che l'ha spostato")
    void aReportUploadedFromTheLabsPageGoesToReports() {
        consents(true, true);
        read(null, REPORT);
        RedirectAttributes redirect = new RedirectAttributesModelMap();

        String where = paper.handOver(PaperUpload.From.LABS, ATHLETE, List.of(), false, redirect, session);

        assertThat(where).isEqualTo("redirect:/referti?controlla#controlla");
        assertThat(flash(redirect)).containsEntry("reportSheet", REPORT).containsEntry("paperMoved", true)
                .doesNotContainKey("labSheet");
    }

    @Test
    @DisplayName("delle analisi caricate da «Referti» arrivano al foglio delle analisi")
    void labsUploadedFromTheReportsPageGoToLabs() {
        consents(true, true);
        read(LABS, null);
        RedirectAttributes redirect = new RedirectAttributesModelMap();

        String where = paper.handOver(PaperUpload.From.REPORTS, ATHLETE, List.of(), false, redirect, session);

        assertThat(where).isEqualTo("redirect:/analisi?controlla#controlla");
        assertThat(flash(redirect)).containsKey("labSheet").containsEntry("paperMoved", true);
        assertThat(((LabService.Sheet) redirect.getFlashAttributes().get("labSheet")).read()).isEqualTo(1);
    }

    @Test
    @DisplayName("con tutti e due: prima il foglio della pagina di partenza, e l'altro subito dopo il salvataggio")
    void withBothTheSecondSheetFollowsTheFirst() {
        consents(true, true);
        read(LABS, REPORT);
        RedirectAttributes redirect = new RedirectAttributesModelMap();

        assertThat(paper.handOver(PaperUpload.From.LABS, ATHLETE, List.of(), false, redirect, session))
                .isEqualTo("redirect:/analisi?controlla#controlla");
        assertThat(flash(redirect)).containsKey("labSheet").containsEntry("paperAlso", true)
                .doesNotContainKeys("reportSheet", "paperMoved");

        RedirectAttributes afterSaving = new RedirectAttributesModelMap();
        assertThat(paper.next(PaperUpload.From.LABS, ATHLETE, afterSaving, session)).isEqualTo("redirect:/referti?controlla#controlla");
        assertThat(flash(afterSaving)).containsEntry("reportSheet", REPORT).containsEntry("paperSecond", true);
        assertThat(paper.next(PaperUpload.From.REPORTS, ATHLETE, new RedirectAttributesModelMap(), session))
                .as("una volta sola: dopo il secondo salvataggio non aspetta più niente").isNull();
    }

    @Test
    @DisplayName("la parte che aspettava si butta se l'atleta lascia il giro: non salta fuori sopra a un altro salvataggio")
    void aWaitingPartIsForgotten() {
        consents(true, true);
        read(LABS, REPORT);
        paper.handOver(PaperUpload.From.LABS, ATHLETE, List.of(), false, new RedirectAttributesModelMap(), session);

        paper.forget(session);

        assertThat(paper.next(PaperUpload.From.LABS, ATHLETE, new RedirectAttributesModelMap(), session)).isNull();
    }

    /**
     * L'accesso copia gli attributi della sessione di prima: un secondo account entrato nella stessa sessione senza uscire
     * non deve aprire, al suo primo salvataggio, il referto dell'altro (revisione del 24/11).
     */
    @Test
    @DisplayName("la parte che aspetta è di chi l'ha caricata: a un altro atleta nella stessa sessione non si apre")
    void theWaitingPartBelongsToItsAthlete() {
        consents(true, true);
        read(LABS, REPORT);
        paper.handOver(PaperUpload.From.LABS, ATHLETE, List.of(), false, new RedirectAttributesModelMap(), session);

        RedirectAttributes other = new RedirectAttributesModelMap();
        assertThat(paper.next(PaperUpload.From.LABS, UUID.randomUUID(), other, session)).isNull();
        assertThat(flash(other)).isEmpty();
        assertThat(paper.next(PaperUpload.From.LABS, ATHLETE, new RedirectAttributesModelMap(), session))
                .as("ed è buttata: non torna nemmeno al primo").isNull();
    }

    /**
     * Il consenso resta di ogni sezione: quello delle analisi non fa tenere un referto. Un atleta che ha ritirato il
     * consenso ai referti non lo ridà caricando da «Le tue analisi».
     */
    @Test
    @DisplayName("una parte dell'altra sezione si tiene solo con il consenso di quella sezione, già dato")
    void theOtherSectionNeedsItsOwnConsent() {
        when(labs.consentToRead(eq(ATHLETE), anyBoolean(), any())).thenReturn(true);
        when(reports.consentToRead(eq(ATHLETE), eq(false), any())).thenReturn(false);
        read(null, REPORT);
        RedirectAttributes onlyReport = new RedirectAttributesModelMap();
        assertThat(paper.handOver(PaperUpload.From.LABS, ATHLETE, List.of(), true, onlyReport, session))
                .isEqualTo("redirect:/analisi?carica#carica");
        assertThat(flash(onlyReport)).containsEntry("labScanError", "paper.scan.error.reportNeedsConsent")
                .doesNotContainKey("reportSheet");
        org.mockito.Mockito.verify(reader).giveBack(any());


        read(LABS, REPORT);
        RedirectAttributes both = new RedirectAttributesModelMap();
        assertThat(paper.handOver(PaperUpload.From.LABS, ATHLETE, List.of(), true, both, session))
                .isEqualTo("redirect:/analisi?controlla#controlla");
        assertThat(flash(both)).containsKey("labSheet").containsEntry("paperLeftBehind", true)
                .doesNotContainKeys("reportSheet", "paperAlso");
        assertThat(paper.next(PaperUpload.From.LABS, ATHLETE, new RedirectAttributesModelMap(), session)).isNull();
    }

    @Test
    @DisplayName("senza il consenso della pagina di partenza non si legge niente, e un rifiuto della lettura torna nel foglio")
    void noConsentNoReadingAndARefusalComesBack() {
        consents(false, true);
        RedirectAttributes redirect = new RedirectAttributesModelMap();
        assertThat(paper.handOver(PaperUpload.From.LABS, ATHLETE, List.of(), false, redirect, session))
                .isEqualTo("redirect:/analisi?carica#carica");
        assertThat(flash(redirect)).containsEntry("labScanError", "labs.consent.needed");
        org.mockito.Mockito.verify(reader, org.mockito.Mockito.never()).read(any(), any());

        consents(true, true);
        when(reader.read(eq(ATHLETE), any())).thenReturn(new MedicalPaperReader.Read(null, null,
                "paper.scan.error.seen.FOOD", null));
        RedirectAttributes refused = new RedirectAttributesModelMap();
        assertThat(paper.handOver(PaperUpload.From.REPORTS, ATHLETE, List.of(), false, refused, session))
                .isEqualTo("redirect:/referti?carica#carica");
        assertThat(flash(refused)).containsEntry("reportScanError", "paper.scan.error.seen.FOOD");
    }

    /**
     * 25/11: sette pagine dove una lettura ne prende sei si fermano prima del consenso, del tetto delle foto all'ora e
     * della lettura. Prima il numero lo contava solo il lettore, dopo aver copiato e decodificato ogni foto.
     */
    @Test
    @DisplayName("più pagine di quelle che una lettura prende: la frase, e nessun tetto, consenso o lettura toccati")
    void tooManyPagesAreRefusedBeforeAnythingElse() {
        List<org.springframework.web.multipart.MultipartFile> seven = new java.util.ArrayList<>();
        for (int i = 0; i < MedicalPaperReader.MAX_PAGES + 1; i++) {
            seven.add(new org.springframework.mock.web.MockMultipartFile("photo", "p.jpg", "image/jpeg", new byte[] {1}));
        }
        RedirectAttributes redirect = new RedirectAttributesModelMap();

        paper.handOver(PaperUpload.From.REPORTS, ATHLETE, seven, true, redirect, session);

        assertThat(flash(redirect)).containsValue("paper.scan.error.tooManyPhotos");
        org.mockito.Mockito.verifyNoInteractions(limit, intake, reader, labs, reports);
    }
}
