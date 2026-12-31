package app.myono.controller;

import java.io.Serializable;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.ChatReply;
import app.myono.model.BodyArea;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClock;
import app.myono.dto.AthleteNow;
import app.myono.service.ChatService;
import app.myono.service.CoachActionTurns;
import app.myono.service.CoachOperations;
import app.myono.service.PainFollowUp;
import app.myono.util.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * «Come va?» sulla home, un dolore alla volta, e la chat solo alla fine (15/10).
 *
 * <p>Luca, con due catture della chat dopo un tocco sul polpaccio e uno sul ginocchio: <i>«Di nuovo dopo aver
 * selezionato valore per polpaccio ha rimandato subito alla chat e tornando in home ha chiesto quello per ginocchio e
 * rimandato nuovamente alla chat, no! deve prima chiedere tutti dolori memorizzati, prima polpaccio e dopo aver
 * inserito quello appare scala per ginocchio e così via finché non ho risposto a tutti i dolori memorizzati, e solo
 * alla fine aprire la chat e rispondere in merito al quadro generale!»</i>
 *
 * <p>Un tocco segna il numero ({@link ChatService#recordPainNumber}) - e passato, o sceso a 1 o 2, rimette com'erano le
 * sedute alleggerite per quel dolore (03/11), con la frase che lo dice nel numero del giro -: niente righe in chat, niente
 * proposte. La
 * risposta è la carta del dolore dopo, scambiata al posto di questa; dopo l'ultimo, il quadro di tutti i numeri del
 * giro con una proposta sola ({@link ChatService#painRound}) e il rimando alla chat. I numeri del giro stanno nella
 * sessione, per il giorno dell'atleta: una sessione persa (un rilascio) li lascia segnati, e il quadro dice quelli
 * dopo. Il giro conta un messaggio sul secchio del giorno, alla fine.
 */
@Controller
public class PainRoundController {

    /** I numeri detti oggi sulla home, finché il giro non finisce. */
    static final String ROUND = "myono.painRound";

    /** Il giro: il giorno dell'atleta, e i numeri in ordine. */
    record Round(LocalDate day, List<CoachOperations.PainNumber> answers) implements Serializable {
    }

    private final ChatService chat;
    private final PainFollowUp pains;
    private final AthleteClock clock;
    private final CurrentUserProvider currentUserProvider;
    private final RateLimiter rateLimiter;
    private final long messagesPerDay;

    public PainRoundController(ChatService chat, PainFollowUp pains, AthleteClock clock,
            CurrentUserProvider currentUserProvider, RateLimiter rateLimiter,
            @Value("${app.ratelimit.chat-messages-per-day:300}") long messagesPerDay) {
        this.chat = chat;
        this.pains = pains;
        this.clock = clock;
        this.currentUserProvider = currentUserProvider;
        this.rateLimiter = rateLimiter;
        this.messagesPerDay = messagesPerDay;
    }

    /**
     * Il numero di un dolore, dalla carta «Come va?». Zona e lato da elenchi chiusi, il numero da 0 («è passato») a 10, e
     * il dolore deve essere dell'atleta e aperto: un modulo scritto a mano torna alla home senza scrivere niente.
     */
    @PostMapping("/chat/pain")
    public String answer(@RequestParam(required = false) String area, @RequestParam(required = false) String side,
            @RequestParam(required = false) String decision, Model model, RedirectAttributes redirect,
            HttpServletRequest request, HttpServletResponse response, HttpSession session) {
        UUID userId = currentUserProvider.get().id();
        Optional<BodyArea> where = BodyArea.from(area);
        Optional<BodyArea.Side> which = BodyArea.Side.from(side);
        String tap = CoachActionTurns.tapOf(decision);
        if (where.isEmpty() || which.isEmpty() || tap == null || !tap.chars().allMatch(Character::isDigit)) {
            return HtmxRedirect.answer("redirect:/dashboard", redirect, request, response);
        }
        int rating = Integer.parseInt(tap);
        AthleteNow now = clock.now(userId);
        Round round = roundOf(session, AthleteClock.noticeDayOf(now));
        Optional<CoachOperations.PainNumber> said = chat.recordPainNumber(userId, where.get(), which.get(), rating);
        if (said.isPresent()) {
            List<CoachOperations.PainNumber> answers = new ArrayList<>(round.answers());
            // Lo stesso dolore toccato due volte (una pagina rimasta indietro) vale una volta, con l'ultimo numero.
            answers.removeIf(answer -> answer.area().equals(where.get().name())
                    && answer.side().equals(which.get().name()));
            // Con la frase delle sedute tornate com'erano, se il numero le ha rimesse (03/11): la scrive il quadro.
            answers.add(said.get());
            round = new Round(AthleteClock.noticeDayOf(now), List.copyOf(answers));
            session.setAttribute(ROUND, round);
        }
        var open = pains.open(userId);
        Optional<PainFollowUp.Ask> next = pains.dueFor(open, now, LocaleContextHolder.getLocale());
        if (next.isPresent()) {
            if (request.getHeader("HX-Request") == null) {
                return "redirect:/dashboard#come-va";
            }
            model.addAttribute("painAsk", next.get());
            model.addAttribute("painAskStep", round.answers().size() + 1);
            model.addAttribute("painAskOf", round.answers().size() + pains.dueCount(open, now));
            return "fragments/pain-ask :: painAsk";
        }
        session.removeAttribute(ROUND);
        if (round.answers().isEmpty()) {
            return HtmxRedirect.answer("redirect:/dashboard", redirect, request, response);
        }
        if (!rateLimiter.tryConsumeFor(userId, "chat", messagesPerDay, Duration.ofDays(1))) {
            redirect.addFlashAttribute("errorKey", "chat.error.dailyLimit");
            return HtmxRedirect.answer("redirect:/chat#chat-errore", redirect, request, response);
        }
        ChatReply reply = chat.painRound(userId, round.answers());
        if (!reply.isAnswered()) {
            redirect.addFlashAttribute("errorKey", reply.messageKey());
            return HtmxRedirect.answer("redirect:/chat#chat-errore", redirect, request, response);
        }
        return HtmxRedirect.answer("redirect:/chat#chat-ultimo", redirect, request, response);
    }

    /** Quanti dolori sono già stati detti nel giro di oggi: il «Dolore 2 di 3» della carta sulla home. */
    static int answeredToday(HttpSession session, LocalDate today) {
        return session == null ? 0 : roundOf(session, today).answers().size();
    }

    private static Round roundOf(HttpSession session, LocalDate today) {
        return session.getAttribute(ROUND) instanceof Round round && round.day().equals(today) ? round
                : new Round(today, List.of());
    }
}
