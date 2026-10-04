package app.hybrx.dto;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;

import app.hybrx.model.GymExperience;
import app.hybrx.model.GymFocus;
import app.hybrx.model.GymPlace;
import app.hybrx.model.GymSplit;

/**
 * Il {@link GymBrief} come lo manda il modulo del builder: stringhe, lette qui una per una.
 *
 * <p>Una classe con i setter come {@link AthleteIntakeForm}, perché la lega Spring; e i nomi cominciano
 * tutti con {@code gym} perché il modulo è lo stesso dell'editor della scheda (nome, esercizi) e delle tre
 * domande: due campi dello stesso modulo non hanno mai lo stesso nome.
 *
 * <p>Niente si fida di quello che arriva: un giorno che non è un giorno si ignora, una durata che non è
 * fra le cinque torna a un'ora, un'opzione sconosciuta torna a «decide Hybrx». I soli rifiuti sono i due
 * che il modello non può aggiustare: nessun giorno, o più giorni delle schede che si possono chiedere.
 */
public class GymBriefForm {

    private List<String> gymDays = new ArrayList<>();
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

    public Read read() {
        List<DayOfWeek> days = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            if (gymDays != null && gymDays.stream().anyMatch(value -> day.name().equalsIgnoreCase(
                    value == null ? "" : value.strip()))) {
                days.add(day);
            }
        }
        if (days.isEmpty()) {
            return new Read(null, "plan.brief.error.noDay");
        }
        if (days.size() > GymBrief.MOST_DAYS) {
            return new Read(null, "plan.brief.error.tooManyDays");
        }
        boolean oneCard = "one".equalsIgnoreCase(gymCards == null ? "" : gymCards.strip());
        return new Read(new GymBrief(days, oneCard, GymSplit.fromId(gymSplit), minutes(gymMinutes),
                GymFocus.fromId(gymFocus), GymExperience.fromId(gymExperience), GymPlace.fromId(gymPlace),
                preferences(gymPreferences)), null);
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

    public List<String> getGymDays() {
        return gymDays;
    }

    public void setGymDays(List<String> gymDays) {
        this.gymDays = gymDays;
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
