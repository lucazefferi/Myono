package app.hybrx.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Il record scritto a mano, come lo riempie il modulo che lo corregge.
 *
 * <p>Un DTO e non l'entità: quello che la matita apre è un modulo, e un modulo ha bisogno del
 * numero <b>come si scrive</b> — «1:42:07», non 6127 secondi — che è una conversione e non un
 * campo. E un'entità JPA che arriva in una vista è un oggetto ancora attaccato alla sessione, con
 * dentro ogni colonna che la tabella ha.
 *
 * @param typed il numero nel formato in cui si ribatte: un tempo come tempo, un carico come numero
 */
public record RecordMine(UUID id, String label, String typed, LocalDate achievedOn, String note) {
}
