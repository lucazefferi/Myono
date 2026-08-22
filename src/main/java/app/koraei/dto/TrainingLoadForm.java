package app.koraei.dto;

import java.util.ArrayList;
import java.util.List;

import app.koraei.model.SportType;

import jakarta.validation.Valid;

/**
 * What the athlete trains and how many times a week, as the "ask for a week" form carries it.
 *
 * <p>The same two answers the goals page takes, asked again inside the request that needs them. That
 * is not duplication for its own sake: the coach's proposal is bounded by the disciplines an athlete
 * has declared, so somebody who has never opened the goals page can press the button and be handed
 * an empty week with nothing on screen explaining why. Asking here, on the form that spends the
 * interaction, is what makes the button work the first time it is pressed.
 *
 * <p>Its own small form rather than {@link GoalsForm}, which also carries the goals themselves and
 * the target weight: this request has no business writing a marathon.
 *
 * <p>Every sport is present whether or not it is ticked, for the same reason as everywhere else in
 * this application — a browser sends nothing for an unticked checkbox, so without a row per sport
 * there is no telling "cleared it" from "never saw it", and indexed binding needs the same list out
 * and back.
 */
public class TrainingLoadForm {

    @Valid
    private List<DisciplineChoice> disciplines = new ArrayList<>();

    public TrainingLoadForm() {
    }

    /** Every selectable sport, with the athlete's own already ticked and filled in. */
    public static TrainingLoadForm of(List<AthleteDiscipline> chosen) {
        TrainingLoadForm form = new TrainingLoadForm();
        for (SportType sport : SportType.declarable()) {
            DisciplineChoice row = new DisciplineChoice(sport);
            chosen.stream().filter(stored -> stored.sport() == sport).findFirst()
                    .ifPresent(stored -> {
                        row.setSelected(true);
                        row.setWeeklyKm(stored.weeklyKm());
                        row.setWeeklySessions(stored.weeklySessions());
                    });
            form.disciplines.add(row);
        }
        return form;
    }

    /** The ticked rows, ready to store. */
    public List<AthleteDiscipline> selectedDisciplines() {
        return disciplines.stream()
                .map(DisciplineChoice::toDiscipline)
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    public List<DisciplineChoice> getDisciplines() {
        return disciplines;
    }

    public void setDisciplines(List<DisciplineChoice> disciplines) {
        this.disciplines = disciplines;
    }
}
