package app.myono.service.push;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import app.myono.event.CoachWrote;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.PushDeviceRepository;
import app.myono.service.CoachReplyRenderer;
import app.myono.util.RateLimiter;

/**
 * La notifica di un messaggio del coach (27/11; Davide e Luca: notifiche in tempo reale per i messaggi in chat del coach,
 * risposte comprese, con il testo e «Myono» come titolo). A salvataggio finito ({@link CoachWrote}, dopo il commit: un
 * messaggio annullato con la transazione non avvisa nessuno), su un esecutore suo ({@code pushExecutor}): l'atleta non
 * aspetta Apple o Google, e un loro errore non diventa mai l'errore della richiesta che ha salvato il messaggio.
 *
 * <p>Il server manda sempre, anche quando l'atleta sta guardando la chat: se lo sta facendo lo sa solo il telefono, che
 * la tace (il plugin, con la chat sullo schermo). Una riga nel registro per invio, con l'esito e l'impronta del telefono,
 * mai il codice né il testo.
 */
@Component
public class CoachPush {

    private static final Logger log = LoggerFactory.getLogger(CoachPush.class);

    /** Notifiche per atleta in un'ora, al più: un difetto che scrive messaggi in fila non suona il telefono cento volte. */
    public static final long PER_HOUR = 30;

    private final PushDeviceRepository devices;
    private final ChatMessageRepository messages;
    private final CoachReplyRenderer renderer;
    private final ApnsSender apns;
    private final FcmSender fcm;
    private final RateLimiter limits;
    private final Executor executor;

    public CoachPush(PushDeviceRepository devices, ChatMessageRepository messages, CoachReplyRenderer renderer,
            ApnsSender apns, FcmSender fcm, RateLimiter limits, @Qualifier("pushExecutor") Executor executor) {
        this.devices = devices;
        this.messages = messages;
        this.renderer = renderer;
        this.apns = apns;
        this.fcm = fcm;
        this.limits = limits;
        this.executor = executor;
    }

    /** Il coach ha scritto: a salvataggio finito, la notifica parte in sottofondo. Senza chiavi non si fa niente. */
    @TransactionalEventListener(fallbackExecution = true)
    public void on(CoachWrote wrote) {
        if (!apns.enabled() && !fcm.enabled()) {
            return;
        }
        try {
            executor.execute(() -> deliver(wrote));
        } catch (RejectedExecutionException full) {
            log.warn("Push dropped: the queue is full");
        }
    }

    /**
     * Le piattaforme a cui si può mandare adesso: quelle con le chiavi, e nessuna con le notifiche spente (08/12,
     * {@code CoachNudgeRound}: senza chiavi un messaggio scritto con l'app chiusa non diventa una notifica, e non si scrive).
     */
    public java.util.Set<app.myono.model.PushPlatform> platformsOn() {
        java.util.Set<app.myono.model.PushPlatform> on = java.util.EnumSet.noneOf(app.myono.model.PushPlatform.class);
        if (apns.enabled()) {
            on.add(app.myono.model.PushPlatform.APNS);
        }
        if (fcm.enabled()) {
            on.add(app.myono.model.PushPlatform.FCM);
        }
        return on;
    }

    /** I telefoni dell'atleta (nessuno con l'interruttore spento), il tetto, il testo, e un invio per telefono. */
    void deliver(CoachWrote wrote) {
        try {
            List<PushDeviceRepository.Device> phones = devices.devicesOf(wrote.userId());
            if (phones.isEmpty()) {
                return;
            }
            String body = messages.findByIdAndUserId(wrote.messageId(), wrote.userId())
                    .map(message -> PushText.of(renderer.toSafeHtml(message.getContent())))
                    .orElse("");
            if (body.isBlank()) {
                return;
            }
            if (!limits.tryConsumeFor(wrote.userId(), "coach-push", PER_HOUR, Duration.ofHours(1))) {
                log.info("Push held back: hourly cap reached");
                return;
            }
            String id = wrote.messageId().toString();
            for (PushDeviceRepository.Device phone : phones) {
                PushOutcome outcome = phone.platform() == app.myono.model.PushPlatform.APNS
                        ? apns.send(phone.token(), PushText.TITLE, body, id)
                        : fcm.send(phone.token(), PushText.TITLE, body, id);
                if (outcome == PushOutcome.GONE) {
                    devices.forgetToken(phone.token());
                }
                log.info("Push platform={} outcome={} device={}", phone.platform(), outcome, fingerprint(phone.token()));
            }
        } catch (RuntimeException failed) {
            log.warn("Push failed: {}", failed.getClass().getSimpleName());
        }
    }

    /** Le prime otto cifre dell'impronta del codice: abbastanza per seguire un telefono nel registro, niente per usarlo. */
    static String fingerprint(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 8);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            return "?";
        }
    }
}
