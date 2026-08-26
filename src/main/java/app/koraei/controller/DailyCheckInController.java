package app.koraei.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.dto.DailyCheckInForm;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.DailyCheckInService;
import jakarta.validation.Valid;

/** HTTP boundary for the athlete's daily check-up. Identity and date never come from HTTP. */
@Controller
public class DailyCheckInController {
    private final DailyCheckInService checkIns;
    private final CurrentUserProvider currentUser;

    public DailyCheckInController(DailyCheckInService checkIns, CurrentUserProvider currentUser) {
        this.checkIns = checkIns;
        this.currentUser = currentUser;
    }

    @GetMapping("/check-up")
    public String page(Model model) {
        var userId = currentUser.get().id();
        var today = checkIns.today(userId).orElse(null);
        model.addAttribute("dailyCheckIn", today);
        if (!model.containsAttribute("checkInForm")) {
            model.addAttribute("checkInForm", today == null ? new DailyCheckInForm()
                    : DailyCheckInForm.from(today));
        }
        return "check-up/index";
    }

    @PostMapping({"/check-up", "/check-in"})
    public String save(@Valid @ModelAttribute("checkInForm") DailyCheckInForm form,
            BindingResult validation, RedirectAttributes redirect) {
        if (validation.hasErrors()) {
            redirect.addFlashAttribute("checkInForm", form);
            redirect.addFlashAttribute("checkInErrorKey", "checkup.error.invalid");
            return destination();
        }
        try {
            checkIns.saveToday(currentUser.get().id(), form);
            redirect.addFlashAttribute("checkUpSaved", true);
        } catch (IllegalArgumentException invalid) {
            redirect.addFlashAttribute("checkInForm", form);
            redirect.addFlashAttribute("checkInErrorKey", "checkup.error.invalid");
        }
        return destination();
    }

    private static String destination() {
        return "redirect:/check-up";
    }
}
