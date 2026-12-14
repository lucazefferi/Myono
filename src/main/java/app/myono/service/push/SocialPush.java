package app.myono.service.push;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.MessageSource;
import org.springframework.context.NoSuchMessageException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import app.myono.event.FlameGiven;
import app.myono.event.FollowStarted;
import app.myono.model.PushPlatform;
import app.myono.repository.NoticeRepository;
import app.myono.repository.NoticeRepository.PushLine;
import app.myono.repository.PushDeviceRepository;
import app.myono.util.RateLimiter;

/**
 * The notifications of a flame and of a new follower (14/12, Luca: «Notifica push falle ora»). After the commit, on the
 * push executor, like {@link CoachPush}. The words are read again from the database, and only while the flame or the follow
 * is still there: a flame taken back in the meantime sends nothing. At most {@link #PER_PAIR_A_DAY} a day for each giver or follower, so a
 * finger tapping a flame on and off does not ring the phone, and {@link #PER_HOUR} for each athlete.
 */
@Component
public class SocialPush {

    private static final Logger log = LoggerFactory.getLogger(SocialPush.class);

    /** Notifications of flames and followers an athlete receives in an hour, at most. */
    public static final long PER_HOUR = 30;

    /** Notifications from the same person in a day, at most: a flame taken back and given again does not ring twice. */
    public static final long PER_PAIR_A_DAY = 1;

    /** Closes a flame's notification on the phone (14/12, Luca: «Metti 🔥 alla fine delle notifiche sui flame»); not the «Notifiche» row, which has its flame. */
    static final String FLAME_MARK = " \uD83D\uDD25";

    private final PushDeviceRepository devices;
    private final NoticeRepository notices;
    private final MessageSource messages;
    private final ApnsSender apns;
    private final FcmSender fcm;
    private final RateLimiter limits;
    private final Executor executor;

    public SocialPush(PushDeviceRepository devices, NoticeRepository notices, MessageSource messages, ApnsSender apns,
            FcmSender fcm, RateLimiter limits, @Qualifier("pushExecutor") Executor executor) {
        this.devices = devices;
        this.notices = notices;
        this.messages = messages;
        this.apns = apns;
        this.fcm = fcm;
        this.limits = limits;
        this.executor = executor;
    }

    /** A flame was given: the owner is told, in the background. */
    @TransactionalEventListener(fallbackExecution = true)
    public void on(FlameGiven given) {
        later(() -> deliverFlame(given));
    }

    /** Somebody followed: the athlete is told, in the background. */
    @TransactionalEventListener(fallbackExecution = true)
    public void on(FollowStarted started) {
        later(() -> deliverFollow(started));
    }

    private void later(Runnable work) {
        if (!apns.enabled() && !fcm.enabled()) {
            return;
        }
        try {
            executor.execute(work);
        } catch (RejectedExecutionException full) {
            log.warn("Push dropped: the queue is full");
        }
    }

    void deliverFlame(FlameGiven given) {
        try {
            if (!limits.tryConsumeFor(given.ownerId(), "flame-push:" + given.giverId(), PER_PAIR_A_DAY, Duration.ofDays(1))) {
                return;
            }
            notices.flameLine(given.ownerId(), given.giverId(), given.activityId()).ifPresent(line -> {
                Locale locale = localeOf(line);
                String body = messages.getMessage("notices.flame", new Object[] {line.name(), sportWord(line, messages, locale)},
                        locale) + FLAME_MARK;
                send(given.ownerId(), body, "flame-" + given.activityId(), PushTap.flame(given.activityId()));
            });
        } catch (RuntimeException failed) {
            log.warn("Push failed: {}", failed.getClass().getSimpleName());
        }
    }

    void deliverFollow(FollowStarted started) {
        try {
            if (!limits.tryConsumeFor(started.followedId(), "follow-push:" + started.followerId(), PER_PAIR_A_DAY, Duration.ofDays(1))) {
                return;
            }
            notices.followLine(started.followedId(), started.followerId()).ifPresent(line -> {
                String body = messages.getMessage("notices.follow", new Object[] {line.name()}, localeOf(line));
                send(started.followedId(), body, "follow-" + started.followerId(), PushTap.FOLLOW);
            });
        } catch (RuntimeException failed) {
            log.warn("Push failed: {}", failed.getClass().getSimpleName());
        }
    }

    private void send(UUID athlete, String body, String id, PushTap tap) {
        List<PushDeviceRepository.Device> phones = devices.devicesOf(athlete);
        if (phones.isEmpty() || body.isBlank()) {
            return;
        }
        if (!limits.tryConsumeFor(athlete, "social-push", PER_HOUR, Duration.ofHours(1))) {
            log.info("Push held back: hourly cap reached");
            return;
        }
        for (PushDeviceRepository.Device phone : phones) {
            PushOutcome outcome = phone.platform() == PushPlatform.APNS
                    ? apns.send(phone.token(), PushText.TITLE, body, id, tap)
                    : fcm.send(phone.token(), PushText.TITLE, body, id, tap);
            if (outcome == PushOutcome.GONE) {
                devices.forgetToken(phone.token());
            }
            log.info("Push social platform={} outcome={} device={}", phone.platform(), outcome,
                    CoachPush.fingerprint(phone.token()));
        }
    }

    private static Locale localeOf(PushLine line) {
        return "it".equals(line.language()) ? Locale.ITALIAN : Locale.ENGLISH;
    }

    /** The discipline as the sentence says it («corsa», «palestra»), or a workout when the sport has no words of its own. */
    static String sportWord(PushLine line, MessageSource messages, Locale locale) {
        String suffix = line.sport() == null ? "other" : line.sport().toLowerCase(Locale.ROOT);
        try {
            return messages.getMessage("notices.sport." + suffix, null, locale);
        } catch (NoSuchMessageException none) {
            return messages.getMessage("notices.sport.other", null, locale);
        }
    }
}
