package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.ChatReply;
import app.hybrx.dto.UploadedImage;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.ActivityService;
import app.hybrx.service.ChatHistoryService;
import app.hybrx.service.ChatService;
import app.hybrx.service.CoachActionTurns;
import app.hybrx.service.DashboardCommentService;
import app.hybrx.service.PhotoReadingService;
import app.hybrx.util.RateLimiter;

/**
 * Dieci screenshot dal «+» di un allenamento, una foto per richiesta (14/10).
 *
 * <p>Luca: <i>«Ho caricato 10 screen e rimane fisso al 28%»</i>. In una richiesta sola erano sette megabyte da far
 * passare interi; ora ogni foto parte da sola, il server le tiene ({@link PhotoBatches}) e le legge tutte insieme
 * all'ultima, come prima.
 */
class TenScreenshotsArriveOneByOneTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID WORKOUT = UUID.randomUUID();

    private record Rig(ChatController controller, ChatService chat, PhotoUploadLimit limit) { }

    private static Rig rig(PhotoBatches batches) {
        ChatService chat = mock(ChatService.class);
        when(chat.ask(any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(ChatReply.answered(UUID.randomUUID()));
        ChatHistoryService history = mock(ChatHistoryService.class);
        when(history.mostRecentConversationId(ATHLETE)).thenReturn(Optional.empty());
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        ActivityService activities = mock(ActivityService.class);
        when(activities.sportOf(WORKOUT, ATHLETE)).thenReturn("RUN");
        MessageSource messages = mock(MessageSource.class);
        when(messages.getMessage(eq("chat.photo.onto"), any(), any())).thenReturn("Ecco i dati del mio orologio");
        PhotoUploadLimit limit = mock(PhotoUploadLimit.class);
        // Il vero lettore delle foto: ognuna si rimpicciolisce e si ricontrolla, come prima.
        ChatController controller = new ChatController(chat, history, current, messages, mock(PhotoReadingService.class),
                mock(CoachActionTurns.class), limit, new PhotoIntake(), mock(DashboardCommentService.class),
                new RateLimiter(), 300, activities, batches);
        return new Rig(controller, chat, limit);
    }

    private static MultipartFile png(int n) throws Exception {
        // Larghe 40 piu' il loro numero: la larghezza dice quale foto e', anche dopo il rimpicciolimento.
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(40 + n, 80,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", out);
        return new MockMultipartFile("photo", "s" + n + ".png", "image/png", out.toByteArray());
    }

    private static MockHttpServletRequest htmx() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("HX-Request", "true");
        request.setAttribute(org.springframework.web.servlet.DispatcherServlet.OUTPUT_FLASH_MAP_ATTRIBUTE,
                new org.springframework.web.servlet.FlashMap());
        request.setAttribute(org.springframework.web.servlet.DispatcherServlet.FLASH_MAP_MANAGER_ATTRIBUTE,
                new org.springframework.web.servlet.support.SessionFlashMapManager());
        return request;
    }

    @Test
    @DisplayName("le foto prima dell'ultima si tengono senza chiedere niente; l'ultima chiede con tutte, in ordine")
    @SuppressWarnings("unchecked")
    void theLastPhotoAsksWithAllOfThem() throws Exception {
        Rig rig = rig(new PhotoBatches());
        when(rig.limit().blocks(any(), any())).thenReturn(false);
        String batch = UUID.randomUUID().toString();

        for (int part = 1; part <= 2; part++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            String view = rig.controller().screenshotOnto(WORKOUT, List.of(png(part)), batch, part, 3,
                    new RedirectAttributesModelMap(), htmx(), response);
            assertThat(view).isNull();
            assertThat(response.getStatus()).isEqualTo(204);
            assertThat(response.getHeader("HX-Redirect")).as("la foto %s non e' l'ultima", part).isNull();
        }
        verify(rig.chat(), never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any());

        MockHttpServletResponse last = new MockHttpServletResponse();
        rig.controller().screenshotOnto(WORKOUT, List.of(png(3)), batch, 3, 3, new RedirectAttributesModelMap(),
                htmx(), last);

        assertThat(last.getHeader("HX-Redirect")).isEqualTo("/chat#chat-ultimo");
        ArgumentCaptor<List<UploadedImage>> images = ArgumentCaptor.forClass(List.class);
        verify(rig.chat()).ask(eq(ATHLETE), any(), eq("Ecco i dati del mio orologio"), images.capture(), any(),
                eq(false), eq(WORKOUT));
        assertThat(images.getValue()).hasSize(3);
        assertThat(images.getValue().stream().map(TenScreenshotsArriveOneByOneTest::width))
                .as("in ordine").containsExactly(41, 42, 43);
        verify(rig.limit(), times(1)).blocks(any(), any());
    }

    @Test
    @DisplayName("una raccolta a cui manca una foto non si legge, e lo dice")
    void aBatchWithAHoleIsNotRead() throws Exception {
        Rig rig = rig(new PhotoBatches());
        String batch = UUID.randomUUID().toString();
        rig.controller().screenshotOnto(WORKOUT, List.of(png(1)), batch, 1, 3, new RedirectAttributesModelMap(),
                htmx(), new MockHttpServletResponse());

        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        MockHttpServletResponse last = new MockHttpServletResponse();
        rig.controller().screenshotOnto(WORKOUT, List.of(png(3)), batch, 3, 3, redirect, htmx(), last);

        assertThat(last.getHeader("HX-Redirect")).isEqualTo("/chat#chat-errore");
        verify(rig.chat(), never()).ask(any(), any(), any(), any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("quello che il modulo dice si ricontrolla: oltre dieci, due foto in una parte, un nome che non e' un nome")
    void whatTheFormSaysIsChecked() throws Exception {
        Rig rig = rig(new PhotoBatches());
        String batch = UUID.randomUUID().toString();
        int over = PhotoReadingService.MAX_WORKOUT_PHOTOS + 1;
        for (Object[] wrong : new Object[][] {
                {batch, 1, over, List.of(png(1))},
                {batch, 4, 3, List.of(png(1))},
                {batch, 0, 3, List.of(png(1))},
                {batch, 1, 3, List.of(png(1), png(2))},
                {"non-un-nome", 1, 3, List.of(png(1))}}) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            @SuppressWarnings("unchecked")
            List<MultipartFile> photos = (List<MultipartFile>) wrong[3];
            rig.controller().screenshotOnto(WORKOUT, photos, (String) wrong[0], (Integer) wrong[1], (Integer) wrong[2],
                    new RedirectAttributesModelMap(), htmx(), response);
            assertThat(response.getHeader("HX-Redirect")).as("%s", List.of(wrong).subList(0, 3))
                    .isEqualTo("/chat#chat-errore");
        }
    }

    @Test
    @DisplayName("una raccolta lasciata a meta' se ne va da sola, e una nuova sostituisce la vecchia")
    void aBatchLeftHalfwayGoes() {
        AtomicLong nanos = new AtomicLong();
        PhotoBatches batches = new PhotoBatches(nanos::get);
        UUID first = UUID.randomUUID();
        UploadedImage photo = new UploadedImage("image/jpeg", new byte[] {1});
        batches.keep(ATHLETE, first, WORKOUT, 1, 2, photo);
        nanos.addAndGet(PhotoBatches.KEEP.plus(Duration.ofSeconds(1)).toNanos());
        assertThat(batches.complete(ATHLETE, first, WORKOUT, 2, photo)).as("scaduta").isNull();

        UUID second = UUID.randomUUID();
        batches.keep(ATHLETE, first, WORKOUT, 1, 2, photo);
        batches.keep(ATHLETE, second, WORKOUT, 1, 2, photo);
        assertThat(batches.complete(ATHLETE, first, WORKOUT, 2, photo)).as("sostituita").isNull();
        batches.keep(ATHLETE, second, WORKOUT, 1, 2, photo);
        assertThat(batches.complete(ATHLETE, second, UUID.randomUUID(), 2, photo)).as("un altro allenamento").isNull();
        batches.keep(ATHLETE, second, WORKOUT, 1, 2, photo);
        assertThat(batches.complete(ATHLETE, second, WORKOUT, 2, photo)).hasSize(2);
        assertThat(batches.complete(ATHLETE, second, WORKOUT, 2, photo)).as("e se ne va con l'ultima").isNull();
    }

    @Test
    @DisplayName("il modulo dei dati di un allenamento manda le foto una alla volta, con le sue due frasi")
    void theFormIsMarked() throws Exception {
        String sheet = Files.readString(Path.of("src/main/resources/templates/fragments/last-session.html"));
        int form = sheet.indexOf("'/chat/onto/'");
        String tag = sheet.substring(sheet.lastIndexOf("<form", form), sheet.indexOf('>', sheet.indexOf("th:attr", form)));
        assertThat(tag).contains("data-photo-one-by-one").contains("data-photo-sending-many=#{photo.sending.many}")
                .contains("data-photo-lost-many=#{photo.lost.many}");
        String script = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        assertThat(script).contains("hasAttribute('data-photo-one-by-one')").contains("dati.append('part'")
                .contains("dati.append('of'").contains("dati.append('batch'");
    }

    /**
     * Luca, 17/10: «Non ha caricato i dati», e nei log due ultime foto chiuse dal telefono a trenta secondi (499) mentre
     * il coach leggeva da quaranta. Il tempo per dire che una foto si e' fermata vale finche' la foto parte: arrivata,
     * si spegne. Provato col dito del browser su un server vero che legge la foto e tiene la risposta (rotto prima: la
     * stessa foto partita due volte; giusto dopo: una); qui la guardia sul pezzo che lo fa.
     */
    @Test
    @DisplayName("arrivata la foto, l'attesa della risposta non la fa abbandonare e rimandare")
    void theWaitForTheCoachIsNotAStall() throws Exception {
        String script = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        String sending = script.substring(script.indexOf("function unaAllaVolta"), script.indexOf("function portaUnaFoto"));
        int load = sending.indexOf("xhr.upload.addEventListener('load'");
        assertThat(load).as("l'invio di una foto ascolta quando e' arrivata").isPositive();
        assertThat(sending.substring(load, sending.indexOf("});", load))).contains("clearTimeout(ferma)");
    }

    private static int width(UploadedImage image) {
        try {
            return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(image.content())).getWidth();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
