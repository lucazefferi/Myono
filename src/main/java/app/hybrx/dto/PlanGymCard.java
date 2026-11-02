package app.hybrx.dto;

import java.util.UUID;

/**
 * Una scheda di palestra dell'atleta nella domanda del modulo del piano «Vuoi usare le tue schede o crearne di nuove?»
 * (02/11, DA-FARE §65 passo 3): il nome, che scheda è e quanti esercizi, scritti dal server.
 *
 * @param kind      la forma e lo scopo, «Gambe · Forza»; vuoto quando niente nella scheda li dice
 * @param exercises quanti esercizi, «6 esercizi»: il pezzo che a 360 punti se ne va intero
 * @param unread    gli esercizi non ancora letti, che il piano considera pesanti finché non si sa
 */
public record PlanGymCard(UUID id, String name, String kind, String exercises, int unread) {
}
