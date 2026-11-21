package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

/**
 * Il lavoro notturno che allunga i piani di schede sceglie i piani con la data di Roma, e poi decide per ognuno con il giorno
 * dell'atleta ({@code SchedulePlanService.topUp}). Va bene per un atleta in ogni fuso finché, quando gira, nessun fuso è già
 * al giorno dopo di Roma: la data di Roma è allora la più avanti di tutte, e i piani che sceglie comprendono quelli di tutti
 * (22/11, guardando agli atleti all'estero). Alle 3:10 di Roma è così: a Sydney e a Kiritimati è lo stesso giorno. Spostato
 * di sera, un piano di Tokyo salterebbe una notte: questa prova lo dice.
 */
class TheNightWindowSeesEveryZoneTest {

    @Test
    @DisplayName("quando il lavoro gira, in nessun fuso del mondo è già il giorno dopo di Roma")
    void noZoneIsAheadOfRomeWhenTheJobRuns() throws Exception {
        Scheduled scheduled = SchedulePlanWindow.class.getMethod("topUpTheWindows").getAnnotation(Scheduled.class);
        String cron = scheduled.cron().replaceAll("^\\$\\{[^:]+:(.*)}$", "$1");
        ZoneId rome = ZoneId.of(scheduled.zone());
        CronExpression when = CronExpression.parse(cron);

        ZonedDateTime run = ZonedDateTime.of(2026, 1, 1, 0, 0, 0, 0, rome);
        for (int night = 0; night < 366; night++) {
            run = when.next(run);
            LocalDate inRome = run.toLocalDate();
            for (String id : ZoneId.getAvailableZoneIds()) {
                LocalDate there = run.withZoneSameInstant(ZoneId.of(id)).toLocalDate();
                assertThat(there).as("%s alle %s di Roma", id, run.toLocalTime()).isBeforeOrEqualTo(inRome);
            }
        }
    }
}
