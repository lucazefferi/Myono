package app.myono.event;

import java.util.UUID;

/**
 * Un infortunio aperto di cui non si sa ancora ogni quanti giorni chiedere com'è adesso, o di cui l'atleta ha cambiato il
 * nome o la nota (16/11): lo pubblica il giro dei messaggi del coach, e la lettura la fa {@code InjuryCadenceReader} in
 * sottofondo. Solo gli id: il nome si rilegge dalla riga, per atleta.
 */
public record InjuryToRead(UUID userId, UUID injuryId) {
}
