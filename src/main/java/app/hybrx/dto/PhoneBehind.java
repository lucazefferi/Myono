package app.hybrx.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Le letture del telefono di oggi che non sono ancora arrivate, per la riga sotto alle caselle della home (26/10, Luca:
 * «Se passi, sonno e calorie non sono aggiornati, apri e refresha le app collegate [...] quando rileviamo che qualcuno
 * dei dati precedenti non è aggiornato»). Garmin Connect, e le app degli altri orologi, passano i dati al telefono solo
 * quando si aprono: finché non lo fanno, Hybrx legge quello che c'era, e il sonno restava fermo alla notte prima.
 *
 * <p>«Oggi» è il giorno alimentare, che comincia alle 04:00, come per i passi e le calorie. Una lettura spenta da «I tuoi
 * consensi» non manca: nessuno la legge più, e dire di aggiornarla sarebbe un invito a niente.
 *
 * @param steps  i passi di oggi sono lo zero messo dalla home: dal telefono non è arrivato niente
 * @param sleep  l'ultima notte arrivata non è quella di stanotte (il giorno del risveglio è prima di oggi)
 * @param energy il telefono manda le calorie della giornata, e quelle di oggi non ci sono ancora
 */
public record PhoneBehind(boolean steps, boolean sleep, boolean energy) {

    /** Niente in ritardo: la riga non c'è. */
    public static final PhoneBehind NONE = new PhoneBehind(false, false, false);

    /**
     * @param todaySteps i passi della casella (nulli: la casella non li ha)
     * @param lastNight  l'ultima notte arrivata (nulla: ancora nessuna)
     * @param energy     la spesa di oggi della casella
     * @param readsOff   le letture spente, gli id separati da spazi ({@code HealthConsentService.switchedOffIds})
     * @param today      il giorno alimentare di adesso
     */
    public static PhoneBehind of(HealthStepsView todaySteps, HealthSleepView lastNight, DailyEnergy energy,
            String readsOff, LocalDate today) {
        String off = " " + (readsOff == null ? "" : readsOff) + " ";
        boolean steps = todaySteps != null && todaySteps.steps() == 0 && !off.contains(" steps ");
        boolean sleep = lastNight != null && lastNight.date().isBefore(today) && !off.contains(" sleep ");
        boolean calories = energy != null && energy.waiting() && !off.contains(" energy ");
        return new PhoneBehind(steps, sleep, calories);
    }

    /** Se manca qualcosa, e la riga va scritta. */
    public boolean any() {
        return steps || sleep || energy;
    }

    /**
     * La chiave del messaggio, una per combinazione («sleep-energy»): l'italiano accorda il verbo e l'articolo con quello
     * che manca, e un elenco cucito dal template non saprebbe farlo.
     */
    public String key() {
        List<String> parts = new ArrayList<>(3);
        if (steps) {
            parts.add("steps");
        }
        if (sleep) {
            parts.add("sleep");
        }
        if (energy) {
            parts.add("energy");
        }
        return String.join("-", parts);
    }
}
