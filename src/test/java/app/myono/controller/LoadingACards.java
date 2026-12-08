package app.myono.controller;

import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Il ritorno al foglio dopo una scheda caricata ({@link ManualActivityController#backAfterACard}), per le prove delle viste. */
public final class LoadingACards {

    private LoadingACards() {
    }

    public static Optional<String> back(HttpSession session, UUID planId, RedirectAttributes redirect) {
        return ManualActivityController.backAfterACard(session, planId, redirect);
    }

    /** Il segno lasciato da «Carica la scheda che hai fatto», a un'ora data. */
    public static Object since(Instant when) {
        return new ManualActivityController.LoadingACard("/sessions", when);
    }
}
