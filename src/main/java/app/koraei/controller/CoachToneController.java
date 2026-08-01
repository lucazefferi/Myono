package app.koraei.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.model.CoachTone;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.UserService;

/**
 * How direct the coach is, on training and on eating.
 *
 * <p>Two settings rather than one, and that is the whole reason this page exists separately from the
 * profile: somebody who wants to be pushed hard in the gym does not necessarily want to be pushed
 * about what they ate, and that is exactly the pair where getting it wrong does harm.
 *
 * <p>The submitted value is validated against {@link CoachTone} before it is stored, so this form
 * can only ever select one of three written texts. It is not a way to type instructions into the
 * system prompt, which is what a free-text "tone" field would have been.
 */
@Controller
public class CoachToneController {

    private final UserService users;
    private final CurrentUserProvider currentUser;

    public CoachToneController(UserService users, CurrentUserProvider currentUser) {
        this.users = users;
        this.currentUser = currentUser;
    }

    @GetMapping("/coach")
    public String coachPage(Model model) {
        model.addAttribute("tones", users.getCoachTones(currentUser.get().id()));
        model.addAttribute("choices", CoachTone.values());
        return "ai/coach";
    }

    @PostMapping("/coach")
    public String save(@RequestParam(required = false) String coachTone,
            @RequestParam(required = false) String nutritionTone,
            RedirectAttributes redirect) {
        users.updateCoachTones(currentUser.get().id(), coachTone, nutritionTone);
        redirect.addFlashAttribute("successKey", "coach.tone.saved");
        return "redirect:/coach";
    }
}
