package app.hybrx.controller;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;

import app.hybrx.dto.BoxAdvice;
import app.hybrx.dto.CalorieBalance;
import app.hybrx.dto.MacroTargetForm;
import app.hybrx.dto.NutritionDoor;
import app.hybrx.model.DashboardBox;
import app.hybrx.service.DailyEnergyService;
import app.hybrx.service.DashboardCommentService;
import app.hybrx.service.NutritionService;
import app.hybrx.service.UserService;

/**
 * Everything the nutrition card reads, put on the model in one place.
 *
 * <p>It exists because of a bug this codebase has already shipped once and would ship again. The card
 * is drawn from two controllers — {@code /diet} renders it with the page (since 26/09, taglio 6: it
 * was the home's), and every action on it (logging, correcting, deleting, editing targets) swaps the
 * fragment back on its own — so an
 * attribute added to one and not the other produces a control that is present on load and vanishes
 * the moment the athlete uses it. That is precisely how the photo button disappeared: it was added to
 * the GET and not to the swap, and it looked like an intermittent fault rather than a missing line.
 *
 * <p>So the list of what the card needs lives here, once, and both callers ask for it. A new field on
 * the card is one edit, and it is impossible for the two paths to disagree.
 *
 * <p><b>And the home's door</b> ({@link #putDoorOn}): the one row the home keeps, with the figure of
 * the head of {@code /diet}. From the same day and the same balance the card is drawn from, here, so the
 * door and the page cannot say two numbers.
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
    private final DashboardCommentService comments;

    public NutritionCardModel(NutritionService nutrition, UserService users,
            DailyEnergyService dailyEnergy, CurrentAthlete athlete, DashboardCommentService comments) {
        this.nutrition = nutrition;
        this.users = users;
        this.dailyEnergy = dailyEnergy;
        this.athlete = athlete;
        this.comments = comments;
    }

    /**
     * The home's door, with the training the home has already read: the home reads today's energy for
     * its «bruciate» tile, and reading it twice would be the same query twice in one render.
     */
    public void putDoorOn(Model model, UUID userId, int trainedKcal) {
        var today = nutrition.today(userId);
        boolean estimate = nutrition.isEstimateAvailable();
        model.addAttribute("nutritionDoor",
                NutritionDoor.of(today, new CalorieBalance(today.totalKcal(), trainedKcal), estimate));
        // What the meal sheet on the home reads: whether it is drawn at all, and where it goes back.
        model.addAttribute("nutritionEstimateAvailable", estimate);
        model.addAttribute("mealBack", "/dashboard");
    }

    /** The home's door after a meal logged from it: the swap has no training read yet. */
    public void putDoorOn(Model model, UUID userId) {
        putDoorOn(model, userId, dailyEnergy.today(userId, athlete.profile().orElse(null),
                athlete.stravaConnection() != null).trainedKcal());
    }

    /**
     * The card after an action on it, swapped in place: {@link #putOn}, and whether the coach's morning
     * advice is still due. While it is, the swapped card tells htmx to keep the coach's card that is on the
     * page ({@code hx-preserve}): a meal logged during the 4.2 s wait, or while the advice was being
     * written, dropped the waiting placeholder or left a paid answer landing on nothing (verifica del
     * server, B2, 26/09). One read of the advice row, and only on a swap: the page itself has nothing to keep.
     */
    public void putSwapOn(Model model, UUID userId) {
        putOn(model, userId);
        model.addAttribute("nutritionCoachKept", comments.nutritionAdviceDue(userId, athlete.now()));
    }

    /**
     * The card, on the model: what the day holds, and whatever an action on it has already said.
     *
     * <p><b>Chi scrive per ultimo vince, quindi qui non si scrive sopra a niente</b> (26/09, taglio 6,
     * D1). La frase di un rifiuto ({@code nutritionError}) e il parere su un pasto appena registrato
     * ({@code nutritionAdvice}) li mette chi li ha: il flash di un redirect, prima che il controller
     * della pagina parta, o {@code NutritionController} prima di chiamare questo metodo. Prima questo
     * metodo li riscriveva a {@code null}, e senza script un rifiuto della carta tornava sulla home
     * senza una parola: la piega chiusa, i numeri di prima.
     *
     * <p>Per la stessa ragione i bersagli del modulo sono quelli arrivati quando il server li ha
     * rifiutati ({@code macroTyped}, D2): un rifiuto torna com'era scritto, non con i numeri del
     * database. E il parere del coach sul cibo (D9) lo mette sempre questo metodo, per la pagina e per
     * la carta scambiata dopo un pasto: prima lo metteva solo la home, con quello di tutti i riquadri, e il
     * parere del mattino spariva al primo pasto registrato. Dal ridisegno la home non chiama più questo
     * metodo ({@link #putDoorOn}), e nessuno mette {@code boxComments} prima: la condizione «se nessuno
     * l'ha già messo» era morta, ed è tolta (verifica del server, B4). {@code boxPending} qui non si
     * tocca: una carta scambiata non chiede un parere nuovo.
     */
    public void putOn(Model model, UUID userId) {
        var today = nutrition.today(userId);
        model.addAttribute("nutrition", today);
        model.addAttribute("nutritionEstimateAvailable", nutrition.isEstimateAvailable());
        // What the edit form needs: the athlete's own ceilings to fill the boxes, and the untouched
        // estimate as each placeholder, so they can see the number they are replacing.
        model.addAttribute("nutritionEstimate", nutrition.estimatedTargets(userId));
        model.addAttribute("macroTargets", model.getAttribute("macroTyped") instanceof MacroTargetForm typed
                ? typed : users.getMacroTargets(userId));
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
        Map<DashboardBox, BoxAdvice> food = new EnumMap<>(DashboardBox.class);
        BoxAdvice advice = comments.stored(userId).get(DashboardBox.NUTRITION);
        if (advice != null) {
            food.put(DashboardBox.NUTRITION, advice);
        }
        model.addAttribute("boxComments", food);
    }
}
