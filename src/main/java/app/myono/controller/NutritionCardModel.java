package app.myono.controller;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;

import app.myono.dto.BoxAdvice;
import app.myono.dto.CalorieBalance;
import app.myono.dto.DailyEnergy;
import app.myono.dto.MacroTargetForm;
import app.myono.model.DashboardBox;
import app.myono.service.DailyEnergyService;
import app.myono.service.DashboardCommentService;
import app.myono.service.NutritionService;
import app.myono.service.UserService;

/**
 * Everything the nutrition card reads, put on the model in one place.
 *
 * <p>It exists because of a bug this codebase has already shipped once and would ship again. The card
 * is drawn by two pages - {@code /diet} and, since 27/09 again, the home - and every action on it
 * (logging, correcting, deleting, editing targets) swaps the fragment back on its own, so an attribute
 * added to one path and not the other produces a control that is present on load and vanishes the
 * moment the athlete uses it. That is precisely how the photo button disappeared: it was added to the
 * GET and not to the swap, and it looked like an intermittent fault rather than a missing line.
 *
 * <p>So the list of what the card needs lives here, once, and every caller asks for it. A new field on
 * the card is one edit, and it is impossible for the paths to disagree - nor for the home and
 * {@code /diet} to say two numbers: the same day, the same balance, the same fragment.
 *
 * <p><b>The page the card lives on</b> ({@code foodPage}: {@link #HOME} or {@link #FOOD_PAGE}): where its
 * links, the X of its sheets and a form sent without a script go back to. The monitor left the home for
 * {@code /diet} in the taglio 6 (26/09) and came back on 27/09 (Luca: <i>«E rimetti il monitor
 * nutrizionale esteso in homepage»</i>): without a script a correction made on the home stays on the home.
 *
 * <p><b>In una transazione sola, di sola lettura.</b> Le letture della carta sono quattro servizi,
 * e ognuno apriva la sua transazione e rileggeva l'account: quattro volte la stessa riga di
 * {@code users} a ogni apertura della pagina e a ogni pasto segnato (scan S-042). Dentro una
 * transazione sola la riga si legge la prima volta e le altre la trovano già in mano. Solo lettura
 * perché qui non si scrive niente: i salvataggi sono finiti, nel loro servizio, prima di ridisegnare
 * la carta.
 */
@Component
@Transactional(readOnly = true)
public class NutritionCardModel {

    /** The home: the card's second page, since 27/09. */
    public static final String HOME = "/dashboard";

    /** «Alimentazione», the card's own page. */
    public static final String FOOD_PAGE = "/diet";

    /**
     * «Pasti e nutrizione» del menu (22/11, Davide: «nella barra laterale pasti e nutrizione deve aprire lo storico con il comando
     * per impostare i tetti»): lo storico dei pasti in una pagina sua. Il monitor resta {@link #FOOD_PAGE}.
     */
    public static final String MEALS_PAGE = "/diet/pasti";

    /**
     * The card's sheets that an address opens without a script, in the order a clash is settled:
     * {@code ?pasto}, {@code ?obiettivi}, {@code ?settimana}; {@code ?correggi=id} after them. On the home
     * {@code ?pasto} opens the meal's fold of the monitor, which is where a meal is logged there (27/09).
     */
    private static final List<String> SHEETS = List.of("pasto", "obiettivi", "settimana");

    private final NutritionService nutrition;
    private final UserService users;
    private final DailyEnergyService dailyEnergy;
    private final CurrentAthlete athlete;
    private final DashboardCommentService comments;
    private final app.myono.service.DietPlanStore dietPlans;
    private final app.myono.service.NutritionTrendService trends;

    /** Cosa può il piano dell'atleta (22/11, lotto 6); tutto aperto nelle prove che costruiscono la classe a mano. */
    private app.myono.service.PlanFeatures features = app.myono.service.PlanFeatures.everything();

    @org.springframework.beans.factory.annotation.Autowired
    public void setPlanFeatures(app.myono.service.PlanFeatures features) {
        this.features = features;
    }

    public NutritionCardModel(NutritionService nutrition, UserService users,
            DailyEnergyService dailyEnergy, CurrentAthlete athlete, DashboardCommentService comments,
            app.myono.service.DietPlanStore dietPlans, app.myono.service.NutritionTrendService trends) {
        this.trends = trends;
        this.nutrition = nutrition;
        this.users = users;
        this.dailyEnergy = dailyEnergy;
        this.athlete = athlete;
        this.comments = comments;
        this.dietPlans = dietPlans;
    }

    /**
     * The card on the home, with the training the home has already read: the home reads today's energy
     * for its «bruciate» tile, and reading it twice would be the same query twice in one render. And
     * without the coach's advice: the home puts the advice of every box on the model
     * ({@code boxComments}), the food's among them, and one read of the store is enough. And with the goals the home has
     * read for its banner: the card read them again (15/11, one of the home's statements).
     */
    public void putOnTheHome(Model model, UUID userId, DailyEnergy energy, List<app.myono.model.AthleteGoal> goals) {
        fill(model, userId, energy, HOME, goals);
    }

    /**
     * The card on {@code /diet}, and whatever an action on it has already said.
     *
     * <p><b>Chi scrive per ultimo vince, quindi qui non si scrive sopra a niente</b> (26/09, taglio 6,
     * D1). La frase di un rifiuto ({@code nutritionError}) la mette chi ce l'ha: il flash di un redirect,
     * prima che il controller della pagina parta, o {@code NutritionController} prima di chiamare questo
     * metodo. Prima questo metodo la riscriveva a {@code null}, e senza script un rifiuto della carta tornava sulla home
     * senza una parola: la piega chiusa, i numeri di prima.
     *
     * <p>Per la stessa ragione i bersagli del modulo sono quelli arrivati quando il server li ha
     * rifiutati ({@code macroTyped}, D2): un rifiuto torna com'era scritto, non con i numeri del
     * database. E il parere del coach sul cibo (D9) lo mette questo metodo, per la pagina e per la carta
     * scambiata dopo un pasto: il parere del mattino spariva al primo pasto registrato. Sulla home lo
     * mette la home, con quello di tutti i riquadri ({@link #putOnTheHome} non lo legge).
     * {@code boxPending} qui non si tocca: una carta scambiata non chiede un parere nuovo.
     */
    public void putOn(Model model, UUID userId) {
        fill(model, userId, energy(userId), FOOD_PAGE, null);
        putAdviceOn(model, userId);
    }

    /**
     * The card after an action on it, swapped in place on the page it was sent from: what {@link #putOn} puts. Until
     * 01/12 it also said whether the coach's morning advice was still due, so the swap kept the waiting card
     * ({@code hx-preserve}, verifica del server, B2, 26/09); the eating card is written only by its button since then.
     *
     * @param fromTheHome the card was the home's: its links and forms go back there
     */
    public void putSwapOn(Model model, UUID userId, boolean fromTheHome) {
        fill(model, userId, energy(userId), fromTheHome ? HOME : FOOD_PAGE, null);
        putAdviceOn(model, userId);
        // The meal just logged moves «Energia istantanea» too: its card travels with this one (hx-swap-oob).
        model.addAttribute("energyFollows", fromTheHome);
    }

    /**
     * Lo storico del foglio «Storico alimentazione» (Luca, 30/10; con il grafico «Deficit e surplus» in cima dal 01/12): il periodo ({@code vista}: s, m, all)
     * dall'indirizzo, con il valore di partenza per una parola che non c'è (dal 02/12 il grafico è uno, e la serie accesa la
     * sceglie la pagina: {@code grafico} non c'è più). Lo mette la pagina
     * quando il foglio arriva aperto, senza script, e lo scambio di {@code /diet/storico}; con lo script, a pagina appena
     * aperta, non si legge: il foglio lo chiede quando si apre.
     */
    public void putTrendOn(Model model, UUID userId, Map<String, String> asked) {
        java.time.LocalDate today = app.myono.service.AthleteClock.dayOfEatingAt(athlete.now().moment());
        app.myono.dto.PhoneHistoryView.Range range = app.myono.dto.PhoneHistoryView.Range.ofParam(asked.get("vista"));
        model.addAttribute("nutritionTrend", trends.of(userId, today, range));
        // Il grafico «Deficit e surplus» in cima allo storico (01/12), con lo stesso periodo.
        model.addAttribute("nutritionBalanceTrend", trends.balance(userId, today, range, movementInTheTarget()));
        // Today's targets, beside the averages of the macros: the page that draws the card has them already.
        model.addAttribute("nutritionTargetsNow", model.getAttribute("nutrition") instanceof app.myono.dto.NutritionDay day
                ? day.targets() : nutrition.today(userId).targets());
    }

    /**
     * The last days on the tile «Storico» of the home, asked when «Dettagli alimentazione» opens: read with the page they would
     * be two more statements on every opening of the home, for a fold most visits leave closed.
     */
    public void putPeekOn(Model model, UUID userId) {
        java.time.LocalDate today = app.myono.service.AthleteClock.dayOfEatingAt(athlete.now().moment());
        model.addAttribute("nutritionBalanceTrend", trends.balance(userId, today,
                app.myono.dto.PhoneHistoryView.Range.WEEK, movementInTheTarget()));
    }

    /**
     * Which of the card's sheets the page arrives with open, if any: a refusal's own (in the flash), else
     * the one the address asks for. The same on the home and on {@code /diet}, which adds its scan.
     * {@code ?correggi} names a meal: only today's meals have a sheet, and the name is only compared with
     * their ids, so anything else - another athlete's id, yesterday's, a typo - opens nothing.
     */
    public static String sheetToOpen(Model model, Map<String, String> asked) {
        if (model.getAttribute("nutritionSheet") instanceof String refused) {
            return refused;
        }
        for (String sheet : SHEETS) {
            if (asked.containsKey(sheet)) {
                return sheet;
            }
        }
        String fix = asked.get("correggi");
        return fix == null ? null : "fix-" + fix.strip();
    }

    /**
     * Quanto è costato allenarsi oggi, perché la carta lo tolga da quello che ha mangiato. Il profilo
     * arriva da CurrentAthlete, che l'ha già letto per questa richiesta: la stessa riga di {@code users} la
     * pagina la legge una volta sola.
     */
    private DailyEnergy energy(UUID userId) {
        return dailyEnergy.today(userId, athlete.profile().orElse(null));
    }

    private int movementInTheTarget() {
        return app.myono.service.RestingMetabolism.movementInTheTarget(athlete.profile().orElse(null));
    }

    /**
     * What the card draws, for every caller: the day, the targets and their form, the week, the balance.
     *
     * @param goals the goals the page has already read, or null to read them here
     */
    private void fill(Model model, UUID userId, DailyEnergy energy, String page,
            List<app.myono.model.AthleteGoal> goals) {
        // The day and the untouched estimate in one reading: the goals once for the card (23/10), and on the home not
        // even that - the goals the page has read for its banner (15/11).
        var card = goals != null ? nutrition.card(userId, goals) : nutrition.card(userId);
        var today = card.day();
        model.addAttribute("nutrition", today);
        model.addAttribute("nutritionEstimateAvailable", nutrition.isEstimateAvailable());
        // What the edit form needs: the athlete's own ceilings to fill the boxes, and the untouched
        // estimate as each placeholder, so they can see the number they are replacing. Without it they
        // would see their own value as the placeholder and have no way to know what they were replacing.
        model.addAttribute("nutritionEstimate", card.estimate());
        model.addAttribute("nutritionFloors", app.myono.service.NutritionTargets.Floors.of(athlete.profile().orElse(null)));
        model.addAttribute("macroTargets", model.getAttribute("macroTyped") instanceof MacroTargetForm typed
                ? typed : users.getMacroTargets(userId));
        List<app.myono.dto.NutritionHistoryDay> before = nutrition.recentDays(userId);
        model.addAttribute("nutritionHistory", before);
        // Letto qui e non nella pagina: la carta la disegnano due pagine e i loro scambi, e un attributo
        // messo solo su una è un pezzo che c'è al caricamento e sparisce al primo scambio — è esattamente
        // come era sparito il bottone della foto, ed è il motivo per cui questa classe esiste.
        model.addAttribute("nutritionBalance",
                new CalorieBalance(today.totalKcal(), energy.trainedKcal(), movementInTheTarget()));
        // The calories burned, under the bar: resting and active when a device sums the day, the workouts' otherwise.
        model.addAttribute("nutritionBurned", energy);
        recordTheDay(userId, today, energy);
        model.addAttribute("foodPage", page);
        if (HOME.equals(page)) {
            // «Energia istantanea»: beside the card because it reads the same meals, and a meal just logged moves both.
            app.myono.dto.AthleteProfile profile = athlete.profile().orElse(null);
            model.addAttribute("instantEnergy", app.myono.dto.InstantEnergy.of(today, before.isEmpty() ? null : before.get(0),
                    energy, dailyEnergy.yesterday(userId, profile), profile, athlete.now().moment()));
            app.myono.dto.WrittenDiet plan = dietPlan(userId);
            app.myono.dto.DietToday onTheDay = dietOn(plan, 0);
            model.addAttribute("dietToday", onTheDay);
            model.addAttribute("dietReminder", plan == null ? null
                    : app.myono.dto.DietReminder.of(onTheDay, () -> dietOn(plan, 1)));
        }
    }

    /**
     * Il promemoria del piano alimentare sulla home (Luca, 11/10: <i>«aggiungi il reminder della dieta prevista in base al
     * piano alimentare caricato, come era prima. Se non c'è nessun piano non mostrare reminder, se c'è ma non per quel
     * giorno indica "nessuna ricetta per oggi"»</i>): il piano dell'atleta, da cui la carta legge i pasti di oggi (come
     * «Oggi mangi» su {@code /diet}, che resta la sua) e il promemoria. Null senza un piano o per il Gratuito: la carta non
     * dice niente.
     */
    private app.myono.dto.WrittenDiet dietPlan(UUID userId) {
        // Il monitor del piano alimentare è da Pro in su (22/11, lotto 6): per il Gratuito la carta non ricorda i pasti del
        // piano, e nemmeno legge la riga.
        if (!features.allows(userId, app.myono.service.PlanFeatures.Feature.DIET_PLAN)) {
            return null;
        }
        app.myono.dto.WrittenDiet plan = dietPlans.current(userId);
        return plan == null || !plan.exists() ? null : plan;
    }

    /**
     * I pasti del piano per la giornata alimentare di oggi ({@code days} 0), letti contro l'ora dell'atleta, o per quella di
     * domani (1) da mezzanotte, per il promemoria dopo l'ultimo pasto (01/12). Null senza piano.
     */
    private app.myono.dto.DietToday dietOn(app.myono.dto.WrittenDiet plan, int days) {
        if (plan == null) {
            return null;
        }
        app.myono.dto.AthleteNow now = athlete.now();
        java.time.LocalDate day = app.myono.service.AthleteClock.dayOfEatingAt(now.moment()).plusDays(days);
        return app.myono.dto.DietToday.of(plan, day.getDayOfWeek(), days == 0 ? now.time() : java.time.LocalTime.MIN);
    }

    /**
     * L'obiettivo e le attive di oggi, tenuti per il grafico «Deficit e surplus» dello storico (Luca, 01/12: <i>«tieni i dati che
     * servono di conseguenza a partire da oggi»</i>, V271). Qui perché è il posto dove la carta li ha tutti e due, sulla home, su
     * «Alimentazione» e nella carta che torna dopo un pasto: un giorno con dei pasti si disegna almeno una volta, e l'ultimo
     * disegno del giorno resta (le attive arrivate dopo, senza una visita, no). Uno statement che non scrive se niente è
     * cambiato, <b>dopo e fuori dalla richiesta</b> ({@code NutritionTrendService.keepTheDay}): la home gira in una transazione di
     * sola lettura, e una scrittura lì dentro la faceva fallire tutta. Un errore non ferma la carta.
     */
    private void recordTheDay(UUID userId, app.myono.dto.NutritionDay today, DailyEnergy energy) {
        if (today.day() == null) {
            return;
        }
        trends.keepTheDay(userId, today.day(), today.targets().kcal(), energy.trainedKcal());
    }

    /** The coach's reading of the food, as stored: the one box this card draws. */
    private void putAdviceOn(Model model, UUID userId) {
        Map<DashboardBox, BoxAdvice> food = new EnumMap<>(DashboardBox.class);
        BoxAdvice advice = comments.stored(userId).get(DashboardBox.NUTRITION);
        if (advice != null) {
            food.put(DashboardBox.NUTRITION, advice);
        }
        model.addAttribute("boxComments", food);
    }
}
