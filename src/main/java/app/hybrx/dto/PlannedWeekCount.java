package app.hybrx.dto;

import app.hybrx.model.SportType;

/**
 * Le sedute in calendario di una settimana per uno sport: quante, e quante gia' fatte.
 *
 * <p>Fatte vuol dire chiuse da un allenamento ({@code DONE}); una seduta saltata resta fra quelle in
 * calendario e non fra le fatte (Luca, 01/10: «conta come non fatta»).
 */
public record PlannedWeekCount(SportType sport, long total, long done) {
}
