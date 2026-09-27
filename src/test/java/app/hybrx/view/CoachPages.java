package app.hybrx.view;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.hybrx.controller.ChatController;
import app.hybrx.controller.DailyCheckInController;
import app.hybrx.controller.MemoryController;
import app.hybrx.controller.PhotoIntake;
import app.hybrx.controller.PhotoUploadLimit;
import app.hybrx.dto.ChatReply;
import app.hybrx.dto.PhotoReading;
import app.hybrx.service.ChatHistoryService;
import app.hybrx.service.ChatService;
import app.hybrx.service.CoachActionTurns;
import app.hybrx.service.DailyCheckInService;
import app.hybrx.service.DashboardCommentService;
import app.hybrx.service.MemoryService;
import app.hybrx.service.PhotoReadingService;
import app.hybrx.util.RateLimiter;

/**
 * Le pagine del check-up e del coach rese davvero, per le prove del taglio 7 (26/09): {@code /chat},
 * {@code /memory}, {@code /check-up}.
 *
 * <p>Come {@link BodyPages}: <b>il modello lo scrive il controller vero</b>, chiamato per HTTP
 * ({@code MockMvc}), con i servizi finti che una prova può istruire; i parametri arrivano come li
 * manda il browser (con o senza {@code HX-Request}), e il flash di un redirect si rimette nel modello
 * della pagina dopo come lo mette Spring. Nessun servizio qui chiama il modello: il servizio della chat
 * è finto, e chi vuole il servizio vero lo costruisce nella sua prova.
 */
public final class CoachPages {

    public static final UUID ATHLETE = BodyPages.ATHLETE;

    private CoachPages() {
    }

    /** I messaggi veri, in italiano: la frase della foto sola la scrive il controller da qui. */
    static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return messages;
    }

    /** La pagina o il frammento che il controller ha scelto, reso con il suo modello. */
    public static String render(BodyPages.Answer answer) {
        Map<String, Object> all = new HashMap<>(answer.model());
        all.putIfAbsent("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        if (answer.view().contains("::")) {
            return TemplatePages.view(answer.view(), all);
        }
        return BodyPages.render(answer.view(), all);
    }

    /** {@code /chat}: il controller vero, il servizio della chat e lo storico finti. */
    public static final class Chat {
        public final ChatService chat = mock(ChatService.class);
        public final ChatHistoryService history = mock(ChatHistoryService.class);
        public final CoachActionTurns actionTurns = mock(CoachActionTurns.class);
        public final PhotoIntake intake = mock(PhotoIntake.class);
        public final PhotoUploadLimit photoLimit = mock(PhotoUploadLimit.class);
        public final PhotoReadingService photos = mock(PhotoReadingService.class);
        public final MockMvc mvc;

        public Chat() {
            this(300);
        }

        public Chat(long messagesPerDay) {
            when(photos.isAvailable()).thenReturn(true);
            when(intake.from(any())).thenReturn(new PhotoIntake.Taken(List.of(), null));
            when(history.recentConversations(any(), any())).thenReturn(List.of());
            when(history.messagesOf(any(), any(), anyInt())).thenReturn(List.of());
            when(actionTurns.current(any(), any())).thenReturn(Optional.empty());
            ChatController controller = new ChatController(chat, history, BodyPages.signedIn(), messages(),
                    photos, actionTurns, photoLimit, intake, mock(DashboardCommentService.class),
                    new RateLimiter(), messagesPerDay);
            mvc = MockMvcBuilders.standaloneSetup(controller).build();
        }

        /** Il servizio risponde così a ogni domanda. */
        public Chat answering(ChatReply reply) {
            when(chat.ask(any(), any(), any(), any(), any(), anyBoolean())).thenReturn(reply);
            return this;
        }

        /** Il modulo della casella, come lo manda il browser: con lo script ({@code HX-Request}) o senza. */
        public BodyPages.Answer send(boolean htmx, UUID conversationId, String... fields) {
            MockMultipartHttpServletRequestBuilder post = MockMvcRequestBuilders.multipart("/chat/messages");
            if (conversationId != null) {
                post.param("conversationId", conversationId.toString());
            }
            for (int i = 0; i + 1 < fields.length; i += 2) {
                post.param(fields[i], fields[i + 1]);
            }
            if (htmx) {
                post.header("HX-Request", "true");
            }
            return BodyPages.perform(mvc, post);
        }

        /** Lo stesso con una foto allegata. */
        public BodyPages.Answer sendWithPhoto(boolean htmx, String message) {
            MockMultipartHttpServletRequestBuilder post = MockMvcRequestBuilders.multipart("/chat/messages");
            post.file(new MockMultipartFile("photo", "IMG_2307.jpg", "image/jpeg", new byte[] {1, 2, 3}));
            if (message != null) {
                post.param("message", message);
            }
            if (htmx) {
                post.header("HX-Request", "true");
            }
            return BodyPages.perform(mvc, post);
        }

        public BodyPages.Answer get(String path, Map<String, Object> flash) {
            MockHttpServletRequestBuilder get = MockMvcRequestBuilders.get(path);
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            return BodyPages.perform(mvc, get);
        }
    }

    /** {@code /memory}: il controller vero, le note e la lettura delle foto finte. */
    public static final class Memory {
        public final MemoryService memory = mock(MemoryService.class);
        public final PhotoReadingService photos = mock(PhotoReadingService.class);
        public final PhotoIntake intake = mock(PhotoIntake.class);
        public final PhotoUploadLimit photoLimit = mock(PhotoUploadLimit.class);
        public final MockMvc mvc;

        public Memory() {
            when(photos.isAvailable()).thenReturn(true);
            when(memory.listOldestFirst(ATHLETE)).thenReturn(List.of());
            when(intake.from(any())).thenReturn(new PhotoIntake.Taken(List.of(), null));
            when(photos.read(any(), any(), any())).thenReturn(PhotoReading.unavailable("photo.read.error.unreadable"));
            mvc = MockMvcBuilders.standaloneSetup(new MemoryController(memory, BodyPages.signedIn(), photos,
                    photoLimit, intake)).build();
        }

        public BodyPages.Answer post(String path, boolean htmx, String... fields) {
            MockHttpServletRequestBuilder post = MockMvcRequestBuilders.post(path);
            for (int i = 0; i + 1 < fields.length; i += 2) {
                post = post.param(fields[i], fields[i + 1]);
            }
            if (htmx) {
                post = post.header("HX-Request", "true");
            }
            return BodyPages.perform(mvc, post);
        }

        /** «Leggi la foto», con un file e quello che era scritto nella casella. */
        public BodyPages.Answer photo(boolean htmx, String content) {
            MockMultipartHttpServletRequestBuilder post = MockMvcRequestBuilders.multipart("/memory/photo");
            post.file(new MockMultipartFile("photo", "nota.txt", "text/plain", "non una foto".getBytes()));
            if (content != null) {
                post.param("content", content);
            }
            if (htmx) {
                post.header("HX-Request", "true");
            }
            return BodyPages.perform(mvc, post);
        }

        public BodyPages.Answer get(Map<String, Object> flash, String... params) {
            MockHttpServletRequestBuilder get = MockMvcRequestBuilders.get("/memory");
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            for (int i = 0; i + 1 < params.length; i += 2) {
                get = get.param(params[i], params[i + 1]);
            }
            return BodyPages.perform(mvc, get);
        }
    }

    /** {@code /check-up}: il controller vero, il servizio finto (nessun check-up oggi, niente storico). */
    public static final class CheckUp {
        public final DailyCheckInService checkIns = mock(DailyCheckInService.class);
        public final MockMvc mvc;

        public CheckUp() {
            when(checkIns.today(ATHLETE)).thenReturn(Optional.empty());
            mvc = MockMvcBuilders.standaloneSetup(new DailyCheckInController(checkIns, BodyPages.signedIn(),
                    new RateLimiter(), 12)).build();
        }

        public BodyPages.Answer post(String path, String... fields) {
            MockHttpServletRequestBuilder post = MockMvcRequestBuilders.post(path);
            for (int i = 0; i + 1 < fields.length; i += 2) {
                post = post.param(fields[i], fields[i + 1]);
            }
            return BodyPages.perform(mvc, post);
        }

        public BodyPages.Answer get(Map<String, Object> flash, String... params) {
            MockHttpServletRequestBuilder get = MockMvcRequestBuilders.get("/check-up");
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            for (int i = 0; i + 1 < params.length; i += 2) {
                get = get.param(params[i], params[i + 1]);
            }
            return BodyPages.perform(mvc, get);
        }
    }
}
