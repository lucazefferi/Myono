package app.myono.service;

import java.util.UUID;

/**
 * Una scheda a blocchi e' stata salvata (DA-FARE §37 L4, decisione 2 dell'08/10: «modificare una scheda cambia le sedute
 * future non fatte»). La pubblica {@link TrainingPlanService}, che non conosce i piani; la ascolta
 * {@link SchedulePlanService}, che riscrive il piano di schede che la usa. Un evento e non una chiamata: il servizio
 * delle schede non dipende da quello dei piani, che dipende da lui.
 */
public record ScheduleSaved(UUID userId, UUID planId) {
}
