package app.myono.view;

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
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.controller.ChatController;
import app.myono.controller.DailyCheckInController;
import app.myono.controller.MemoryController;
import app.myono.controller.PhotoIntake;
import app.myono.controller.PhotoUploadLimit;
import app.myono.dto.ChatReply;
import app.myono.service.ChatHistoryService;
import app.myono.service.ChatService;
import app.myono.service.CoachActionTurns;
import app.myono.service.DailyCheckInService;
import app.myono.service.DashboardCommentService;
import app.myono.service.MemoryService;
import app.myono.service.VoiceChat;
import app.myono.util.RateLimiter;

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
        public final MockMvc mvc;
        private final ChatController controller;

        public Chat() {
            this(300);
        }

        public Chat(long messagesPerDay) {
            this(messagesPerDay, mock(DashboardCommentService.class), null);
        }

        /** Con i consigli dei riquadri e l'orologio dell'atleta: la domanda di un riquadro arriva in chat da loro. */
        public Chat(DashboardCommentService comments, app.myono.service.AthleteClock clock) {
            this(300, comments, clock);
        }

        private Chat(long messagesPerDay, DashboardCommentService comments, app.myono.service.AthleteClock clock) {
            when(chat.canSendPhotos()).thenReturn(true);
            when(intake.from(any(), any())).thenReturn(new PhotoIntake.Taken(List.of(), null));
            when(history.messagesOf(any(), any(), anyInt())).thenReturn(List.of());
            when(actionTurns.current(any(), any())).thenReturn(Optional.empty());
            controller = clock == null
                    ? new ChatController(chat, history, BodyPages.signedIn(), messages(),
                            actionTurns, photoLimit, intake, comments,
                            new RateLimiter(), messagesPerDay, mock(app.myono.service.ActivityService.class),
                            new app.myono.controller.PhotoBatches())
                    : new ChatController(chat, history, BodyPages.signedIn(), messages(),
                            actionTurns, photoLimit, intake, comments,
                            new RateLimiter(), messagesPerDay, mock(app.myono.service.ActivityService.class),
                            new app.myono.controller.PhotoBatches(), mock(app.myono.service.CoachNudges.class),
                            mock(app.myono.service.CoachUnread.class), clock);
            mvc = MockMvcBuilders.standaloneSetup(controller).build();
        }

        /** La chat vocale come la vuole la prova (25/11): di suo è chiusa per tutti, come per ogni controller fatto a mano. */
        public Chat voice(VoiceChat voiceChat) {
            controller.setVoiceChat(voiceChat);
            return this;
        }

        /** Il servizio risponde così a ogni domanda. */
        public Chat answering(ChatReply reply) {
            when(chat.ask(any(), any(), any(), any(), any(), anyBoolean(), any())).thenReturn(reply);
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

        /** Un modulo qualunque della chat, senza script: {@code /chat/pain} dalla home (lotto 3, 06/10). */
        public BodyPages.Answer post(String path, String... fields) {
            AbstractMockHttpServletRequestBuilder<?> post = MockMvcRequestBuilders.post(path);
            for (int i = 0; i + 1 < fields.length; i += 2) {
                post.param(fields[i], fields[i + 1]);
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
            AbstractMockHttpServletRequestBuilder<?> get = MockMvcRequestBuilders.get(path);
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            return BodyPages.perform(mvc, get);
        }
    }

    /** {@code /memory}: il controller vero, le note e la lettura delle foto finte. */
    public static final class Memory {
        public final MemoryService memory = mock(MemoryService.class);
        public final MockMvc mvc;

        public Memory() {
            when(memory.listAll(ATHLETE)).thenReturn(List.of());
            mvc = MockMvcBuilders.standaloneSetup(new MemoryController(memory, BodyPages.signedIn())).build();
        }

        public BodyPages.Answer post(String path, boolean htmx, String... fields) {
            AbstractMockHttpServletRequestBuilder<?> post = MockMvcRequestBuilders.post(path);
            for (int i = 0; i + 1 < fields.length; i += 2) {
                post = post.param(fields[i], fields[i + 1]);
            }
            if (htmx) {
                post = post.header("HX-Request", "true");
            }
            return BodyPages.perform(mvc, post);
        }

        public BodyPages.Answer get(Map<String, Object> flash, String... params) {
            AbstractMockHttpServletRequestBuilder<?> get = MockMvcRequestBuilders.get("/memory");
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
                    new RateLimiter(), 12, org.mockito.Mockito.mock(app.myono.service.DashboardService.class))).build();
        }

        public BodyPages.Answer post(String path, String... fields) {
            AbstractMockHttpServletRequestBuilder<?> post = MockMvcRequestBuilders.post(path);
            for (int i = 0; i + 1 < fields.length; i += 2) {
                post = post.param(fields[i], fields[i + 1]);
            }
            return BodyPages.perform(mvc, post);
        }

        public BodyPages.Answer get(Map<String, Object> flash, String... params) {
            AbstractMockHttpServletRequestBuilder<?> get = MockMvcRequestBuilders.get("/check-up");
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
