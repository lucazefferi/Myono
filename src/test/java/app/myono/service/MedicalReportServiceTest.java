package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.GymCoachReply;
import app.myono.dto.MedicalReport;
import app.myono.dto.ReportDraft;
import app.myono.model.BodyArea;
import app.myono.repository.MedicalReportRepository;

/**
 * I referti medici (20/11): il salvataggio controlla il testo e le date, il consenso è nel cancello della scrittura, ogni scrittura
 * avvisa la home, i referti si raggruppano per zona, e la spiegazione la scrive il coach solo sul referto dell'atleta.
 */
class MedicalReportServiceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 20);
    private static final String BODY = "REFERTO: verosimili esiti di meniscectomia parziale mediale.";

    private MedicalReportRepository repository;
    private OneShotCoach coach;
    private ApplicationEventPublisher events;
    private MedicalReportService service;

    /** I pacchetti veri, per i servizi costruiti dentro una prova. */
    private ResourceBundleMessageSource messages;

    @BeforeEach
    void setUp() {
        repository = mock(MedicalReportRepository.class);
        coach = mock(OneShotCoach.class);
        events = mock(ApplicationEventPublisher.class);
        messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        service = new MedicalReportService(repository, coach, messages, events);
    }

    private static ReportDraft draft(String name, LocalDate takenOn, String body) {
        return new ReportDraft(name, MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, takenOn, null,
                "CDS Genova Multedo", body);
    }

    @Test
    @DisplayName("salva il testo controllato, avvisa la home, e senza nome ne propone uno dal tipo e dalla zona")
    void saveWritesAndTellsTheHome() {
        when(repository.saveUnderConsent(eq(ATHLETE), any())).thenReturn(true);

        MedicalReportService.Saved saved = service.save(ATHLETE, draft("  ", TODAY.minusDays(4), BODY), TODAY, Locale.ITALIAN);

        assertThat(saved.errorKey()).isNull();
        ArgumentCaptor<MedicalReport> written = ArgumentCaptor.forClass(MedicalReport.class);
        verify(repository).saveUnderConsent(eq(ATHLETE), written.capture());
        assertThat(written.getValue().name()).isEqualTo("Risonanza magnetica ginocchio, lato destro");
        assertThat(written.getValue().body()).isEqualTo(BODY);
        assertThat(written.getValue().side()).isEqualTo(BodyArea.Side.RIGHT);
        assertThat(saved.reportId()).isEqualTo(written.getValue().id());
        verify(events).publishEvent(new ReportSaved(ATHLETE));
    }

    @Test
    @DisplayName("il testo vuoto, senza data, o con una data nel futuro non si salva e non avvisa nessuno")
    void theChecksRefuse() {
        assertThat(service.save(ATHLETE, draft("RM", TODAY, "   "), TODAY, Locale.ITALIAN).errorKey())
                .isEqualTo("reports.error.noText");
        assertThat(service.save(ATHLETE, draft("RM", null, BODY), TODAY, Locale.ITALIAN).errorKey())
                .isEqualTo("reports.error.noDate");
        assertThat(service.save(ATHLETE, draft("RM", TODAY.plusDays(2), BODY), TODAY, Locale.ITALIAN).errorKey())
                .isEqualTo("reports.error.badDate");

        verify(repository, never()).saveUnderConsent(any(), any());
        verify(events, never()).publishEvent(any(ReportSaved.class));
    }

    @Test
    @DisplayName("senza consenso, o al tetto, il cancello non scrive e lo dice: nessun evento")
    void theConsentIsTheGate() {
        when(repository.saveUnderConsent(eq(ATHLETE), any())).thenReturn(false);
        when(repository.consent(ATHLETE)).thenReturn(Optional.empty());
        assertThat(service.save(ATHLETE, draft("RM", TODAY, BODY), TODAY, Locale.ITALIAN).errorKey())
                .isEqualTo("reports.consent.missing");

        when(repository.consent(ATHLETE)).thenReturn(Optional.of(new MedicalReportRepository.Consent(Instant.now(), null)));
        assertThat(service.save(ATHLETE, draft("RM", TODAY, BODY), TODAY, Locale.ITALIAN).errorKey())
                .isEqualTo("reports.error.full");
        verify(events, never()).publishEvent(any(ReportSaved.class));
    }

    @Test
    @DisplayName("il consenso si dà solo con la casella spuntata, e una volta data non si chiede più")
    void consentToRead() {
        when(repository.consent(ATHLETE)).thenReturn(Optional.empty());
        assertThat(service.consentToRead(ATHLETE, false, Instant.now())).isFalse();
        verify(repository, never()).grantConsent(any(), any());

        assertThat(service.consentToRead(ATHLETE, true, Instant.parse("2026-11-20T08:00:00Z"))).isTrue();
        verify(repository).grantConsent(ATHLETE, Instant.parse("2026-11-20T08:00:00Z"));

        when(repository.consent(ATHLETE)).thenReturn(Optional.of(new MedicalReportRepository.Consent(Instant.now(), null)));
        assertThat(service.consentToRead(ATHLETE, false, Instant.now())).isTrue();

        // Spento da «I tuoi consensi» (29/11): non vale finché la casella non lo riaccende.
        Instant off = Instant.parse("2026-11-29T10:00:00Z");
        when(repository.consent(ATHLETE)).thenReturn(Optional.of(new MedicalReportRepository.Consent(Instant.now(), off)));
        assertThat(service.consentToRead(ATHLETE, false, off)).as("spento, senza casella non si legge").isFalse();
        assertThat(service.consentToRead(ATHLETE, true, off.plusSeconds(60))).isTrue();
        verify(repository).coach(ATHLETE, true, off.plusSeconds(60));
        verify(events).publishEvent(new ReportSaved(ATHLETE));
    }

    @Test
    @DisplayName("la pagina raggruppa per zona e lato, la zona con il referto più recente per prima, «Altro» per chi non ha zona")
    void theGroups() {
        MedicalReport knee = new MedicalReport(UUID.randomUUID(), "RM ginocchio", MedicalReport.Kind.MRI, BodyArea.KNEE,
                BodyArea.Side.RIGHT, LocalDate.of(2026, 11, 16), null, null, BODY, null, null, Instant.now());
        MedicalReport kneeOld = new MedicalReport(UUID.randomUUID(), "Eco ginocchio", MedicalReport.Kind.ULTRASOUND, BodyArea.KNEE,
                BodyArea.Side.RIGHT, LocalDate.of(2025, 3, 21), null, null, BODY, null, null, Instant.now());
        MedicalReport shoulder = new MedicalReport(UUID.randomUUID(), "RM spalla", MedicalReport.Kind.MRI, BodyArea.SHOULDER,
                BodyArea.Side.LEFT, LocalDate.of(2026, 6, 9), null, null, BODY, null, null, Instant.now());
        MedicalReport other = new MedicalReport(UUID.randomUUID(), "Visita cardiologica", MedicalReport.Kind.VISIT, null,
                BodyArea.Side.NONE, LocalDate.of(2026, 11, 18), null, null, BODY, null, null, Instant.now());
        when(repository.reports(ATHLETE)).thenReturn(List.of(knee, other, shoulder, kneeOld));
        when(repository.consent(ATHLETE)).thenReturn(Optional.of(new MedicalReportRepository.Consent(Instant.now(), null)));

        MedicalReportService.Overview overview = service.overview(ATHLETE, Locale.ITALIAN);

        assertThat(overview.total()).isEqualTo(4);
        assertThat(overview.groups()).extracting(MedicalReportService.Group::label)
                .containsExactly("Ginocchio, lato destro", "Spalla, lato sinistro", "Altro");
        assertThat(overview.groups().get(0).reports()).containsExactly(knee, kneeOld);
    }

    @Test
    @DisplayName("la spiegazione la scrive il coach sul referto dell'atleta, nella corsia delle domande, e si salva")
    void explainWritesOnTheReport() {
        UUID id = UUID.randomUUID();
        MedicalReport report = new MedicalReport(id, "RM", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, TODAY, null,
                null, BODY, null, null, Instant.now());
        when(repository.ofReport(ATHLETE, id)).thenReturn(Optional.of(report));
        when(repository.consent(ATHLETE)).thenReturn(Optional.of(new MedicalReportRepository.Consent(Instant.now(), null)));
        when(coach.ask(eq(ATHLETE), eq("report-explain"), any(), any(), any())).thenReturn(GymCoachReply.answered("<p>In parole semplici.</p>"));

        assertThat(service.explain(ATHLETE, id, Instant.parse("2026-11-20T09:00:00Z"))).isNull();

        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(coach).ask(eq(ATHLETE), eq("report-explain"), eq(MedicalReportService.EXPLAIN_RULES), context.capture(), any());
        assertThat(context.getValue()).contains(BODY).contains("MRI").contains("KNEE RIGHT");
        verify(repository).setExplanation(ATHLETE, id, "<p>In parole semplici.</p>", Instant.parse("2026-11-20T09:00:00Z"));
    }

    @Test
    @DisplayName("un referto non suo, o senza consenso, non chiama il modello; e una risposta rifiutata dice perché")
    void explainRefuses() {
        UUID id = UUID.randomUUID();
        when(repository.ofReport(ATHLETE, id)).thenReturn(Optional.empty());
        assertThat(service.explain(ATHLETE, id, Instant.now())).isEqualTo("reports.error.gone");
        verify(coach, never()).ask(any(), any(), any(), any(), any());

        MedicalReport report = new MedicalReport(id, "RM", MedicalReport.Kind.MRI, null, BodyArea.Side.NONE, TODAY, null, null, BODY,
                null, null, Instant.now());
        when(repository.ofReport(ATHLETE, id)).thenReturn(Optional.of(report));
        when(repository.consent(ATHLETE)).thenReturn(Optional.of(new MedicalReportRepository.Consent(Instant.now(), null)));
        when(coach.ask(any(), any(), any(), any(), any())).thenReturn(GymCoachReply.unavailable("reports.explain.error.busy"));
        assertThat(service.explain(ATHLETE, id, Instant.now())).isEqualTo("reports.explain.error.busy");
        verify(repository, never()).setExplanation(any(), any(), any(), any());

        // Il referto c'è e il consenso è spento: la frase dice dove si riaccende, e il modello non si chiama.
        org.mockito.Mockito.clearInvocations(coach);
        when(repository.consent(ATHLETE)).thenReturn(Optional.of(new MedicalReportRepository.Consent(Instant.now(), Instant.now())));
        assertThat(service.explain(ATHLETE, id, Instant.now())).isEqualTo("reports.explain.off");
        verify(coach, never()).ask(any(), any(), any(), any(), any());
    }

    /**
     * Spegnere o riaccendere i referti avvisa la home come un referto salvato (revisione del 29/11): il referto non è
     * nell'impronta dei fatti, e senza l'evento il consiglio di «Oggi» scritto con i referti restava a schermo. Un tocco che
     * non cambia niente, o senza consenso, non riscrive niente.
     */
    @Test
    @DisplayName("spegnere e riaccendere i referti riscrive il consiglio di «Oggi»; un tocco che non cambia niente no")
    void theSwitchTellsTheHome() {
        Instant given = Instant.parse("2026-11-20T09:00:00Z");
        Instant off = Instant.parse("2026-11-29T10:00:00Z");
        when(repository.consent(ATHLETE)).thenReturn(Optional.of(new MedicalReportRepository.Consent(given, null)),
                Optional.of(new MedicalReportRepository.Consent(given, off)));
        service.coach(ATHLETE, false, off);
        verify(repository).coach(ATHLETE, false, off);
        verify(events, org.mockito.Mockito.times(1)).publishEvent(new ReportSaved(ATHLETE));

        when(repository.consent(ATHLETE)).thenReturn(Optional.of(new MedicalReportRepository.Consent(given, off)));
        service.coach(ATHLETE, false, off);
        verify(events, org.mockito.Mockito.times(1)).publishEvent(new ReportSaved(ATHLETE));

        when(repository.consent(ATHLETE)).thenReturn(Optional.of(new MedicalReportRepository.Consent(given, off)),
                Optional.of(new MedicalReportRepository.Consent(given, null)));
        service.coach(ATHLETE, true, off.plusSeconds(60));
        verify(events, org.mockito.Mockito.times(2)).publishEvent(new ReportSaved(ATHLETE));

        when(repository.consent(ATHLETE)).thenReturn(Optional.empty());
        service.coach(ATHLETE, true, off.plusSeconds(120));
        verify(events, org.mockito.Mockito.times(2)).publishEvent(new ReportSaved(ATHLETE));
    }

    @Test
    @DisplayName("togliere un referto avvisa la home; un id non suo no")
    void deleteTellsTheHome() {
        UUID id = UUID.randomUUID();
        when(repository.delete(ATHLETE, id)).thenReturn(true);
        assertThat(service.delete(ATHLETE, id)).isTrue();
        verify(events).publishEvent(new ReportSaved(ATHLETE));

        assertThat(service.delete(ATHLETE, UUID.randomUUID())).isFalse();
        verify(events, org.mockito.Mockito.times(1)).publishEvent(new ReportSaved(ATHLETE));
    }

    @Test
    @DisplayName("la carta «Novità»: accettare vuole la casella, e dà il consenso; «Non ora» chiude senza consenso")
    void theNoticeIsAnsweredOnce() {
        java.time.Instant now = java.time.Instant.parse("2026-11-20T09:00:00Z");
        when(repository.consent(ATHLETE)).thenReturn(java.util.Optional.empty());

        assertThat(service.answerNotice(ATHLETE, true, false, now)).as("accetto senza casella: non è un consenso").isFalse();
        verify(repository, never()).grantConsent(any(), any());
        verify(repository, never()).answerNotice(any(), any());

        assertThat(service.answerNotice(ATHLETE, false, false, now)).isTrue();
        verify(repository).answerNotice(ATHLETE, now);
        verify(repository, never()).grantConsent(any(), any());

        assertThat(service.answerNotice(ATHLETE, true, true, now)).isTrue();
        verify(repository).grantConsent(ATHLETE, now);
        verify(repository, org.mockito.Mockito.times(2)).answerNotice(ATHLETE, now);
    }

    @Test
    @DisplayName("la spiegazione sa gli sport e gli infortuni aperti, e a quale è legato il referto; mai note né date")
    void theExplanationKnowsWhoReads() {
        UserService users = mock(UserService.class);
        when(users.getDisciplines(ATHLETE)).thenReturn(List.of(
                new app.myono.dto.AthleteDiscipline(app.myono.model.SportType.RUNNING, null, null, null),
                new app.myono.dto.AthleteDiscipline(app.myono.model.SportType.STRENGTH, null, null, null)));
        UUID menisco = UUID.randomUUID();
        when(repository.injuryChoices(eq(ATHLETE), org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(
                new MedicalReportRepository.InjuryChoice(menisco, "Menisco destro", false),
                new MedicalReportRepository.InjuryChoice(UUID.randomUUID(), "Spalla vecchia", true)));
        MedicalReportService service = new MedicalReportService(repository, coach, messages, events, users);
        MedicalReport linked = new MedicalReport(UUID.randomUUID(), "RM", MedicalReport.Kind.MRI, BodyArea.KNEE,
                BodyArea.Side.RIGHT, TODAY, null, null, BODY, null, null, null, menisco, "Menisco destro");

        String line = service.athleteLine(ATHLETE, linked);

        assertThat(line).contains("ATHLETE TRAINS: running, strength")
                .contains("OPEN INJURIES THE ATHLETE RECORDED: \"Menisco destro\"")
                .contains("THIS REPORT IS LINKED TO THE INJURY: \"Menisco destro\"").doesNotContain("Spalla vecchia");
        assertThat(new MedicalReportService(repository, coach, null, events).athleteLine(ATHLETE, linked))
                .as("senza lo strato degli sport, restano gli infortuni").doesNotContain("ATHLETE TRAINS");
    }

    @Test
    @DisplayName("l'infortunio si preseleziona solo se è uno, sulla zona del referto, e il lato non lo contraddice")
    void theLikelyInjuryIsPreselectedOnlyWhenThereIsNoDoubt() {
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        service.setHistory(history);
        app.myono.model.AthleteInjury menisco = new app.myono.model.AthleteInjury(ATHLETE, "Menisco ginocchio destro", TODAY.minusDays(9), null);
        app.myono.model.AthleteInjury spalla = new app.myono.model.AthleteInjury(ATHLETE, "Spalla sinistra", TODAY.minusDays(40), null);
        ReportDraft knee = new ReportDraft("RM", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, TODAY, null, null, BODY);

        when(history.openInjuries(ATHLETE)).thenReturn(List.of(menisco, spalla));
        assertThat(service.withTheLikelyInjury(ATHLETE, knee).injuryId()).as("uno solo sul ginocchio destro").isEqualTo(menisco.getId());

        ReportDraft leftKnee = new ReportDraft("RM", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.LEFT, TODAY, null, null, BODY);
        assertThat(service.withTheLikelyInjury(ATHLETE, leftKnee).injuryId()).as("destro contro sinistro: no").isNull();

        ReportDraft noArea = new ReportDraft("RM", MedicalReport.Kind.OTHER, null, BodyArea.Side.NONE, TODAY, null, null, BODY);
        assertThat(service.withTheLikelyInjury(ATHLETE, noArea).injuryId()).as("senza zona, niente").isNull();

        app.myono.model.AthleteInjury second = new app.myono.model.AthleteInjury(ATHLETE, "Rotula ginocchio destro", TODAY.minusDays(3), null);
        when(history.openInjuries(ATHLETE)).thenReturn(List.of(menisco, second));
        assertThat(service.withTheLikelyInjury(ATHLETE, knee).injuryId()).as("due candidati: niente").isNull();

        assertThat(MedicalReportService.sidesAgree(BodyArea.Side.NONE, BodyArea.Side.LEFT)).isTrue();
        assertThat(MedicalReportService.sidesAgree(BodyArea.Side.BOTH, BodyArea.Side.RIGHT)).isTrue();
        assertThat(MedicalReportService.sidesAgree(BodyArea.Side.LEFT, BodyArea.Side.RIGHT)).isFalse();
    }

    /**
     * A report of a suspected C6 fracture left the condition at 100 and the sessions as they were (13/12): only an open
     * injury moves them. Saved with the box ticked, the injury opens with the report's zone, side and exam date, and the
     * report is linked to it.
     */
    @Test
    @DisplayName("un referto salvato con la casella spuntata apre l'infortunio, con zona, lato e data, e ci si collega")
    void aTickedReportOpensItsInjury() {
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        service.setHistory(history);
        UUID injury = UUID.randomUUID();
        when(repository.saveUnderConsent(eq(ATHLETE), any())).thenReturn(true);
        when(history.hurt(eq(ATHLETE), any(), any(), any(), any(), any())).thenReturn(Optional.of(injury));
        ReportDraft neck = new ReportDraft("Visita ortopedica cervicale", MedicalReport.Kind.VISIT, BodyArea.NECK,
                BodyArea.Side.NONE, TODAY.minusDays(3), null, null, "Sospetta infrazione di C6.", null,
                "Sospetta infrazione C6");

        MedicalReportService.Saved saved = service.save(ATHLETE, neck, TODAY, Locale.ITALIAN);

        assertThat(saved.injuryKey()).isEqualTo("reports.injury.opened");
        verify(history).hurt(eq(ATHLETE), eq("Sospetta infrazione C6"), eq(TODAY.minusDays(3)),
                eq("Dal referto «Visita ortopedica cervicale» del 17/11/2026."), eq(BodyArea.NECK), eq(BodyArea.Side.NONE));
        verify(repository).linkInjury(ATHLETE, saved.reportId(), injury);
        verify(events).publishEvent(new ReportSaved(ATHLETE));
    }

    @Test
    @DisplayName("senza un nome l'infortunio prende la zona; senza casella o già collegato non se ne apre nessuno; con dieci aperti il referto resta")
    void theInjuryOnlyWhenAsked() {
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        service.setHistory(history);
        when(repository.saveUnderConsent(eq(ATHLETE), any())).thenReturn(true);
        when(history.hurt(eq(ATHLETE), any(), any(), any(), any(), any())).thenReturn(Optional.of(UUID.randomUUID()));

        service.save(ATHLETE, new ReportDraft("RM", MedicalReport.Kind.MRI, BodyArea.KNEE, BodyArea.Side.RIGHT, TODAY, null,
                null, BODY, null, ""), TODAY, Locale.ITALIAN);
        verify(history).hurt(eq(ATHLETE), eq("Ginocchio, lato destro"), any(), any(), eq(BodyArea.KNEE), eq(BodyArea.Side.RIGHT));

        MedicalReportService.Saved unticked = service.save(ATHLETE, draft("RM", TODAY, BODY), TODAY, Locale.ITALIAN);
        assertThat(unticked.injuryKey()).isNull();
        MedicalReportService.Saved linked = service.save(ATHLETE, new ReportDraft("RM", MedicalReport.Kind.MRI, BodyArea.KNEE,
                BodyArea.Side.RIGHT, TODAY, null, null, BODY, UUID.randomUUID(), "Menisco"), TODAY, Locale.ITALIAN);
        assertThat(linked.injuryKey()).as("già collegato a uno che c'è").isNull();
        verify(history, org.mockito.Mockito.times(1)).hurt(any(), any(), any(), any(), any(), any());

        when(history.hurt(eq(ATHLETE), any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        MedicalReportService.Saved full = service.save(ATHLETE, new ReportDraft("RM", MedicalReport.Kind.MRI, BodyArea.KNEE,
                BodyArea.Side.RIGHT, TODAY, null, null, BODY, null, "Menisco"), TODAY, Locale.ITALIAN);
        assertThat(full.errorKey()).as("il referto si salva lo stesso").isNull();
        assertThat(full.injuryKey()).isEqualTo("reports.injury.full");
    }
}
