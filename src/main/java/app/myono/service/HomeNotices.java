package app.myono.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.ui.Model;

import app.myono.repository.CoachNudgeRepository;

/**
 * The notices of the Home that ask for something open over it until each is settled (23/12, Luca: «che siano fastidiosi
 * finché non vengono risolti così siamo certi che utente li legga, mettici una X per chiuderlo ma se non soddisfatto il
 * giorno dopo torna»). Before, they were cards under «Oggi», and a notice left unread stayed unread.
 *
 * <p>The X closes them for the athlete's day of the notices, which begins at 04:00 ({@link AthleteClock#noticeDayOf}): one mark per athlete and day among the «seen» of {@code coach_nudges}, which
 * leave with the account and with the cleaning of the old marks. The next day nothing is marked, and they open again.
 */
@Service
public class HomeNotices {

    private final CoachNudgeRepository marks;

    public HomeNotices(CoachNudgeRepository marks) {
        this.marks = marks;
    }

    /**
     * Whether the Home the model describes asks for something: a pain to tell, a notice of the setup, the plan to set, the
     * warning on today's card, the week to set, a session not done, the news of the reports, a changed agreement. Read
     * from the model, like the pile of the notices: each was decided above, and is not asked twice.
     */
    public static boolean asks(Model model) {
        return model.getAttribute("painAsk") != null
                || model.getAttribute("gymNoticeToday") != null
                || model.getAttribute("skipAsk") != null
                || Boolean.TRUE.equals(model.getAttribute("planNudge"))
                || Boolean.TRUE.equals(model.getAttribute("reportNotice"))
                || some(model.getAttribute("setupBanners"))
                || some(model.getAttribute("agreementChanges"))
                || (model.getAttribute("weekToSet") != null
                        && model.getAttribute("weekToSetPlan") instanceof AdaptedWeekService.PlannedWeek week && week.any());
    }

    private static boolean some(Object list) {
        return list instanceof Collection<?> items && !items.isEmpty();
    }

    /** Whether the athlete closed the notices today, with the X. */
    public boolean closedToday(UUID userId, LocalDate today) {
        return marks.taken(userId, CoachNudges.Kind.CHANGES_SEEN.name(), subject(today));
    }

    /** The X: they stay in the page, and open over it again tomorrow if something still asks. */
    public void closeForToday(UUID userId, LocalDate today) {
        marks.claim(userId, CoachNudges.Kind.CHANGES_SEEN.name(), subject(today));
    }

    private static String subject(LocalDate today) {
        return "home-notices:" + today;
    }
}
