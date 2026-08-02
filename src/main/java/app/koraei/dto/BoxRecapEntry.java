package app.koraei.dto;

import java.time.Instant;

import app.koraei.model.DashboardBox;

/**
 * One question asked under a dashboard section, as the chat lists it.
 *
 * <p>{@link BoxExchange} is the same pair of sentences for the box that produced them, where the
 * section is implied by where you are standing. Here it is not: the chat shows questions from five
 * different sections in one list, so each carries the section it came from and when it was asked.
 *
 * @param box      the section it was asked under, which becomes the "from Weekly volume" label
 * @param askedAt  when, so the list can be read as a history rather than a pile
 * @param question what the athlete typed, stored verbatim and rendered escaped
 * @param answer   the coach's reply, already through {@code CoachReplyRenderer} — sanitised HTML,
 *                 and the only field here written with th:utext
 */
public record BoxRecapEntry(DashboardBox box, Instant askedAt, String question, String answer) {
}
