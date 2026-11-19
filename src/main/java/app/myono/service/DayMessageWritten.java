package app.myono.service;

import java.util.UUID;

/**
 * Il buongiorno del coach e' stato scritto in chat (19/11): la home riscrive il suo consiglio insieme, invece di aspettare
 * che l'atleta la apra ({@link DashboardCommentService#onTheDayOpened}). Davide, 19/11: <i>«Non e' possibile che alle 8 del
 * mattino arrivi il messaggio del buongiorno e di conseguenza il consiglio in home non si aggiorni assieme»</i>.
 *
 * @param userId di chi e' il messaggio
 */
public record DayMessageWritten(UUID userId) {
}
