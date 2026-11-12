package app.myono.dto;

import java.time.LocalDate;

/**
 * Optional filters for the activity list (RF-07).
 *
 * <p>Every field may be null, meaning "no restriction". Note the absence of a user id: the tenant
 * is never part of a filter the client can send, it is always resolved server-side (spec §7.6).
 *
 * @param sportType a sport code such as {@code RUNNING}, or null for all sports
 * @param from      earliest start date, inclusive, in {@code zone}
 * @param to        latest start date, inclusive, in {@code zone}
 * @param zone      whose days {@code from} and {@code to} are - the athlete's. Null only when there
 *                  are no dates. The days used to be read at midnight UTC, and a run at half past
 *                  midnight in Rome was the day before (scan, giro 3, S-165).
 */
public record ActivityFilter(String sportType, LocalDate from, LocalDate to, java.time.ZoneId zone) {

    /** No filtering at all. */
    public static ActivityFilter none() {
        return new ActivityFilter(null, null, null, null);
    }
}
