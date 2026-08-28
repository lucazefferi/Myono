package app.koraei.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.dto.DailyCheckInForm;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.DailyCheckInService;
import jakarta.validation.Valid;

/** HTTP boundary for the athlete's daily check-up. Identity and date never come from HTTP. */
@Controller
public class DailyCheckInController {

    private static final String INVALID_MESSAGE_KEY = "checkin.error.invalid";

    private final DailyCheckInService checkIns;
    private final CurrentUserProvider currentUser;

    public DailyCheckInController(
            DailyCheckInService checkIns,
            CurrentUserProvider currentUser) {
        this.checkIns = checkIns;
        this.currentUser = currentUser;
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

        try {
            checkIns.saveToday(currentUser.get().id(), form);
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
