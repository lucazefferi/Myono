package app.myono.dto;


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
 * <p>Niente si fida di quello che arriva: una durata che non è fra quelle offerte torna a un'ora, un'opzione sconosciuta
 * torna a «decide Myono». Il solo rifiuto è quello che il modello non può aggiustare: quante volte a settimana, che non
 * è un numero da 1 a 7. Dal 14/10 i giorni non arrivano dal modulo; dal 28/11 li propone il coach che progetta le
 * schede, guardando la settimana ({@code GymDesigner}), e fino ad allora li sceglieva Java dalle volte.
 */
public class GymBriefForm implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    private String gymTimes;
    private String gymCards;
    private java.util.List<String> gymMuscles = new java.util.ArrayList<>();
    private String gymSplit;
    private String gymMinutes;
    private String gymFocus;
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
        return new Read(new GymBrief(times, oneCard, GymSplit.fromId(gymSplit), minutes(),
                GymFocus.fromId(gymFocus), GymPlace.fromId(gymPlace),
                preferences(gymPreferences), false, gymPicked, gymOnlyPicked, java.util.List.of(), null, shape().muscles(), null), null);
    }

    /** What «Come vuoi le schede?» was answered (01/01), to read it and to show it again: null is «Scegli tu, Myono». */
    public PlanShape shape() {
        GymSplit split = GymSplit.fromId(gymSplit);
        return PlanShape.NONE.lifting(CatalogExercise.Muscle.named(gymMuscles), GymBrief.minutesFrom(gymMinutes),
                split == GymSplit.COACH_DECIDES ? null : split);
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

    /** Un numero da 1 a 7, o null. */
    private static Integer times(String raw) {
        if (raw == null || !raw.strip().matches("[1-9]")) {
            return null;
        }
        int times = Integer.parseInt(raw.strip());
        return times <= GymBrief.MOST_DAYS ? times : null;
    }

    private int minutes() {
        Integer asked = GymBrief.minutesFrom(gymMinutes);
        return asked == null ? GymBrief.DEFAULT_MINUTES : asked;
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

    public java.util.List<String> getGymMuscles() {
        return java.util.Collections.unmodifiableList(gymMuscles);
    }

    public void setGymMuscles(java.util.List<String> gymMuscles) {
        this.gymMuscles = gymMuscles == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(gymMuscles);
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
