package app.hybrx.controller;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.dto.DailyCheckInForm;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.DailyCheckInService;
import app.hybrx.util.RateLimiter;
import jakarta.validation.Valid;

/** HTTP boundary for the athlete's daily check-up. Identity and date never come from HTTP. */
@Controller
public class DailyCheckInController {

    private static final String INVALID_MESSAGE_KEY = "checkin.error.invalid";
    private static final String TOO_FAST_MESSAGE_KEY = "checkin.error.tooFast";

    private final DailyCheckInService checkIns;
    private final CurrentUserProvider currentUser;
    private final RateLimiter rateLimiter;
    private final long checkInsPerHour;

    /**
     * @param checkInsPerHour how many check-ups one athlete may post in an hour. The audit of
     *     September 2026 (C-1) found this controller had no limiter at all while every save could
     *     start a billed model call: the free-text box is read for notes, and a loop over this
     *     endpoint was a loop over the provider. Twelve an hour is one every five minutes, which is
     *     far more than anyone corrects a form and far less than a loop
     */
    public DailyCheckInController(
            DailyCheckInService checkIns,
            CurrentUserProvider currentUser,
            RateLimiter rateLimiter,
            @Value("${app.ratelimit.check-ins-per-hour:12}") long checkInsPerHour) {
        this.checkIns = checkIns;
        this.currentUser = currentUser;
        this.rateLimiter = rateLimiter;
        this.checkInsPerHour = checkInsPerHour;
    }

    /** Dedicated page for reading or editing today's check-up. */
    @GetMapping("/check-up")
    public String page(
            @RequestParam(name = "range", defaultValue = "30") String requestedRange,
            Model model) {
        var userId = currentUser.get().id();
        var today = checkIns.today(userId).orElse(null);
        model.addAttribute("dailyCheckIn", today);
        model.addAttribute("checkInHistory", checkIns.history(userId, historyRange(requestedRange)));
        model.addAttribute("standaloneCheckUp", true);
        if (!model.containsAttribute("checkInForm")) {
            model.addAttribute(
                    "checkInForm",
                    today == null ? new DailyCheckInForm() : DailyCheckInForm.from(today));
        }
        return "check-up/index";
    }

    /** Saves from the dedicated page and keeps the athlete on that page. */
    @PostMapping("/check-up")
    public String saveFromCheckUpPage(
            @Valid @ModelAttribute("checkInForm") DailyCheckInForm form,
            BindingResult validation,
            RedirectAttributes redirect) {
        return save(form, validation, redirect, "redirect:/check-up");
    }

    /** Saves the home card, then returns home where the completed card is no longer rendered. */
    @PostMapping("/check-in")
    public String saveFromDashboard(
            @Valid @ModelAttribute("checkInForm") DailyCheckInForm form,
            BindingResult validation,
            RedirectAttributes redirect) {
        return save(form, validation, redirect, "redirect:/dashboard");
    }

    private String save(
            DailyCheckInForm form,
            BindingResult validation,
            RedirectAttributes redirect,
            String destination) {
        if (validation.hasErrors()) {
            carryValidationFailure(form, redirect);
            return destination;
        }

        var userId = currentUser.get().id();
        // Before the save, because the save is what may call the model: a limiter after it would
        // bound the redirect and not the bill. Per athlete, like the upload limiter it copies.
        if (!rateLimiter.tryConsume("check-in:user:" + userId, checkInsPerHour, Duration.ofHours(1))) {
            redirect.addFlashAttribute("checkInForm", form);
            redirect.addFlashAttribute("checkInErrorKey", TOO_FAST_MESSAGE_KEY);
            return destination;
        }

        try {
            checkIns.saveToday(userId, form);
            redirect.addFlashAttribute("checkUpSaved", true);
        } catch (IllegalArgumentException invalid) {
            // Fail closed for tampered values without reflecting the submitted value into a log.
            carryValidationFailure(form, redirect);
        }
        return destination;
    }

    private static int historyRange(String requestedRange) {
        if ("7".equals(requestedRange)) {
            return 7;
        }
        if ("90".equals(requestedRange)) {
            return 90;
        }
        return 30;
    }

    private static void carryValidationFailure(
            DailyCheckInForm form,
            RedirectAttributes redirect) {
        redirect.addFlashAttribute("checkInForm", form);
        redirect.addFlashAttribute("checkInErrorKey", INVALID_MESSAGE_KEY);
    }
}
