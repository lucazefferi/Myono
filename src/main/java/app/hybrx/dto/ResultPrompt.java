package app.hybrx.dto;

import java.util.UUID;

import app.hybrx.model.AthleteEvent;

/**
 * Una gara finita che aspetta il suo risultato, come la legge una schermata.
 *
 * <p>Un record e non l'entità: {@code LayeredArchitectureTest} vieta alle entità JPA di raggiungere
 * un controller, e la regola esiste perché un'entità in un template è una sessione aperta finché
 * la pagina non ha finito di renderla.
 */
public record ResultPrompt(UUID eventId, String title) {

    public static ResultPrompt of(AthleteEvent event) {
        return new ResultPrompt(event.getId(), event.getTitle());
    }
}
