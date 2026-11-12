package app.myono.dto;

import java.util.UUID;

import app.myono.model.SportType;

/**
 * Un'attivita' di corsa o di trail che si esegue con le ripetute dal vivo (lotto 2, 12/10): la scheda, il suo nome, lo
 * sport e i passi ({@link RunSteps}). La legge la pagina dal vivo, e «Esegui» per sapere se mandarci.
 */
public record LiveIntervals(UUID planId, String name, SportType sport, RunSteps steps) {
}
