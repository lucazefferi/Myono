package app.myono.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import app.myono.event.ActivityImportedEvent;
import app.myono.event.ActivityChangedEvent;
import app.myono.event.ActivityLapsWritten;
import app.myono.model.DashboardBox;

/**
 * Tells the dashboard's advice that the thing it is about has changed.
 *
 * <p>A workout landing is the event that matters most: the athlete finishes a run, opens the
 * application, and the coach should be talking about that run rather than about the one before it.
 * Everything else on the page already updates itself from the database; only the advice is written
 * text that has to be told.
 *
 * <p>It marks rather than rewrites. The completion is spent by the page, on the next visit — same
 * result for anybody who looks, nothing at all for a workout that is synced while its owner is
 * asleep. See {@link DashboardCommentService}.
 *
 * <p>Its own class rather than another method on the import services, so that "which boxes does a
 * workout invalidate" is written down in one place instead of being a line somebody has to
 * remember to copy into the next importer.
 */
@Component
public class BoxAdviceFreshness {

    private static final Logger log = LoggerFactory.getLogger(BoxAdviceFreshness.class);

    /**
     * What a new workout makes out of date: everything the page writes on its own.
     *
     * <p>It used to be the last session and the schedules only. The load tiles and the volume chart
     * were left out deliberately, on the reasoning that a seven-day average and an eight-week shape
     * barely move for one run, so rewriting them per workout would spend two completions to say the
     * same sentence.
     *
     * <p>That reasoning was wrong about this application, in two ways.
     *
     * <p>It is wrong about the arithmetic. The load tile is not an average of eight weeks, it is
     * this week against the usual one, and a week at 162% is one session away from 190% — the
     * figure moves more per workout than almost anything else on the page. The volume chart's last
     * bar is the current week, and the workout that just landed is in it.
     *
     * <p>And it is wrong about what the advice is now made of. Every box is given the same seven
     * days of real training before its own figures, so that the sections stop contradicting each
     * other. That shared block changes the moment a workout lands, which means <em>every</em> box's
     * advice was written against a picture that no longer holds — including the two that were
     * refreshing on a daily and weekly clock and would have carried a stale week for hours.
     *
     * <p>So a workout invalidates all of them (four until 30/11, when the gym schedules' comment went). It is advice about a moment; when the moment changes,
     * so does the advice.
     *
     * <p>The eating card is not here, and it is a choice rather than an oversight. It would honour
     * the flag now — it writes on its own since the morning advice landed — and that is exactly why
     * it is left out: a workout would spend a completion rewriting the day's eating advice without
     * anybody asking for it, several times over on a day with two sessions. The athlete has a button
     * for that, one tap away, and pressing it after training is a decision rather than a bill.
     */
    private static final DashboardBox[] INVALIDATED_BY_A_WORKOUT = {
        DashboardBox.LOAD, DashboardBox.VOLUME, DashboardBox.LAST_SESSION
    };

    /** What a rebuilt workout marks: not the advice at the top, which the workout's arrival already rewrote (01/12). */
    private static final DashboardBox[] REBUILT_WORKOUT = {DashboardBox.VOLUME, DashboardBox.LAST_SESSION};

    private final DashboardCommentService advice;

    public BoxAdviceFreshness(DashboardCommentService advice) {
        this.advice = advice;
    }

    @EventListener
    public void onActivityImported(ActivityImportedEvent event) {
        advice.markStale(event.userId(), INVALIDATED_BY_A_WORKOUT);
        log.debug("Box advice marked stale for user {} after activity {}",
                event.userId(), event.activityId());
    }

    /**
     * I giri arrivati su un allenamento che c'era già - da uno screenshot, o dal telefono dopo - cambiano quello che il
     * riquadro dell'ultima sessione legge, e nient'altro: gli altri riquadri non leggono i giri (22/11). Fino ad allora
     * l'evento lo ascoltava solo {@link WatchLaps}, e il commento che diceva «posso leggere solo distanza e passo,
     * carica gli screenshot» restava lì anche dopo gli screenshot: id, inizio e durata, che l'impronta guarda, non si
     * muovono.
     */
    @EventListener
    public void onLapsWritten(ActivityLapsWritten event) {
        advice.markStale(event.userId(), DashboardBox.LAST_SESSION);
        log.debug("Last-session advice marked stale for user {} after laps on activity {}",
                event.userId(), event.activityId());
    }

    /**
     * A rebuilt workout changes the same figures, but must not fulfil a planned session again. Not the advice at the top
     * since 01/12 (Luca: «Se entra un allenamento si aggiorna una volta sola automaticamente»): the same session arrives in
     * pieces - the phone, then the watch merged into it - and each piece rewrote it. It was rewritten when the workout
     * arrived ({@link #onActivityImported}); what the watch adds it reads at 13 or 20 ({@code DashboardCommentService.loadDue}).
     */
    @EventListener
    public void onActivityChanged(ActivityChangedEvent event) {
        advice.markStale(event.userId(), REBUILT_WORKOUT);
        log.debug("Box advice marked stale for user {} after activity {} was rebuilt",
                event.userId(), event.activityId());
    }
}
