package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlannedSession;
import app.myono.model.SessionKind;
import app.myono.model.SkipReason;
import app.myono.model.SportType;

/**
 * Quello che le ultime settimane dicono di come l'atleta si allena.
 *
 * <p>Chiesto così: <i>«dovrebbe sapere che io corro e faccio palestra in giorni diversi»</i>. Se non
 * l'ha detto, lo dice lo storico - e deve dirlo solo quando ne ha abbastanza, e solo dalle sedute
 * fatte: quelle scritte da un programma dicono cosa pensava il programma, non l'atleta.
 */
class WeekHabitsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 23);

    private static PlannedSession done(SportType sport, LocalDate day) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, null, null, null, null);
        session.fulfilledBy(UUID.randomUUID());
        return session;
    }

    private static PlannedSession skipped(LocalDate day, SkipReason why) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.RUNNING, day, null, null, null, null, null);
        session.skip(why);
        return session;
    }

    /** Sei settimane: corsa il martedì e il giovedì, palestra il lunedì e il venerdì. */
    private static List<PlannedSession> sixWeeksApart() {
        List<PlannedSession> rows = new ArrayList<>();
        LocalDate monday = TODAY.minusWeeks(6).with(DayOfWeek.MONDAY);
        for (int week = 0; week < 6; week++) {
            LocalDate m = monday.plusWeeks(week);
            rows.add(done(SportType.STRENGTH, m));
            rows.add(done(SportType.RUNNING, m.plusDays(1)));
            rows.add(done(SportType.RUNNING, m.plusDays(3)));
            rows.add(done(SportType.STRENGTH, m.plusDays(4)));
        }
        return rows;
    }

    @Test
    @DisplayName("in sei settimane mai corsa e palestra nello stesso giorno: separate, imparato")
    void neverTogetherMeansApart() {
        WeekHabits.Learned learned = WeekHabits.learn(sixWeeksApart(), TODAY);
        assertThat(learned.apart()).isTrue();
        assertThat(learned.sharedDays()).isZero();
        assertThat(WeekHabits.habits(null, EnumSet.noneOf(DayOfWeek.class), learned).runAndGymApart())
                .as("imparato, vale come regola").isTrue();
    }

    @Test
    @DisplayName("quello che ha scelto vince sullo storico, in tutte e due le direzioni")
    void whatTheySaidWins() {
        WeekHabits.Learned learned = WeekHabits.learn(sixWeeksApart(), TODAY);
        assertThat(WeekHabits.habits(false, EnumSet.noneOf(DayOfWeek.class), learned).runAndGymApart())
                .isFalse();
        WeekRearranger.Habits nothing = WeekHabits.habits(null, EnumSet.noneOf(DayOfWeek.class),
                WeekHabits.Learned.nothing());
        assertThat(nothing.runAndGymApart()).as("senza storico non si inventa una regola").isFalse();
        assertThat(nothing.preferApart()).as("ma si consiglia").isTrue();
    }

    @Test
    @DisplayName("una settimana di storia non basta per parlare: servono quattro corse e tre palestre")
    void tooLittleHistorySaysNothing() {
        List<PlannedSession> rows = sixWeeksApart().subList(0, 4);
        assertThat(WeekHabits.learn(rows, TODAY).apart()).isNull();
    }

    @Test
    @DisplayName("le sedute scritte e non fatte non insegnano niente sulla separazione")
    void onlyWhatWasDoneCounts() {
        List<PlannedSession> rows = new ArrayList<>();
        for (int week = 1; week <= 6; week++) {
            LocalDate day = TODAY.minusWeeks(week);
            PlannedSession run = new PlannedSession(ATHLETE);
            run.describe(SportType.RUNNING, day, null, null, null, null, null);
            PlannedSession gym = new PlannedSession(ATHLETE);
            gym.describe(SportType.STRENGTH, day, null, null, null, null, null);
            rows.add(run);
            rows.add(gym);
        }
        assertThat(WeekHabits.learn(rows, TODAY).apart()).isNull();
    }

    @Test
    @DisplayName("tre mercoledì saltati per un imprevisto in sei settimane: un giorno che salta spesso")
    void aDayThatKeepsFailing() {
        LocalDate wednesday = TODAY.with(DayOfWeek.WEDNESDAY);
        List<PlannedSession> rows = List.of(
                skipped(wednesday.minusWeeks(1), SkipReason.UNEXPECTED),
                skipped(wednesday.minusWeeks(2), null),
                skipped(wednesday.minusWeeks(4), SkipReason.OTHER),
                skipped(TODAY.with(DayOfWeek.FRIDAY).minusWeeks(1), SkipReason.INJURED),
                skipped(TODAY.with(DayOfWeek.FRIDAY).minusWeeks(2), SkipReason.INJURED),
                skipped(TODAY.with(DayOfWeek.FRIDAY).minusWeeks(3), SkipReason.CHOSE_NOT_TO));
        assertThat(WeekHabits.learn(rows, TODAY).oftenSkipped())
                .as("il venerdì no: l'infortunio è il corpo, e «ho deciso» è una scelta")
                .containsExactly(DayOfWeek.WEDNESDAY);
    }

    /**
     * Il tipo di seduta: i nomi che il codice scrive sono quelli che il vincolo accetta.
     *
     * <p>La forma di {@code WhatKindOfAthleteTest}: tutto ciò che apre un database si salta dove il
     * database non c'è, quindi un nome che il vincolo rifiuta sarebbe un 500 al primo programma
     * salvato, visto solo in produzione.
     */
    @Test
    @DisplayName("ogni SessionKind è un valore che chk_planned_session_kind accetta, e viceversa")
    void theEnumAndTheConstraintAgree() throws IOException {
        String migration = Files.readString(
                Path.of("src/main/resources/db/migration/V106__the_week_can_be_rearranged.sql"),
                StandardCharsets.UTF_8);
        Matcher constraint = Pattern.compile("(?is)chk_planned_session_kind\\s+CHECK\\s*\\("
                + "[^)]*session_kind\\s+IN\\s*\\(([^)]*)\\)").matcher(migration);
        assertThat(constraint.find()).isTrue();
        List<String> accepted = Arrays.stream(constraint.group(1).split(","))
                .map(value -> value.strip().replace("'", "")).toList();
        assertThat(accepted).containsExactlyInAnyOrderElementsOf(
                Arrays.stream(SessionKind.values()).map(Enum::name).toList());
    }
}
