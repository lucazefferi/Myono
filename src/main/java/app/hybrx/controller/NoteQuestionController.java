package app.hybrx.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.NoteFollowUp;
import jakarta.servlet.http.HttpServletRequest;

/**
 * La risposta, dal check-up, alla domanda del coach su una nota da ricontrollare (09/11, {@link NoteFollowUp}): «È passato»
 * chiude la nota, «Fa ancora male» la tiene e la richiede fra un mese. La nota è dell'atleta e ha una domanda in attesa, o
 * non succede niente: lo decide la query ({@code AiMemoryRepository.closeAsked}, {@code confirm}).
 *
 * <p>Un controller suo, e non una strada in più di {@code CheckUpTalkController}: la domanda non è un giro di «Come stai
 * oggi?», e non passa dal suo filo in sessione.
 */
@Controller
public class NoteQuestionController {

    private final NoteFollowUp followUps;
    private final CurrentUserProvider currentUser;

    public NoteQuestionController(NoteFollowUp followUps, CurrentUserProvider currentUser) {
        this.followUps = followUps;
        this.currentUser = currentUser;
    }

    /**
     * @param nota la nota della domanda
     * @param risposta {@code passato} o {@code ancora}; ogni altra parola non scrive niente
     */
    @PostMapping("/check-up/domanda")
    public String answer(@RequestParam(required = false) UUID nota, @RequestParam(required = false) String risposta,
            Model model, HttpServletRequest request) {
        UUID userId = currentUser.get().id();
        boolean passed = "passato".equals(risposta);
        boolean written = (passed || "ancora".equals(risposta)) && followUps.answer(userId, nota, passed);
        if (request.getHeader("HX-Request") == null) {
            return "redirect:/check-up?compila=true";
        }
        model.addAttribute("noteAnswered", written ? (passed ? "checkin.ask.passed" : "checkin.ask.still")
                : "checkin.ask.gone");
        return "fragments/daily-check-in :: ask";
    }
}
