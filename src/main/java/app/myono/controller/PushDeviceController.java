package app.myono.controller;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.config.AppOpenInterceptor;
import app.myono.model.PushPlatform;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AppOpens;
import app.myono.service.push.PushDevices;
import app.myono.util.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

/**
 * Il telefono che riceve le notifiche dei messaggi del coach, e l'interruttore (27/11).
 *
 * <p><b>Nessun indirizzo pubblico</b> (Luca: «non so se bisogna esporre degli endpoint pubblici»): Apple e Google non
 * chiamano mai Myono. Qui arriva solo la pagina dell'app, con la sessione e il gettone CSRF come ogni {@code /api}: il
 * codice che il telefono ha avuto da Apple o da Google, legato all'atleta della sessione e mai a uno scritto nel corpo.
 * Il corpo si legge con un tetto e un lettore severo, il codice ha la forma della sua piattaforma, e la piattaforma deve
 * essere quella del telefono che chiama (un iPhone registra solo Apple). Al più dieci registrazioni l'ora per atleta.
 */
@Controller
public class PushDeviceController {

    /** Il corpo, al più: un codice di Google arriva a qualche centinaio di caratteri. */
    static final int MOST_BYTES = 8 * 1024;
    static final long REGISTRATIONS_PER_HOUR = 10;

    /** Il codice di Apple è esadecimale; quello di Google lettere, cifre e pochi segni. */
    static final Pattern APNS_TOKEN = Pattern.compile("[0-9a-f]{64,200}");
    static final Pattern FCM_TOKEN = Pattern.compile("[A-Za-z0-9_:\\-]{100," + PushPlatform.TOKEN_MOST + "}");

    /** Quello che manda la pagina: la piattaforma e il codice; nient'altro passa. */
    record Registration(PushPlatform platform, String token) {
    }

    /** Il telefono che esce o spegne: il suo codice. */
    record Leaving(String token) {
    }

    private static final JsonMapper STRICT = JsonMapper.builder()
            .enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .enable(tools.jackson.databind.cfg.EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();
    static final ObjectReader REGISTRATION = STRICT.readerFor(Registration.class);
    static final ObjectReader LEAVING = STRICT.readerFor(Leaving.class);

    private final PushDevices devices;
    private final CurrentUserProvider currentUser;
    private final RateLimiter limits;

    public PushDeviceController(PushDevices devices, CurrentUserProvider currentUser, RateLimiter limits) {
        this.devices = devices;
        this.currentUser = currentUser;
        this.limits = limits;
    }

    /** Se l'interruttore è acceso: la pagina lo chiede prima di chiedere al telefono il suo permesso. */
    @org.springframework.web.bind.annotation.GetMapping("/api/notifiche")
    @ResponseBody
    public Map<String, Boolean> state() {
        return Map.of("on", devices.switchedOn(currentUser.get().id()));
    }

    /**
     * Registra il telefono dell'atleta: 204 registrato, 409 {@code OFF} con l'interruttore spento (la pagina non chiede
     * niente), 400 per un corpo o un codice sbagliati o una piattaforma che non è del telefono, 429 oltre il tetto.
     */
    @PostMapping("/api/notifiche/dispositivo")
    @ResponseBody
    public ResponseEntity<Map<String, String>> register(HttpServletRequest request) throws IOException {
        UUID userId = currentUser.get().id();
        if (!limits.tryConsumeFor(userId, "push-register", REGISTRATIONS_PER_HOUR, Duration.ofHours(1))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "3600")
                    .body(Map.of("code", "LIMIT"));
        }
        Registration sent = read(request, REGISTRATION, Registration.class);
        if (sent == null || sent.platform() == null || sent.token() == null
                || !shapeOf(sent.platform()).matcher(sent.token()).matches()
                || sent.platform() != platformOf(AppOpenInterceptor.deviceOf(request))) {
            return ResponseEntity.badRequest().body(Map.of("code", "INVALID"));
        }
        if (!devices.switchedOn(userId)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("code", "OFF"));
        }
        devices.register(userId, sent.platform(), sent.token());
        return ResponseEntity.noContent().build();
    }

    /** Toglie il telefono dell'atleta; un codice che non è suo non si tocca, e la risposta è la stessa. */
    @PostMapping("/api/notifiche/dispositivo/via")
    @ResponseBody
    public ResponseEntity<Map<String, String>> forget(HttpServletRequest request) throws IOException {
        Leaving sent = read(request, LEAVING, Leaving.class);
        if (sent == null || sent.token() == null || sent.token().length() > PushPlatform.TOKEN_MOST) {
            return ResponseEntity.badRequest().body(Map.of("code", "INVALID"));
        }
        devices.forget(currentUser.get().id(), sent.token());
        return ResponseEntity.noContent().build();
    }

    /**
     * L'interruttore «Notifiche di Myono» in «I tuoi consensi»: spento, i telefoni dell'atleta se ne vanno tutti; acceso, la
     * pagina registra di nuovo il telefono. Un valore che non è {@code true} o {@code false} è un 400.
     */
    @PostMapping("/consensi/notifiche")
    public String switchTo(@RequestParam("acceso") String on, RedirectAttributes redirect) {
        if (!"true".equals(on) && !"false".equals(on)) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        devices.switchTo(currentUser.get().id(), Boolean.parseBoolean(on));
        redirect.addFlashAttribute("pushChanged", Boolean.TRUE);
        return "redirect:/consensi#consensi-notifiche";
    }

    private static <T> T read(HttpServletRequest request, ObjectReader reader, Class<T> type) throws IOException {
        if (!LiveWorkoutController.isJson(request.getContentType())) {
            return null;
        }
        byte[] body = app.myono.util.BoundedBody.read(request, MOST_BYTES);
        if (body == null) {
            return null;
        }
        try {
            return type.cast(reader.readValue(body));
        } catch (tools.jackson.core.JacksonException unreadable) {
            return null;
        }
    }

    private static Pattern shapeOf(PushPlatform platform) {
        return platform == PushPlatform.APNS ? APNS_TOKEN : FCM_TOKEN;
    }

    /** La piattaforma del telefono che chiama: Apple per l'iPhone, Google per Android, nessuna dal browser. */
    static PushPlatform platformOf(AppOpens.Device device) {
        return switch (device) {
            case IPHONE -> PushPlatform.APNS;
            case ANDROID -> PushPlatform.FCM;
            case WEB -> null;
        };
    }
}
