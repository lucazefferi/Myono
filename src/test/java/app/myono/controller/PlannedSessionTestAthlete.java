package app.myono.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import app.myono.dto.AthleteNow;

/** L'atleta di oggi per le prove di Attività programmate: il foglio «Ripianifica» dice la settimana di oggi (30/10). */
final class PlannedSessionTestAthlete {

    private PlannedSessionTestAthlete() {
    }

    static CurrentAthlete today() {
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 10, 30),
                LocalTime.of(9, 0)));
        return athlete;
    }
}
