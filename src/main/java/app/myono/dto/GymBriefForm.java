package app.myono.dto;

import java.time.DayOfWeek;
import java.util.List;
import java.util.function.IntFunction;

import app.myono.model.GymExperience;
import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.GymSplit;

/**
 * Il {@link GymBrief} come lo manda il modulo del builder: stringhe, lette qui una per una.
 *
 * <p>Una classe con i setter come {@link AthleteIntakeForm}, perché la lega Spring; e i nomi cominciano
 * tutti con {@code gym} perché il modulo è lo stesso dell'editor della scheda (nome, esercizi) e delle tre
 * domande: due campi dello stesso modulo non hanno mai lo stesso nome.
 *
 * <p>Niente si fida di quello che arriva: una durata che non è fra le cinque torna a un'ora, un'opzione sconosciuta
 * torna a «decide Hybrx». Il solo rifiuto è quello che il modello non può aggiustare: quante volte a settimana, che non
 * è un numero da 1 a 7. Dal 14/10 i giorni non arrivano dal modulo: li sceglie chi legge, dalle volte
 * ({@code GymBuilder.chooseDays}).
 */
public class GymBriefForm {

    private String gymTimes;
    private String gymCards;
    private String gymSplit;
    private String gymMinutes;
    private String gymFocus;
    private String gymExperience;
    private String gymPlace;
    private String gymPreferences;
    private boolean gymCalendar;

    /**
     * Il brief letto, o la chiave del rifiuto.
     *
     * @param brief    null quando c'è un rifiuto
     * @param errorKey null quando il brief si può chiedere
     */
    public record Read(GymBrief brief, String errorKey) {
    }

    /**
     * Il brief letto, con i giorni che {@code chooser} sceglie per le volte a settimana.
     *
     * @param chooser i giorni per un numero di volte da 1 a {@link GymBrief#MOST_DAYS}
     */
    public Read read(IntFunction<List<DayOfWeek>> chooser) {
        Integer times = times(gymTimes);
        if (times == null) {
            return new Read(null, "plan.brief.error.noTimes");
        }
        List<DayOfWeek> days = chooser.apply(times);
        boolean oneCard = "one".equalsIgnoreCase(gymCards == null ? "" : gymCards.strip());
        return new Read(new GymBrief(days, oneCard, GymSplit.fromId(gymSplit), minutes(gymMinutes),
                GymFocus.fromId(gymFocus), GymExperience.fromId(gymExperience), GymPlace.fromId(gymPlace),
                preferences(gymPreferences)), null);
    }

    /** Un numero da 1 a 7, o null. */
    private static Integer times(String raw) {
        if (raw == null || !raw.strip().matches("[1-9]")) {
            return null;
        }
        int times = Integer.parseInt(raw.strip());
        return times <= GymBrief.MOST_DAYS ? times : null;
    }

    private static int minutes(String raw) {
        if (raw != null) {
            for (int choice : GymBrief.MINUTES) {
                if (String.valueOf(choice).equals(raw.strip())) {
                    return choice;
                }
            }
        }
        return GymBrief.DEFAULT_MINUTES;
    }

    /** Tagliato e non rifiutato, come le tre domande: chi scrive troppo ha risposto lo stesso. */
    private static String preferences(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.strip();
        return trimmed.length() > TextLimits.GYM_PREFERENCES
                ? trimmed.substring(0, TextLimits.GYM_PREFERENCES) : trimmed;
    }

    public String getGymTimes() {
        return gymTimes;
    }

    public void setGymTimes(String gymTimes) {
        this.gymTimes = gymTimes;
    }

    public String getGymCards() {
        return gymCards;
    }

    public void setGymCards(String gymCards) {
        this.gymCards = gymCards;
    }

    public String getGymSplit() {
        return gymSplit;
    }

    public void setGymSplit(String gymSplit) {
        this.gymSplit = gymSplit;
    }

    public String getGymMinutes() {
        return gymMinutes;
    }

    public void setGymMinutes(String gymMinutes) {
        this.gymMinutes = gymMinutes;
    }

    public String getGymFocus() {
        return gymFocus;
    }

    public void setGymFocus(String gymFocus) {
        this.gymFocus = gymFocus;
    }

    public String getGymExperience() {
        return gymExperience;
    }

    public void setGymExperience(String gymExperience) {
        this.gymExperience = gymExperience;
    }

    public String getGymPlace() {
        return gymPlace;
    }

    public void setGymPlace(String gymPlace) {
        this.gymPlace = gymPlace;
    }

    public String getGymPreferences() {
        return gymPreferences;
    }

    public void setGymPreferences(String gymPreferences) {
        this.gymPreferences = gymPreferences;
    }

    public boolean isGymCalendar() {
        return gymCalendar;
    }

    public void setGymCalendar(boolean gymCalendar) {
        this.gymCalendar = gymCalendar;
    }
}
