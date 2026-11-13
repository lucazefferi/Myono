package app.myono.dto;

import java.util.EnumSet;
import java.util.Set;

import app.myono.model.DailyCheckIn;
import app.myono.model.SorenessArea;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Form boundary for today's five-tap check-up and optional athlete feedback. */
public class DailyCheckInForm {

    @NotNull
    @Min(1)
    @Max(5)
    private Integer sleepQuality;

    @NotNull
    @Min(1)
    @Max(5)
    private Integer fatigueLevel;

    @NotNull
    @Min(1)
    @Max(5)
    private Integer sorenessLevel;

    @NotNull
    @Min(1)
    @Max(5)
    private Integer stressLevel;

    @NotNull
    @Min(1)
    @Max(5)
    private Integer motivationLevel;

    @Size(max = 9)
    private Set<SorenessArea> sorenessAreas = EnumSet.noneOf(SorenessArea.class);

    /**
     * Le parole del giorno. Dal 03/11 non le manda il modulo: sono quelle di «Come stai oggi?» che aspettavano il
     * check-up, e le mette il controller prima di salvare (DailyCheckInController); un valore arrivato dalla richiesta
     * si scrive sopra.
     */
    @Size(max = DailyCheckIn.MAX_FEEDBACK_LENGTH)
    private String feedback;

    public static DailyCheckInForm from(DailyCheckInView view) {
        DailyCheckInForm form = new DailyCheckInForm();
        form.sleepQuality = view.sleepQuality();
        form.fatigueLevel = view.fatigueLevel();
        form.sorenessLevel = view.sorenessLevel();
        form.stressLevel = view.stressLevel();
        form.motivationLevel = view.motivationLevel();
        form.sorenessAreas = view.sorenessAreas().isEmpty()
                ? EnumSet.noneOf(SorenessArea.class)
                : EnumSet.copyOf(view.sorenessAreas());
        form.feedback = view.feedback();
        return form;
    }

    /** No metric is preselected, so this only becomes true after five deliberate choices. */
    public boolean isComplete() {
        return sleepQuality != null
                && fatigueLevel != null
                && sorenessLevel != null
                && stressLevel != null
                && motivationLevel != null;
    }

    public Integer getSleepQuality() {
        return sleepQuality;
    }

    public void setSleepQuality(Integer sleepQuality) {
        this.sleepQuality = sleepQuality;
    }

    public Integer getFatigueLevel() {
        return fatigueLevel;
    }

    public void setFatigueLevel(Integer fatigueLevel) {
        this.fatigueLevel = fatigueLevel;
    }

    public Integer getSorenessLevel() {
        return sorenessLevel;
    }

    public void setSorenessLevel(Integer sorenessLevel) {
        this.sorenessLevel = sorenessLevel;
    }

    public Integer getStressLevel() {
        return stressLevel;
    }

    public void setStressLevel(Integer stressLevel) {
        this.stressLevel = stressLevel;
    }

    public Integer getMotivationLevel() {
        return motivationLevel;
    }

    public void setMotivationLevel(Integer motivationLevel) {
        this.motivationLevel = motivationLevel;
    }

    public Set<SorenessArea> getSorenessAreas() {
        // A view: the service and the page read it, and the form takes a new set only through the setter (13/11, SpotBugs).
        return java.util.Collections.unmodifiableSet(sorenessAreas);
    }

    public void setSorenessAreas(Set<SorenessArea> sorenessAreas) {
        this.sorenessAreas = sorenessAreas == null || sorenessAreas.isEmpty()
                ? EnumSet.noneOf(SorenessArea.class)
                : EnumSet.copyOf(sorenessAreas);
    }

    public String getFeedback() {
        return feedback;
    }

    public void setFeedback(String feedback) {
        this.feedback = feedback;
    }
}
