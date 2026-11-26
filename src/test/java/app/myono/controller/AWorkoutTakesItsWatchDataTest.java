package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.ActivitySummary;
import app.myono.dto.ChatReply;
import app.myono.dto.LastSessionCard;
import app.myono.dto.TrainingDay;
import app.myono.dto.UploadResult;
import app.myono.dto.UploadedImage;
import app.myono.dto.WorkoutRating;
import app.myono.exception.NotFoundException;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ActivityService;
import app.myono.service.ChatHistoryService;
import app.myono.service.ChatService;
import app.myono.service.CoachActionTurns;
import app.myono.service.DashboardCommentService;
import app.myono.service.ImportJobService;
import app.myono.service.UploadService;
import app.myono.util.RateLimiter;

/**
 * <b>Il «+» di un allenamento</b> (Luca, 13/10): <i>«Aggiungi un + per caricare i dati dell'allenamento, metti due
 * opzione "carica file fit" e "carica screenshot dei dati" [...] associandoli a quell'allenamento così che coach possa
 * valutarli»</i>.
 *
 * <p>Tre cose, ognuna resa o chiamata e non letta: la carta ha un «+» e un foglio per ogni allenamento, fuori dalla
 * piega, con le due strade verso l'id giusto; il file va in coda legato a quell'allenamento; lo screenshot va in chat
 * con lo stesso legame. E un allenamento che non e' dell'atleta non prende niente, a nessuna delle due porte.
 */
class AWorkoutTakesItsWatchDataTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static ActivitySummary trail(UUID id, String start) {
        return new ActivitySummary(id, Instant.parse(start), SportType.TRAIL.id(), null, 2029, 6000.0, 338.2, null,
                null, null, null, null, null, "MANUAL", null, null, null, null);
    }

    private static CurrentUserProvider signedIn() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        return current;
    }

    private static String card(UUID today, UUID before, java.util.function.Consumer<org.thymeleaf.context.WebContext> more) {
        List<TrainingDay> days = List.of(
                new TrainingDay(LocalDate.parse("2026-10-13"),
                        List.of(new LastSessionCard(trail(today, "2026-10-13T16:33:00Z"), null, WorkoutRating.none(), null)),
                        List.of()),
                new TrainingDay(LocalDate.parse("2026-10-11"),
                        List.of(new LastSessionCard(trail(before, "2026-10-11T07:10:00Z"), null, WorkoutRating.none(), null)),
                        List.of()));
        return TheGymCardAlwaysHasFourTilesTest.process("fragments/last-session", "lastSession", context -> {
            context.setVariable("trainingDays", days);
            context.setVariable("when", new AthleteTimeFormat(java.time.ZoneId.of("Europe/Rome")));
            more.accept(context);
        });
    }

    private static java.util.Map<String, Object> flash(RedirectAttributesModelMap redirect) {
        return new java.util.HashMap<>(redirect.getFlashAttributes());
    }

    private static String dialog(String html, UUID id) {
        int start = html.indexOf("id=\"carica-" + id + "\"");
        assertThat(start).as("il foglio di %s", id).isPositive();
        int open = html.lastIndexOf("<dialog", start);
        return html.substring(open, html.indexOf("</dialog>", start));
    }

    @Test
    @DisplayName("ogni allenamento ha «Carica foto o file .FIT» e il suo foglio, fuori dalla piega, con le due strade verso il suo id")
    void everyWorkoutHasItsPlusAndItsSheet() {
        UUID today = UUID.randomUUID();
        UUID before = UUID.randomUUID();
        String html = card(today, before, context -> { });

        int fold = html.indexOf("<details class=\"last-session-more\"");
        int foldEnd = html.indexOf("</details>", fold);
        for (UUID id : List.of(today, before)) {
            assertThat(html)
                    .as("«Carica foto o file .FIT»: un collegamento a ?dati, che con lo script apre il foglio")
                    .contains("href=\"/dashboard?dati=" + id + "#carica-" + id + "\"")
                    .contains("data-sheet-open=\"carica-" + id + "\"");
            int sheet = html.indexOf("id=\"carica-" + id + "\"");
            assertThat(sheet < fold || sheet > foldEnd)
                    .as("il foglio di %s sta fuori dalla piega: in un <details> chiuso non si disegna", id).isTrue();

            String one = dialog(html, id);
            assertThat(one)
                    .contains("action=\"/import/onto/" + id + "\"")
                    .contains("name=\"file\"").contains("accept=\".fit\"")
                    .contains("hx-post=\"/chat/onto/" + id + "\"")
                    .contains("name=\"photo\"").contains("accept=\"image/*\"")
                    .contains("data-photo-watch")
                    .contains("Carica file .FIT").contains("Carica screenshot dei dati")
                    .as("chiuso, se il server non l'ha scelto").doesNotContain(" open=\"open\"");
            assertThat(one.split("data-send-on-choose", -1)).as("tutti e due partono alla scelta").hasSize(3);
        }
        // Dal 24/10 (mock A di Luca) il caricamento e' sotto alle caselle, e la X e' l'ultima della colonna dei comandi.
        assertThat(html).as("niente piu' grafici con il «+»").doesNotContain("has-data-plus")
                .doesNotContain("session-add-data");
        assertThat(html.indexOf("class=\"manual-entry manual-entry-open workout-load\"")).as("il caricamento sotto alle caselle")
                .isGreaterThan(html.indexOf("class=\"metric-grid\""));
        int tools = html.indexOf("last-session-tools");
        assertThat(html.indexOf("<form class=\"session-delete\"")).as("la X nella colonna dei comandi, dopo i grafici")
                .isGreaterThan(html.indexOf("last-session-charts", tools)).isLessThan(html.indexOf("class=\"metric-grid\""));
    }

    /**
     * Davide, 22/11: sotto il commento dell'ultima seduta, quando l'allenamento ha solo distanza e tempo, sempre la richiesta
     * degli screenshot del dispositivo, che apre il foglio di quell'allenamento; con il battito no.
     */
    @Test
    @DisplayName("sotto il commento la richiesta degli screenshot, solo per l'ultimo allenamento senza i dati del dispositivo")
    void aBareWorkoutAsksForTheScreenshots() {
        UUID today = UUID.randomUUID();
        String html = card(today, UUID.randomUUID(), context -> { });
        int ask = html.indexOf("class=\"last-session-ask\"");
        assertThat(ask).as("la richiesta c'è").isPositive();
        String link = html.substring(ask, html.indexOf("</a>", ask));
        assertThat(link).contains("data-sheet-open=\"carica-" + today + "\"")
                .contains("Carica gli screenshot del tuo dispositivo");
        assertThat(html.indexOf("id=\"carica-" + today + "\"")).as("e il foglio che apre c'è").isPositive();
        // Davide, 22/11: «Il commento nella home deve stare sopra alla carta che dice [...] la volta precedente».
        int giornoPrima = html.indexOf("<details class=\"last-session-more\"");
        assertThat(html.indexOf("id=\"comment-last_session\"")).as("il commento sopra «Il giorno prima»").isPositive()
                .isLessThan(giornoPrima);
        assertThat(ask).as("e la richiesta con lui").isLessThan(giornoPrima);

        ActivitySummary measured = new ActivitySummary(today, Instant.parse("2026-10-13T16:33:00Z"), SportType.RUNNING.id(),
                null, 2029, 6000.0, 338.2, 150, 172, null, 170, null, 500, "WATCH", null, null, null, null);
        String rich = TheGymCardAlwaysHasFourTilesTest.process("fragments/last-session", "lastSession", context -> {
            context.setVariable("trainingDays", List.of(new TrainingDay(LocalDate.parse("2026-10-13"),
                    List.of(new LastSessionCard(measured, null, WorkoutRating.none(), null)), List.of())));
            context.setVariable("when", new AthleteTimeFormat(java.time.ZoneId.of("Europe/Rome")));
        });
        assertThat(rich).as("con il battito e la cadenza la richiesta non c'è").doesNotContain("last-session-ask");
    }

    @Test
    @DisplayName("?dati=id manda aperto il foglio di quell'allenamento, e solo quello")
    void theAddressOpensOneSheet() {
        UUID today = UUID.randomUUID();
        UUID before = UUID.randomUUID();
        String html = card(today, before, context -> context.setVariable("openSheet",
                DashboardController.addDataSheet(before.toString())));

        assertThat(dialog(html, before)).contains("open=\"open\"").contains("data-sheet-autoopen-drop=\"dati\"");
        assertThat(dialog(html, today)).doesNotContain("open=\"open\"");
        assertThat(DashboardController.addDataSheet("../etc")).isNull();
        assertThat(DashboardController.addDataSheet(" ")).isNull();
        assertThat(DashboardController.addDataSheet(null)).isNull();
    }

    @Test
    @DisplayName("la risposta al file sta sotto la riga del suo allenamento")
    void theAnswerSitsUnderItsWorkout() {
        UUID today = UUID.randomUUID();
        UUID before = UUID.randomUUID();
        String html = card(today, before, context -> {
            context.setVariable("dataFor", before);
            context.setVariable("dataKey", "activity.addData.fit.queued");
        });

        int said = html.indexOf("File ricevuto");
        assertThat(said).isPositive();
        assertThat(html.indexOf("File ricevuto", said + 1)).as("una volta sola").isNegative();
        assertThat(html.lastIndexOf("/activities/" + before + "/delete", said))
                .as("sotto la riga dell'allenamento giusto").isGreaterThan(html.lastIndexOf("/activities/" + today + "/delete", said));
    }

    // ---------- il file ----------

    private static ImportController importer(UploadService uploads, ActivityService activities, boolean allowed) {
        RateLimiter limiter = mock(RateLimiter.class);
        when(limiter.tryConsumeFor(any(), anyString(), anyLong(), any())).thenReturn(allowed);
        return new ImportController(uploads, mock(ImportJobService.class), signedIn(), limiter, 10, activities);
    }

    @Test
    @DisplayName("il .FIT va in coda legato all'allenamento scelto, e si torna sotto la sua riga")
    void theFileIsQueuedOntoTheWorkout() {
        UUID id = UUID.randomUUID();
        UploadService uploads = mock(UploadService.class);
        when(uploads.queueOnto(eq(ATHLETE), any(), eq(id))).thenReturn(UploadResult.queued("corsa.fit"));
        var redirect = new RedirectAttributesModelMap();

        String view = importer(uploads, mock(ActivityService.class), true).uploadOnto(id,
                new MockMultipartFile("file", "corsa.fit", "application/octet-stream", new byte[] {1, 2, 3}), null, redirect);

        assertThat(view).isEqualTo("redirect:/dashboard#last-session");
        verify(uploads).queueOnto(eq(ATHLETE), any(), eq(id));
        verify(uploads, never()).queue(any(), any());
        assertThat(flash(redirect)).containsEntry("dataFor", id)
                .containsEntry("dataKey", "activity.addData.fit.queued");
    }

    @Test
    @DisplayName("un allenamento non suo non prende il file; uno troppo grande non si legge; oltre il ritmo niente")
    void theFileIsRefusedWhereItMustBe() {
        UUID id = UUID.randomUUID();
        UploadService uploads = mock(UploadService.class);
        ActivityService notMine = mock(ActivityService.class);
        when(notMine.requireOwned(id, ATHLETE)).thenThrow(new NotFoundException("no"));
        MultipartFile file = new MockMultipartFile("file", "corsa.fit", "application/octet-stream", new byte[] {1});

        assertThatThrownBy(() -> importer(uploads, notMine, true).uploadOnto(id, file, null, new RedirectAttributesModelMap()))
                .isInstanceOf(NotFoundException.class);

        var limited = new RedirectAttributesModelMap();
        importer(uploads, mock(ActivityService.class), false).uploadOnto(id, file, null, limited);
        assertThat(flash(limited)).containsEntry("dataKey", "import.upload.rate-limited");

        MultipartFile huge = new MockMultipartFile("file", "enorme.fit", "application/octet-stream", new byte[1]) {
            @Override
            public long getSize() {
                return 20L * 1024 * 1024;
            }

            @Override
            public byte[] getBytes() {
                throw new AssertionError("il file e' stato letto prima di guardarne la misura");
            }
        };
        when(uploads.tooLarge("enorme.fit")).thenReturn(UploadResult.rejected("enorme.fit",
                app.myono.service.FitFileValidator.Rejection.TOO_LARGE));
        var tooLarge = new RedirectAttributesModelMap();
        importer(uploads, mock(ActivityService.class), true).uploadOnto(id, huge, null, tooLarge);
        assertThat(flash(tooLarge)).containsEntry("dataKey", "import.upload.too-large");

        verify(uploads, never()).queueOnto(any(), any(), any());
    }

    // ---------- lo screenshot ----------

    private record Chat(ChatController controller, ChatService chat, PhotoIntake intake, ActivityService activities) { }

    private static Chat chat() {
        ChatService chat = mock(ChatService.class);
        ChatHistoryService history = mock(ChatHistoryService.class);
        when(history.mostRecentConversationId(ATHLETE)).thenReturn(Optional.empty());
        PhotoIntake intake = mock(PhotoIntake.class);
        ActivityService activities = mock(ActivityService.class);
        MessageSource messages = mock(MessageSource.class);
        when(messages.getMessage(eq("chat.photo.onto"), any(), any())).thenReturn("Ecco i dati del mio orologio");
        ChatController controller = new ChatController(chat, history, signedIn(), messages,
                mock(CoachActionTurns.class), mock(PhotoUploadLimit.class), intake,
                mock(DashboardCommentService.class), new RateLimiter(), 300, activities, new PhotoBatches());
        return new Chat(controller, chat, intake, activities);
    }

    @Test
    @DisplayName("lo screenshot va in chat legato all'allenamento scelto, e la pagina arriva sulla risposta")
    void theScreenshotGoesToTheChatOntoTheWorkout() {
        UUID id = UUID.randomUUID();
        Chat chat = chat();
        when(chat.activities().sportOf(id, ATHLETE)).thenReturn("TRAIL");
        when(chat.intake().from(any(), any())).thenReturn(new PhotoIntake.Taken(
                List.of(new UploadedImage("image/jpeg", new byte[] {1, 2, 3})), null));
        when(chat.chat().ask(any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(ChatReply.answered(UUID.randomUUID()));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("HX-Request", "true");
        // Quello che il DispatcherServlet mette su ogni richiesta: il flash in uscita e chi lo salva.
        request.setAttribute(org.springframework.web.servlet.DispatcherServlet.OUTPUT_FLASH_MAP_ATTRIBUTE,
                new org.springframework.web.servlet.FlashMap());
        request.setAttribute(org.springframework.web.servlet.DispatcherServlet.FLASH_MAP_MANAGER_ATTRIBUTE,
                new org.springframework.web.servlet.support.SessionFlashMapManager());
        MockHttpServletResponse response = new MockHttpServletResponse();

        String view = chat.controller().screenshotOnto(id, List.of(new MockMultipartFile("photo", new byte[] {1})),
                null, null, null, new RedirectAttributesModelMap(), request, response);

        assertThat(view).as("a HTMX non si risponde con un redirect:").isNull();
        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getHeader("HX-Redirect")).isEqualTo("/chat#chat-ultimo");
        verify(chat.chat()).ask(eq(ATHLETE), any(), eq("Ecco i dati del mio orologio"), any(), any(),
                eq(false), eq(id));
    }

    @Test
    @DisplayName("senza foto non si chiede niente, e un allenamento non suo non arriva al modello")
    void theScreenshotIsRefusedWhereItMustBe() {
        UUID id = UUID.randomUUID();
        Chat chat = chat();
        when(chat.activities().sportOf(id, ATHLETE)).thenReturn("TRAIL");
        when(chat.intake().from(any(), any())).thenReturn(new PhotoIntake.Taken(List.of(), null));
        var redirect = new RedirectAttributesModelMap();

        String view = chat.controller().screenshotOnto(id, List.of(), null, null, null, redirect, new MockHttpServletRequest(),
                new MockHttpServletResponse());

        assertThat(view).isEqualTo("redirect:/chat#chat-errore");
        assertThat(flash(redirect)).containsEntry("errorKey", "photo.error.missing");

        UUID strangers = UUID.randomUUID();
        when(chat.activities().sportOf(strangers, ATHLETE)).thenThrow(new NotFoundException("no"));
        assertThatThrownBy(() -> chat.controller().screenshotOnto(strangers, List.of(), null, null, null, new RedirectAttributesModelMap(),
                new MockHttpServletRequest(), new MockHttpServletResponse())).isInstanceOf(NotFoundException.class);

        verify(chat.chat(), never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    /**
     * Dalla pagina dell'allenamento il .FIT torna li' (24/10, Luca: «Anche nella pagina dell'allenamento»), sull'ancora del
     * comando: {@code attivita} la pagina dell'attivita', {@code seduta} quella della seduta di palestra dietro alla riga, e
     * la pagina della riga se la seduta non c'e' piu'. Senza {@code from}, o con un valore che non conosce, la home: un
     * valore noto e non un indirizzo.
     */
    @Test
    @DisplayName("il .FIT torna alla pagina da cui e' partito: la home, l'attivita' o la seduta")
    void theFileGoesBackWhereItCameFrom() {
        UUID id = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        UploadService uploads = mock(UploadService.class);
        when(uploads.queueOnto(eq(ATHLETE), any(), eq(id))).thenReturn(UploadResult.queued("corsa.fit"));
        ActivityService withSession = mock(ActivityService.class);
        when(withSession.sessionBehind(ATHLETE, id)).thenReturn(java.util.Optional.of(session));
        ActivityService withoutSession = mock(ActivityService.class);
        when(withoutSession.sessionBehind(ATHLETE, id)).thenReturn(java.util.Optional.empty());
        MultipartFile file = new MockMultipartFile("file", "corsa.fit", "application/octet-stream", new byte[] {1});

        assertThat(importer(uploads, withoutSession, true).uploadOnto(id, file, "attivita",
                new RedirectAttributesModelMap())).isEqualTo("redirect:/activities/" + id + "#dati");
        assertThat(importer(uploads, withSession, true).uploadOnto(id, file, "seduta", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/sessions/" + session + "#dati");
        assertThat(importer(uploads, withoutSession, true).uploadOnto(id, file, "seduta",
                new RedirectAttributesModelMap())).isEqualTo("redirect:/activities/" + id + "#dati");
        assertThat(importer(uploads, withoutSession, true).uploadOnto(id, file, "https://altrove.example",
                new RedirectAttributesModelMap())).isEqualTo("redirect:/dashboard#last-session");
    }
}
