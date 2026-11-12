package app.myono.event;

import java.util.UUID;

/**
 * Lo sport di un allenamento già salvato è cambiato (10/10): una scheda eseguita si è unita all'orologio arrivato prima di
 * «Termina» e gli ha dato il suo, o la riga si è ricostruita senza la scheda e ha ripreso quello del dispositivo. Lo
 * ascolta chi lega un allenamento a una seduta in programma ({@code PlannedSessionService}), perché quale seduta chiude
 * dipende dallo sport; {@link ActivityChangedEvent} lo pubblicano le stesse strade per chi guarda i numeri.
 */
public record ActivitySportChanged(UUID userId, UUID activityId) {
}
