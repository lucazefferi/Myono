package app.myono.dto;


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
 * torna a «decide Myono». Il solo rifiuto è quello che il modello non può aggiustare: quante volte a settimana, che non
 * è un numero da 1 a 7. Dal 14/10 i giorni non arrivano dal modulo; dal 28/11 li propone il coach che progetta le
 * schede, guardando la settimana ({@code GymDesigner}), e fino ad allora li sceglieva Java dalle volte.
 */
public class GymBriefForm implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    private String gymTimes;
    private String gymCards;
    private String gymSplit;
    private String gymMinutes;
    private String gymFocus;
    private String gymExperience;
    private String gymPlace;
    private String gymPreferences;
    private boolean gymCalendar;
    /** Gli esercizi scelti dal catalogo (04/12): gli id, e accanto i nomi, che servono solo a rimostrarli. */
    private java.util.List<String> gymPicked = new java.util.ArrayList<>();
    private java.util.List<String> gymPickedNames = new java.util.ArrayList<>();
    private boolean gymOnlyPicked;

    /**
     * Il brief letto, o la chiave del rifiuto.
     *
     * @param brief    null quando c'è un rifiuto
     * @param errorKey null quando il brief si può chiedere
     */
    public record Read(GymBrief brief, String errorKey) {
    }

    /** Il brief letto dal modulo: le volte a settimana sono la sola cosa che si deve aver detto. */
    public Read read() {
        Integer times = times(gymTimes);
        if (times == null) {
            return new Read(null, "plan.brief.error.noTimes");
        }
        boolean oneCard = "one".equalsIgnoreCase(gymCards == null ? "" : gymCards.strip());
        return new Read(new GymBrief(times, oneCard, GymSplit.fromId(gymSplit), minutes(gymMinutes),
                GymFocus.fromId(gymFocus), GymExperience.fromId(gymExperience), GymPlace.fromId(gymPlace),
                preferences(gymPreferences), false, gymPicked, gymOnlyPicked), null);
    }

    /**
     * Gli esercizi scelti, per rimostrarli dopo un rifiuto: l'id e il nome, a coppie, al più {@link GymBrief#MOST_PICKED};
     * un nome che manca o troppo lungo diventa l'id. Il nome è solo da leggere: il server usa l'id.
     */
    public java.util.List<String[]> pickedRows() {
        java.util.List<String[]> rows = new java.util.ArrayList<>();
        for (int i = 0; i < gymPicked.size() && rows.size() < GymBrief.MOST_PICKED; i++) {
            String id = gymPicked.get(i);
            if (id == null || !app.myono.service.ExerciseCatalog.ID.matcher(id).matches()) {
                continue;
            }
            String name = i < gymPickedNames.size() ? gymPickedNames.get(i) : null;
            rows.add(new String[] {id, name == null || name.isBlank() || name.length() > TextLimits.PLAN_NAME ? id : name});
        }
        return rows;
    }

    /** Il più lungo nome di una scelta della palestra («coach_decides», «home_dumbbells») con un margine. */
    private static final int CHOICE = 32;

    /**
     * Il modulo di «Nuovo piano» (30/11): gli stessi campi del builder, letti dalla mappa dei campi del modulo, che li manda
     * accanto ai suoi. Null quando il modulo non li ha mandati - «Uso le mie», o la parte della palestra spenta -: decide
     * Myono, come prima.
     */
    public static GymBriefForm from(java.util.Map<String, String> fields) {
        if (fields == null || !fields.containsKey("gymFocus")) {
            return null;
        }
        // Tagliati prima di finire nella sessione (il modulo torna con un rifiuto): le scelte sono nomi corti, le parole hanno
        // la loro misura. Il limite del browser lo scrive chi manda.
        GymBriefForm form = new GymBriefForm();
        form.setGymSplit(TextLimits.clip(fields.get("gymSplit"), CHOICE));
        form.setGymMinutes(TextLimits.clip(fields.get("gymMinutes"), CHOICE));
        form.setGymFocus(TextLimits.clip(fields.get("gymFocus"), CHOICE));
        form.setGymExperience(TextLimits.clip(fields.get("gymExperience"), CHOICE));
        form.setGymPlace(TextLimits.clip(fields.get("gymPlace"), CHOICE));
        form.setGymPreferences(TextLimits.clip(fields.get("gymPreferences"), TextLimits.GYM_PREFERENCES));
        return form;
    }

    /**
     * Il modulo di nuovo, dalle scelte lette ({@link #readForAPlan}): un rifiuto di un piano già proposto rimette in «Nuovo
     * piano» le risposte della palestra. Null senza scelte («Uso le mie»).
     */
    public static GymBriefForm of(GymBrief asked) {
        if (asked == null) {
            return null;
        }
        GymBriefForm form = new GymBriefForm();
        form.setGymSplit(asked.split() == null ? null : asked.split().id());
        form.setGymMinutes(Integer.toString(asked.minutes()));
        form.setGymFocus(asked.focus() == null ? null : asked.focus().id());
        form.setGymExperience(asked.experience() == null ? null : asked.experience().id());
        form.setGymPlace(asked.place() == null ? null : asked.place().id());
        form.setGymPreferences(asked.words());
        return form;
    }

    /**
     * Le scelte per le palestre di un piano: le volte non si chiedono (le dice il piano, e {@link GymBrief#forThePlan} le
     * mette), una scheda per volta, e un'opzione sconosciuta torna a «decide Myono» come in {@link #read}.
     */
    public GymBrief readForAPlan() {
        return new GymBrief(1, false, GymSplit.fromId(gymSplit), minutes(gymMinutes), GymFocus.fromId(gymFocus),
                GymExperience.fromId(gymExperience), GymPlace.fromId(gymPlace), preferences(gymPreferences), true);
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

    public java.util.List<String> getGymPicked() {
        return java.util.Collections.unmodifiableList(gymPicked);
    }

    public void setGymPicked(java.util.List<String> gymPicked) {
        this.gymPicked = gymPicked == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(gymPicked);
    }

    public java.util.List<String> getGymPickedNames() {
        return java.util.Collections.unmodifiableList(gymPickedNames);
    }

    public void setGymPickedNames(java.util.List<String> gymPickedNames) {
        this.gymPickedNames = gymPickedNames == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(gymPickedNames);
    }

    public boolean isGymOnlyPicked() {
        return gymOnlyPicked;
    }

    public void setGymOnlyPicked(boolean gymOnlyPicked) {
        this.gymOnlyPicked = gymOnlyPicked;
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
