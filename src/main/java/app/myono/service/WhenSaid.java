package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Quando è stata detta una cosa, come lo dice Java al modello (27/11): «today at 07:40», «yesterday at 21:40», «3 days ago at
 * 08:10», nel fuso dell'atleta. Il modello non deriva un giorno da un istante UTC (la regola di {@code AthleteMoment}): il
 * check-up di ieri arrivava come «2026-11-26T06:40:00Z» accanto a «CHECK-UP TODAY: no», e si leggeva come di stamattina.
 * Per il check-up e i dolori passati, con lo stesso giorno di riferimento del resto del prompt.
 */
final class WhenSaid {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private WhenSaid() {
    }

    static String of(Instant at, LocalDate today, ZoneId zone) {
        ZonedDateTime local = at.atZone(zone);
        long days = ChronoUnit.DAYS.between(local.toLocalDate(), today);
        String day = days <= 0 ? "today" : days == 1 ? "yesterday" : days + " days ago";
        return day + " at " + TIME.format(local);
    }
}
