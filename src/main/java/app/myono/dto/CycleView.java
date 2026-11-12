package app.myono.dto;

import app.myono.model.RaceGoal;

/**
 * Il blocco di preparazione come lo vede una pagina.
 *
 * <p>Esiste perché {@code MacroCycle} è un'entità JPA e le entità non escono dal server:
 * {@code LayeredArchitectureTest} lo impone, e il motivo è scritto lì — niente caricamenti pigri a
 * metà rendering, e nessun template in grado di leggere un campo che non gli riguarda. La regola ha
 * fermato la prima stesura di questa pagina, che passava il ciclo al modello così com'era.
 *
 * <p>Porta anche {@code raceLabel} già formattata. La data si scrive in Java come ogni altra data di
 * questa applicazione: il template non conosce nessun formato, e la stessa data non può uscire in due
 * modi diversi da due pagine.
 */
public record CycleView(
        RaceGoal goal,
        String raceLabel) {

    /** La chiave nel bundle per il nome della gara. */
    public String goalKey() {
        return goal.messageSuffix();
    }
}
