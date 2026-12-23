package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import app.myono.model.AthleteInjury;
import app.myono.model.BodyPlace;

/**
 * Gli infortuni aperti arrivano a ogni coach.
 *
 * <p>Scan di produzione S-059: la pagina Infortuni scriveva in una tabella che nessun prompt leggeva.
 * Un atleta segnava «tendine d'Achille» e il coach, il giorno dopo, poteva proporgli ripetute in
 * salita - oppure, non sapendo niente, restare sul generico, che e' il difetto riportato come
 * <i>«i consigli sono troppo generici»</i>.
 *
 * <p>Il blocco si rende qui davvero, con un infortunio vero; e il coach della palestra si esegue con
 * il servizio vero, per vedere che il blocco arriva nel testo mandato al modello. Per gli altri
 * quattro, il cui costruttore porta venti dipendenze, la prova e' la chiamata nel sorgente, senza
 * commenti: un fatto sul sorgente, che e' il caso in cui una lettura del testo e' la forma giusta.
 */
class EveryCoachKnowsTheInjuriesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 23);

    private static AthleteInjury achilles() {
        return new AthleteInjury(UUID.randomUUID(), "Tendine d'Achille sinistro",
                TODAY.minusDays(13), "Fa male la mattina e in salita");
    }

    @Test
    @DisplayName("il blocco nomina l'infortunio, conta i giorni e dice di costruirci intorno")
    void theBlockNamesTheInjury() {
        StringBuilder text = new StringBuilder();
        OpenInjuries.appendTo(text, List.of(achilles()), TODAY);

        assertThat(text.toString())
                .contains("Tendine d'Achille sinistro")
                .as("i giorni li conta Java, non il modello")
                .contains("13 day(s) ago")
                .contains("Fa male la mattina e in salita")
                .contains("EVERY RECOMMENDATION FITS AROUND THESE")
                .contains("physiotherapist");
    }

    /**
     * I posti che fanno male oggi, per le sedute di oggi e di domani (01/12, {@link ScheduledSessions#HURTS}): ogni dolore
     * aperto, anche lieve (in palestra alleggerisce), e la zona di un infortunio che limita ancora; un infortunio con cui
     * l'atleta convive no.
     */
    @Test
    @DisplayName("i posti che fanno male oggi: ogni dolore aperto e gli infortuni che limitano ancora")
    void whatHurtsToday() {
        UUID athlete = UUID.randomUUID();
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        app.myono.repository.PainReportRepository pains = mock(app.myono.repository.PainReportRepository.class);
        when(pains.openFor(athlete)).thenReturn(List.of(
                new app.myono.repository.PainReportRepository.PainReport(app.myono.model.BodyArea.CALF,
                        app.myono.model.BodyArea.Side.RIGHT, 8, TODAY, null),
                new app.myono.repository.PainReportRepository.PainReport(app.myono.model.BodyArea.QUADS,
                        app.myono.model.BodyArea.Side.LEFT, 2, TODAY, null)));
        AthleteInjury livedWith = new AthleteInjury(athlete, "Spalla destra", TODAY.minusDays(400), null);
        livedWith.liveWith();
        when(history.openInjuries(athlete)).thenReturn(List.of(
                new AthleteInjury(athlete, "Ginocchio sinistro", TODAY.minusDays(3), null), livedWith));

        assertThat(new OpenInjuries(history, pains).hurting(athlete, TODAY)).containsExactly(
                new OpenInjuries.Hurt(app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT, 8, false),
                new OpenInjuries.Hurt(app.myono.model.BodyArea.QUADS, app.myono.model.BodyArea.Side.LEFT, 2, false),
                new OpenInjuries.Hurt(app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.LEFT, 0, true));
    }

    /**
     * Luca, 23/12, with this very injury: the dot belongs on the collarbone, and the area of the injury stays the shoulder.
     * Since the coach reads where an injury is, this is what the silhouette shows until that reading is there.
     */
    @Test
    @DisplayName("finché il coach non l'ha letto, un infortunio della clavicola si riconosce dal nome, e uno della spalla no")
    void anInjuryOfTheCollarbone() {
        UUID athlete = UUID.randomUUID();
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        app.myono.repository.PainReportRepository pains = mock(app.myono.repository.PainReportRepository.class);
        java.util.function.Function<String, List<OpenInjuries.Mark>> marks = name -> {
            when(history.openInjuries(athlete)).thenReturn(List.of(new AthleteInjury(athlete, name, TODAY.minusDays(3), null)));
            return new OpenInjuries(history, pains).marks(athlete, TODAY, null, null);
        };
        for (String name : List.of("Lussazione acromion claveare destra", "Lussazione acromion-clavicolare", "Frattura della clavicola",
                "Lussazione acromioclaveare", "Distorsione sterno-claveare", "AC joint sprain", "Broken collarbone", "Fractured right clavicle")) {
            assertThat(marks.apply(name)).as(name).isNotEmpty().allMatch(mark -> mark.place() == BodyPlace.COLLARBONE);
        }
        assertThat(marks.apply("Lussazione acromion claveare destra")).as("un posto solo, anche se il nome dice spalla e collo")
                .containsExactly(new OpenInjuries.Mark(BodyPlace.COLLARBONE, app.myono.model.BodyArea.Side.RIGHT, 0, true));
        assertThat(new OpenInjuries(history, pains).hurting(athlete, TODAY)).as("la zona resta la spalla, per tutti i coach")
                .extracting(OpenInjuries.Hurt::area).contains(app.myono.model.BodyArea.SHOULDER);
        for (String name : List.of("Lussazione della spalla destra", "Conflitto subacromiale", "Borsite sub-acromiale",
                "Impingement sub acromiale", "Tendinite del sovraspinato")) {
            assertThat(marks.apply(name)).as(name).noneMatch(mark -> mark.place() == BodyPlace.COLLARBONE);
        }
    }

    /** Luca, 23/12: «Dolori e infortuni vanno sempre letti dal modello e posizionati nella parte corretta della silouette». */
    @Test
    @DisplayName("sulla sagoma un infortunio sta dove l'ha letto il coach, e uno non ancora letto si fa leggere")
    void theSilhouetteMarksWhereTheCoachReadIt() {
        UUID athlete = UUID.randomUUID();
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        app.myono.repository.PainReportRepository pains = mock(app.myono.repository.PainReportRepository.class);
        org.springframework.context.ApplicationEventPublisher events = mock(org.springframework.context.ApplicationEventPublisher.class);
        OpenInjuries open = new OpenInjuries(history, pains);
        open.setEvents(events);
        app.myono.model.BodyArea.Side right = app.myono.model.BodyArea.Side.RIGHT;

        // No closed word names the ribs: before the reading the silhouette had nothing to draw.
        AthleteInjury ribs = new AthleteInjury(athlete, "Frattura tre costole dx", TODAY.minusDays(3), null);
        when(history.openInjuries(athlete)).thenReturn(List.of(ribs));
        assertThat(open.marks(athlete, TODAY, null, null)).isEmpty();
        org.mockito.Mockito.verify(events).publishEvent(new app.myono.event.InjuryToRead(athlete, ribs.getId()));

        ribs.readCheckInterval((short) 28, app.myono.model.InjuryNature.SIMPLE_FRACTURE,
                AthleteInjury.fingerprintOf("Frattura tre costole dx", null));
        ribs.readWhere(BodyPlace.RIBS, right);
        org.mockito.Mockito.clearInvocations(events);
        assertThat(open.marks(athlete, TODAY, null, null)).containsExactly(new OpenInjuries.Mark(BodyPlace.RIBS, right, 0, true));
        org.mockito.Mockito.verifyNoInteractions(events);

        // The reading wins over the words: «spalla» in the name, and the coach read the shoulder blade.
        AthleteInjury blade = new AthleteInjury(athlete, "Frattura alla spalla, la scapola", TODAY.minusDays(3), null);
        blade.readCheckInterval((short) 28, app.myono.model.InjuryNature.SIMPLE_FRACTURE,
                AthleteInjury.fingerprintOf("Frattura alla spalla, la scapola", null));
        blade.readWhere(BodyPlace.SHOULDER_BLADE, app.myono.model.BodyArea.Side.NONE);
        when(history.openInjuries(athlete)).thenReturn(List.of(blade));
        assertThat(open.marks(athlete, TODAY, null, null)).extracting(OpenInjuries.Mark::place)
                .containsExactly(BodyPlace.SHOULDER_BLADE);

        // Read, and not a place on the body: back to the words, and not asked again.
        AthleteInjury knee = new AthleteInjury(athlete, "Ginocchio sinistro", TODAY.minusDays(3), null);
        knee.readCheckInterval((short) 7, app.myono.model.InjuryNature.CONTRACTURE, AthleteInjury.fingerprintOf("Ginocchio sinistro", null));
        knee.readWhere(BodyPlace.NOWHERE, app.myono.model.BodyArea.Side.NONE);
        when(history.openInjuries(athlete)).thenReturn(List.of(knee));
        assertThat(open.marks(athlete, TODAY, null, null))
                .containsExactly(new OpenInjuries.Mark(BodyPlace.KNEE, app.myono.model.BodyArea.Side.LEFT, 0, true));
        org.mockito.Mockito.verifyNoInteractions(events);

        // A pain is on the place of its zone, with its number.
        when(history.openInjuries(athlete)).thenReturn(List.of());
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                app.myono.model.BodyArea.CALF, right, 6, TODAY, null)));
        assertThat(open.marks(athlete, TODAY, null, null)).containsExactly(new OpenInjuries.Mark(BodyPlace.CALF, right, 6, false));
    }

    @Test
    @DisplayName("senza infortuni aperti non si scrive niente: un titolo vuoto invita a inventare")
    void nothingOpenNothingWritten() {
        StringBuilder text = new StringBuilder();
        OpenInjuries.appendTo(text, List.of(), TODAY);
        assertThat(text).isEmpty();
    }

    @Test
    @DisplayName("oltre il tetto si dice quanti ne restano, invece di tacerli")
    void beyondTheCapTheRestAreCounted() {
        List<AthleteInjury> many = java.util.stream.IntStream.range(0, OpenInjuries.MOST + 3)
                .mapToObj(i -> new AthleteInjury(UUID.randomUUID(), "Fastidio " + i, TODAY, null))
                .toList();
        StringBuilder text = new StringBuilder();
        OpenInjuries.appendTo(text, many, TODAY);
        assertThat(text.toString()).contains("and 3 more still open");
    }

    /**
     * I dolori detti alla chat (05/10) arrivano a ogni coach dallo stesso blocco, detti come dolori e non come
     * infortuni, con i giorni contati da Java. E l'impronta dei riquadri si muove per fascia: da 4 a 5 il consiglio
     * è lo stesso, e cinque riquadri riscritti per un punto sono una spesa per niente.
     */
    @Test
    @DisplayName("un dolore detto alla chat arriva a ogni coach, e l'impronta si muove per fascia")
    void aPainReachesEveryCoachByBand() {
        UUID athlete = UUID.randomUUID();
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        app.myono.repository.PainReportRepository pains = mock(app.myono.repository.PainReportRepository.class);
        var calf = new app.myono.repository.PainReportRepository.PainReport(app.myono.model.BodyArea.CALF,
                app.myono.model.BodyArea.Side.RIGHT, 4, TODAY.minusDays(2), java.time.Instant.now());
        when(pains.openFor(athlete)).thenReturn(List.of(calf));
        OpenInjuries injuries = new OpenInjuries(history, pains);

        StringBuilder text = new StringBuilder();
        injuries.appendTo(text, athlete, TODAY);

        assertThat(text.toString()).contains("PAIN THEY TOLD THE CHAT, NOT AN INJURY")
                .contains("- calf, right: 4/10, since " + TODAY.minusDays(2) + " (2 day(s) ago)")
                .doesNotContain("INJURIES THIS ATHLETE HAS RECORDED");

        String four = injuries.fingerprint(athlete, null);
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                calf.area(), calf.side(), 5, calf.startedOn(), calf.ratedAt())));
        assertThat(injuries.fingerprint(athlete, null)).as("da 4 a 5, la stessa fascia").isEqualTo(four);
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                calf.area(), calf.side(), 6, calf.startedOn(), calf.ratedAt())));
        assertThat(injuries.fingerprint(athlete, null)).as("a 6 cambia fascia").isNotEqualTo(four);
    }

    @Test
    @DisplayName("il coach della palestra manda l'infortunio al modello insieme alla seduta")
    void theGymCoachSendsIt() {
        UUID athlete = UUID.randomUUID();
        OneShotCoach oneShot = mock(OneShotCoach.class);
        UserService users = mock(UserService.class);
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(users.getProfile(athlete)).thenReturn(mock(app.myono.dto.AthleteProfile.class));
        when(history.openInjuries(athlete)).thenReturn(List.of(achilles()));
        when(clock.today(athlete)).thenReturn(TODAY);

        GymCoachService coach = new GymCoachService(oneShot, new GymCoachPrompt(), users,
                new OpenInjuries(history, org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), clock, new AthleteNotes(mock(MemoryService.class)), mock(app.myono.repository.WorkoutSessionRepository.class), mock(EatingFigures.class), org.mockito.Mockito.mock(WeightLogService.class, ignored -> app.myono.dto.WeightTrend.none()));
        coach.sessionSummary(athlete, "WORKOUT: Gambe\nEXERCISE: Affondi in camminata, 3x12");

        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(oneShot).ask(eq(athlete), anyString(), any(), context.capture(), any());
        assertThat(context.getValue())
                .contains("Affondi in camminata")
                .contains("Tendine d'Achille sinistro");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ChatService", "DashboardCommentService",
            "GymDesigner", "GymCoachService"})
    @DisplayName("ogni coach chiama il blocco degli infortuni")
    void everyCoachCallsIt(String coach) throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/myono/service/" + coach + ".java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
        // Chi scrive un piano o una scheda legge gli infortuni dentro al ritratto completo (03/10).
        assertThat(source).as(coach).containsPattern("injuries\\.appendTo\\(\\w+, userId, |portrait\\.appendTo\\(");
    }
}
