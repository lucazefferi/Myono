package app.hybrx.controller;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;

import app.hybrx.dto.CalorieBalance;
import app.hybrx.service.DailyEnergyService;
import app.hybrx.service.NutritionService;
import app.hybrx.service.UserService;

/**
 * Everything the nutrition card reads, put on the model in one place.
 *
 * <p>It exists because of a bug this codebase has already shipped once and would ship again. The card
 * is drawn from two controllers — the dashboard renders it with the page, and every action on it
 * (logging, correcting, deleting, editing targets) swaps the fragment back on its own — so an
 * attribute added to one and not the other produces a control that is present on load and vanishes
 * the moment the athlete uses it. That is precisely how the photo button disappeared: it was added to
 * the GET and not to the swap, and it looked like an intermittent fault rather than a missing line.
 *
 * <p>So the list of what the card needs lives here, once, and both callers ask for it. A new field on
 * the card is one edit, and it is impossible for the two paths to disagree.
 *
 * <p><b>In una transazione sola, di sola lettura.</b> Le letture della carta sono quattro servizi,
 * e ognuno apriva la sua transazione e rileggeva l'account: quattro volte la stessa riga di
 * {@code users} a ogni apertura della home e a ogni pasto segnato (scan S-042). Dentro una
 * transazione sola la riga si legge la prima volta e le altre la trovano già in mano. Solo lettura
 * perché qui non si scrive niente: i salvataggi sono finiti, nel loro servizio, prima di ridisegnare
 * la carta.
 */
@Component
@Transactional(readOnly = true)
public class NutritionCardModel {

    private final NutritionService nutrition;
    private final UserService users;
    private final DailyEnergyService dailyEnergy;
    private final CurrentAthlete athlete;

    public NutritionCardModel(NutritionService nutrition, UserService users,
            DailyEnergyService dailyEnergy, CurrentAthlete athlete) {
        this.nutrition = nutrition;
        this.users = users;
        this.dailyEnergy = dailyEnergy;
        this.athlete = athlete;
    }

    /**
     * @param errorKey a message key to show above the card, or null
     */
    public void putOn(Model model, UUID userId, String errorKey) {
        putOn(model, userId, errorKey, null);
    }

    /**
     * The same, plus the coach's sentence about the meal that was just logged.
     *
     * <p>An overload rather than a fourth argument everywhere: only one of the five things that
     * re-render this card has an opinion to carry, and the other four should not have to say "null"
     * to prove it.
     *
     * @param advice one sentence about the meal just logged, or null - it is shown once and never
     *               stored, so it is here and nowhere else
     */
    public void putOn(Model model, UUID userId, String errorKey, String advice) {
        var today = nutrition.today(userId);
        model.addAttribute("nutrition", today);
        model.addAttribute("nutritionEstimateAvailable", nutrition.isEstimateAvailable());
        // What the edit form needs: the athlete's own ceilings to fill the boxes, and the untouched
        // estimate as each placeholder, so they can see the number they are replacing.
        model.addAttribute("nutritionEstimate", nutrition.estimatedTargets(userId));
        model.addAttribute("macroTargets", users.getMacroTargets(userId));
        model.addAttribute("nutritionHistory", nutrition.recentDays(userId));
        // Quanto è costato allenarsi oggi, perché la carta lo tolga da quello che ha mangiato.
        //
        // Letto qui e non nella pagina: la carta la disegnano due controller, e un attributo messo
        // solo su uno è un pezzo che c'è al caricamento e sparisce al primo scambio — è esattamente
        // come era sparito il bottone della foto, ed è il motivo per cui questa classe esiste.
        //
        // Il profilo e la connessione arrivano da CurrentAthlete, che li ha già letti per questa
        // richiesta: la stessa riga di `users` la pagina la legge una volta sola.
        model.addAttribute("nutritionBalance", new CalorieBalance(
                today.totalKcal(),
                dailyEnergy.today(userId, athlete.profile().orElse(null),
                        athlete.stravaConnection() != null).trainedKcal()));
        model.addAttribute("nutritionError", errorKey);
        model.addAttribute("nutritionAdvice", advice);
    }
}
