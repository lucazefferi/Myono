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

    /**
     * Anything that has changed since the last time, in the athlete's own words.
     *
     * <p>This replaces the three intake questions on this form, and the reason is what the three
     * are for: goals, injuries and food conditions are the athlete's standing situation, answered
     * once when the goals are set and true until they change. Asking them again every time a week
     * is planned is asking somebody to retype what the application already knows — "non ha senso
     * ripetere ogni volta le tre domande" — and a form that does that gets filled in with a full
     * stop.
     *
     * <p>What actually changes week to week is everything else: a fracture that has healed but
     * still aches, two days when they cannot train. One box, with an example under it so it is
     * clear what kind of thing belongs in it.
     *
     * <p>Not stored: it is about this week, and next week it would be wrong. The three standing
     * answers are stored, and both reach the model — one as who the athlete is, this as what is
     * happening right now.
     */
    private String news;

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
                        if (stored.sameDayAs() != null) {
                            row.setSameDayAs(stored.sameDayAs().id());
                        }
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

    public String getNews() {
        return news;
    }

    public void setNews(String news) {
        this.news = news;
    }

    public List<DisciplineChoice> getDisciplines() {
        return disciplines;
    }

    public void setDisciplines(List<DisciplineChoice> disciplines) {
        this.disciplines = disciplines;
    }
}
