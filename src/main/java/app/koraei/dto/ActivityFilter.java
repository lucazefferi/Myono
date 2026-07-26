package app.koraei.dto;

import java.time.LocalDate;

/**
 * Optional filters for the activity list (RF-07).
 *
 * <p>Every field may be null, meaning "no restriction". Note the absence of a user id: the tenant
 * is never part of a filter the client can send, it is always resolved server-side (spec §7.6).
 *
 * @param sportType a sport code such as {@code RUNNING}, or null for all sports
 * @param from      earliest start date, inclusive
 * @param to        latest start date, inclusive
 */
public record ActivityFilter(String sportType, LocalDate from, LocalDate to) {

    /** No filtering at all. */
    public static ActivityFilter none() {
        return new ActivityFilter(null, null, null);
    }

    public boolean isEmpty() {
        return sportType == null && from == null && to == null;
    }
}
