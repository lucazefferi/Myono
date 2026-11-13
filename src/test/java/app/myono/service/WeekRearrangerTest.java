package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.service.WeekRearranger.Ask;
import app.myono.service.WeekRearranger.Change;
import app.myono.service.WeekRearranger.Habits;
import app.myono.service.WeekRearranger.Op;
import app.myono.service.WeekRearranger.Plan;
import app.myono.service.WeekRearranger.Session;

/**
 * La settimana riorganizzata tutta insieme, sulle settimane che l'hanno chiesta.
 *
 * <p>Riportato con tre schermate, il 23/09: <i>«Oggi non riuscirò ad andare a correre per motivi
 * lavorativi»</i>, poi <i>«Domani ho già palestra in programma, puoi rimescolare la mia settimana
 * programmata spostando corsa a domani?»</i> - e il coach ha spostato le ripetute sul giovedì, sopra
 * la palestra. <i>«Dovrebbe sapere che io corro e faccio palestra in giorni diversi e riadattare tutta
 * la settimana.»</i>
 *
 * <p>Le prove dicono le proprietà, non la settimana esatta: quale fra due disposizioni che rispettano
 * tutto sia la migliore è una questione di pesi, e i pesi stanno scritti in {@link WeekRearranger}.
 * Che corsa e palestra non finiscano nello stesso giorno non è una questione di pesi.
 */
class WeekRearrangerTest {

    /** Mercoledì 23 settembre 2026, come nelle schermate. */
    private static final LocalDate MON = LocalDate.of(2026, 9, 21);
    private static final LocalDate TUE = MON.plusDays(1);
    private static final LocalDate WED = MON.plusDays(2);
    private static final LocalDate THU = MON.plusDays(3);
    private static final LocalDate FRI = MON.plusDays(4);
    private static final LocalDate SAT = MON.plusDays(5);
    private static final LocalDate SUN = MON.plusDays(6);

    private static final Habits APART = new Habits(true, false, EnumSet.noneOf(DayOfWeek.class),
            EnumSet.noneOf(DayOfWeek.class));

    /** Chi ha scelto «mai due attività uguali di fila» in «Organizza». */
    private static final Habits NEVER_ALIKE = Habits.none().alikeApart(true);

    private static Session done(SportType sport, SessionKind kind, LocalDate day) {
        return new Session(UUID.randomUUID(), sport, kind, day, null, false);
    }

    private static Session open(SportType sport, SessionKind kind, LocalDate day, String km) {
        return new Session(UUID.randomUUID(), sport, kind, day,
                km == null ? null : new BigDecimal(km), true);
    }

    private final Session gymTue = done(SportType.STRENGTH, SessionKind.STRENGTH, TUE);
    private final Session walkTue = done(SportType.WALKING, null, TUE);
    private final Session quality = open(SportType.RUNNING, SessionKind.QUALITY, WED, "8");
    private final Session gymThu = open(SportType.STRENGTH, SessionKind.STRENGTH, THU, null);
    private final Session easyFri = open(SportType.RUNNING, SessionKind.EASY_RUN, FRI, "6");
    private final Session gymSat = open(SportType.STRENGTH, SessionKind.STRENGTH, SAT, null);
    private final Session walkSat = open(SportType.WALKING, null, SAT, "2");
    private final Session longSun = open(SportType.RUNNING, SessionKind.LONG_RUN, SUN, "14");

    private List<Session> theWeek() {
        return List.of(gymTue, walkTue, quality, gymThu, easyFri, gymSat, walkSat, longSun);
    }

    /** Dove finisce ogni seduta, dopo i cambiamenti. Quelle saltate non ci sono. */
    private static Map<LocalDate, List<Session>> after(List<Session> week, Plan plan) {
        List<Session> result = new ArrayList<>();
        for (Session session : week) {
            Change change = plan.changes().stream()
                    .filter(c -> c.session().id().equals(session.id()) && c.op() != Op.SHORTEN)
                    .findFirst().orElse(null);
            if (change == null) {
                result.add(session);
            } else if (change.op() == Op.MOVE) {
                result.add(new Session(session.id(), session.sport(), session.kind(), change.to(),
                        session.km(), session.open()));
            }
        }
        return result.stream().collect(Collectors.groupingBy(Session::day));
    }

    @Test
    @DisplayName("mercoledì non può, le ripetute a giovedì: la palestra di giovedì non resta lì")
    void theRunDoesNotLandOnTheGym() {
        Plan plan = WeekRearranger.rearrange(theWeek(), List.of(), APART,
                new Ask(WED, SUN, Set.of(WED), quality.id(), THU));

        assertThat(plan.found()).isTrue();
        Map<LocalDate, List<Session>> week = after(theWeek(), plan);
        assertThat(week.get(THU)).extracting(Session::id).contains(quality.id());
        week.forEach((day, sessions) -> assertThat(
                sessions.stream().anyMatch(s -> s.sport() == SportType.RUNNING)
                        && sessions.stream().anyMatch(s -> s.sport() == SportType.STRENGTH))
                .as("corsa e palestra nello stesso giorno, il %s", day).isFalse());
        assertThat(week.getOrDefault(WED, List.of())).as("mercoledì non può").isEmpty();
        assertThat(week.get(SUN)).extracting(Session::id).as("il lungo resta").contains(longSun.id());
        assertThat(plan.changes()).filteredOn(c -> c.op() == Op.DROP)
                .extracting(c -> c.session().id())
                .as("le ripetute non saltano").doesNotContain(quality.id());
    }

    @Test
    @DisplayName("una seduta da 90′ non va su un giorno da 60′ (i minuti detti a parole; fino al 13/11 anche quelli degli orari)")
    void aSessionGoesWhereItFits() {
        // Mercoledì non può; il circuito del giovedì dura 90 minuti, e giovedì ne ha 60, venerdì 120. Fino al 13/11 era una
        // palestra: dal 13/11 la palestra resta nel suo giorno, con il consiglio degli esercizi principali (sotto).
        Session circuit = new Session(UUID.randomUUID(), SportType.HYROX, SessionKind.METCON, THU, null, true, null, 90);
        Session run = new Session(UUID.randomUUID(), SportType.RUNNING, SessionKind.EASY_RUN, WED, new BigDecimal("6"),
                true, null, 45);
        List<Session> week = List.of(run, circuit);

        Plan plan = WeekRearranger.rearrange(week, List.of(), Habits.none(),
                new Ask(WED, SUN, Set.of(WED), null, null, Map.of(THU, 60, FRI, 120, SAT, 60, SUN, 60)));

        assertThat(plan.found()).isTrue();
        Map<LocalDate, List<Session>> after = after(week, plan);
        assertThat(after.getOrDefault(THU, List.of())).extracting(Session::id)
                .as("90 minuti non stanno nei 60 di giovedì").doesNotContain(circuit.id());
        assertThat(after.getOrDefault(FRI, List.of())).extracting(Session::id).contains(circuit.id());
    }

    @Test
    @DisplayName("nel suo giorno con meno tempo il lento diventa breve e la palestra resta; il lungo va dove c'è il tempo")
    void aShortDayKeepsWhatCanBeShorter() {
        // Luca, 13/11: «Se ti dice venerdì ho mezz'ora, il coach deve dire: in mezz'ora posso metterti solo una corsa breve [...]
        // le schede che hai in programma sono più lunghe, fai solo gli esercizi principali».
        Session easy = new Session(UUID.randomUUID(), SportType.RUNNING, SessionKind.EASY_RUN, THU, new BigDecimal("6"),
                true, null, 40);
        Session gym = new Session(UUID.randomUUID(), SportType.STRENGTH, SessionKind.STRENGTH, FRI, null, true, null, 60);
        Session longRun = new Session(UUID.randomUUID(), SportType.RUNNING, SessionKind.LONG_RUN, SAT, new BigDecimal("18"),
                true, null, 110);
        List<Session> week = List.of(easy, gym, longRun);

        Plan plan = WeekRearranger.rearrange(week, List.of(), Habits.none(),
                new Ask(WED, SUN, Set.of(), null, null, Map.of(THU, 30, FRI, 30, SAT, 60)));

        assertThat(plan.changes()).filteredOn(c -> c.session().id().equals(easy.id()))
                .extracting(c -> c.op() + " " + c.to() + " " + c.km()).as("6 km in 40′ stanno in mezz'ora come 4")
                .containsExactly("SHORTEN null 4");
        assertThat(plan.changes()).as("la palestra non si tocca").noneMatch(c -> c.session().id().equals(gym.id()));
        assertThat(plan.changes()).filteredOn(c -> c.session().id().equals(longRun.id())).extracting(Change::op)
                .as("il lungo non si accorcia da solo").containsExactly(WeekRearranger.Op.MOVE);
    }

    @Test
    @DisplayName("due sedute nello stesso giorno ci stanno se ci stanno insieme: 45′ e 60′ non vanno in un giorno da 90′")
    void twoSessionsFitTogetherOrNot() {
        // Mercoledì non può, e l'unico altro giorno è giovedì, da 90 minuti, con la palestra da 60: il lento da 45 da solo ci
        // starebbe, con la palestra no (29/10, la settimana del piano negli orari: il sabato con lungo e palestra).
        Session gym = new Session(UUID.randomUUID(), SportType.STRENGTH, SessionKind.STRENGTH, THU, null, true, null, 60);
        Session run = new Session(UUID.randomUUID(), SportType.RUNNING, SessionKind.EASY_RUN, WED, new BigDecimal("6"),
                true, null, 45);
        Habits together = new Habits(false, false, java.util.EnumSet.noneOf(java.time.DayOfWeek.class),
                java.util.EnumSet.noneOf(java.time.DayOfWeek.class));

        Plan plan = WeekRearranger.rearrange(List.of(run, gym), List.of(), together,
                new Ask(WED, SUN, Set.of(WED, FRI, SAT, SUN), null, null, Map.of(THU, 90)));

        assertThat(plan.changes()).extracting(c -> c.op() + " " + c.session().id())
                .as("105 minuti non stanno nei 90 di giovedì: il lento salta").containsExactly("DROP " + run.id());
    }

    @Test
    @DisplayName("senza la regola detta, corsa e palestra insieme sono sconsigliate ma possibili")
    void withoutTheRuleItIsOnlyAdvice() {
        Plan plan = WeekRearranger.rearrange(theWeek(), List.of(), Habits.none(),
                new Ask(WED, SUN, Set.of(WED), quality.id(), THU));
        assertThat(plan.found()).isTrue();
        assertThat(after(theWeek(), plan).get(THU)).extracting(Session::id).contains(quality.id());
    }

    @Test
    @DisplayName("una settimana che non ha niente di storto non cambia")
    void aWeekThatIsFineIsLeftAlone() {
        Plan plan = WeekRearranger.rearrange(theWeek(), List.of(), APART,
                new Ask(WED, SUN, Set.of(), null, null));
        assertThat(plan.changesNothing()).isTrue();
    }

    @Test
    @DisplayName("mai due giorni duri di fila, se c'è un altro posto: il lungo non va il giorno dopo le ripetute")
    void noTwoHardDaysInARow() {
        Session q = open(SportType.RUNNING, SessionKind.QUALITY, WED, "8");
        Session l = open(SportType.RUNNING, SessionKind.LONG_RUN, SAT, "16");
        Session e = open(SportType.RUNNING, SessionKind.EASY_RUN, FRI, "6");
        List<Session> week = List.of(q, e, l);
        // Mercoledì salta: le ripetute non possono andare a venerdì prima del lungo di sabato.
        Plan plan = WeekRearranger.rearrange(week, List.of(), APART,
                new Ask(WED, SUN, Set.of(WED), null, null));
        Map<LocalDate, List<Session>> after = after(week, plan);
        LocalDate qualityDay = after.entrySet().stream()
                .filter(en -> en.getValue().stream().anyMatch(s -> s.id().equals(q.id())))
                .map(Map.Entry::getKey).findFirst().orElseThrow();
        assertThat(qualityDay).isNotIn(FRI, SUN).isNotEqualTo(SAT);
        assertThat(plan.compromises()).isEmpty();
    }

    @Test
    @DisplayName("quello che salta per primo è la camminata, poi il lento; le ripetute mai")
    void theCheapestGoesFirst() {
        // Restano due giorni per quattro sedute, due al giorno al massimo e corsa/palestra separate.
        Session q = open(SportType.RUNNING, SessionKind.QUALITY, FRI, "8");
        Session g = open(SportType.STRENGTH, SessionKind.STRENGTH, SAT, null);
        Session e = open(SportType.RUNNING, SessionKind.EASY_RUN, SAT, "6");
        Session w = open(SportType.WALKING, null, SUN, "3");
        List<Session> week = List.of(q, g, e, w);
        Plan plan = WeekRearranger.rearrange(week, List.of(), APART,
                new Ask(FRI, SUN, Set.of(SUN), null, null));
        assertThat(plan.changes()).filteredOn(c -> c.op() == Op.DROP)
                .extracting(c -> c.session().id())
                .doesNotContain(q.id());
    }

    @Test
    @DisplayName("le ripetute senza un posto vanno alla settimana dopo, al posto di un lento")
    void qualityWithNoRoomIsCarried() {
        Session q = open(SportType.RUNNING, SessionKind.QUALITY, SAT, "8");
        Session l = open(SportType.RUNNING, SessionKind.LONG_RUN, SUN, "16");
        Session nextEasy = open(SportType.RUNNING, SessionKind.EASY_RUN, SUN.plusDays(2), "6");
        // Sabato non può: le ripetute resterebbero solo domenica, insieme al lungo.
        Plan plan = WeekRearranger.rearrange(List.of(q, l), List.of(nextEasy), APART,
                new Ask(SAT, SUN, Set.of(SAT), null, null));
        assertThat(plan.changes()).anySatisfy(c -> {
            assertThat(c.op()).isEqualTo(Op.CARRY);
            assertThat(c.session().id()).isEqualTo(q.id());
            assertThat(c.to()).isEqualTo(nextEasy.day());
        });
        assertThat(plan.changes()).anySatisfy(c -> {
            assertThat(c.op()).isEqualTo(Op.DROP);
            assertThat(c.session().id()).isEqualTo(nextEasy.id());
        });
    }

    @Test
    @DisplayName("un lento spostato al giorno prima delle ripetute si accorcia")
    void anEasyRunBeforeAHardDayIsShortened() {
        Session e = open(SportType.RUNNING, SessionKind.EASY_RUN, WED, "9");
        Session q = open(SportType.RUNNING, SessionKind.QUALITY, FRI, "8");
        Plan plan = WeekRearranger.rearrange(List.of(e, q), List.of(), APART,
                new Ask(WED, SUN, Set.of(WED), e.id(), THU));
        assertThat(plan.changes()).anySatisfy(c -> {
            assertThat(c.op()).isEqualTo(Op.SHORTEN);
            assertThat(c.km()).isEqualByComparingTo("6");
        });
    }

    @Test
    @DisplayName("i giorni in cui non si allena mai restano vuoti, e quelli saltati spesso si evitano")
    void neverDaysAndOftenSkippedDays() {
        Habits habits = new Habits(true, false, EnumSet.of(DayOfWeek.FRIDAY),
                EnumSet.of(DayOfWeek.THURSDAY));
        Session q = open(SportType.RUNNING, SessionKind.QUALITY, WED, "8");
        Session s = open(SportType.STRENGTH, SessionKind.STRENGTH, SAT, null);
        List<Session> week = List.of(q, s);
        Plan plan = WeekRearranger.rearrange(week, List.of(), habits,
                new Ask(WED, SUN, Set.of(WED), null, null));
        Map<LocalDate, List<Session>> after = after(week, plan);
        assertThat(after.getOrDefault(FRI, List.of())).isEmpty();
        assertThat(after.getOrDefault(THU, List.of())).as("giovedì salta spesso").isEmpty();
    }

    @Test
    @DisplayName("il giorno chiesto e' occupato dalla palestra per chi le tiene separate: si dice, non si forza")
    void anImpossibleAskSaysSo() {
        Session gymToday = done(SportType.STRENGTH, SessionKind.STRENGTH, THU);
        Session q = open(SportType.RUNNING, SessionKind.QUALITY, WED, "8");
        Plan plan = WeekRearranger.rearrange(List.of(gymToday, q), List.of(), APART,
                new Ask(WED, SUN, Set.of(WED), q.id(), THU));
        assertThat(plan.found()).isFalse();
    }

    @Test
    @DisplayName("il tipo di una seduta scritta a mano: ripetute dalla nota, lungo se e' decisamente la piu' lunga")
    void theKindIsReadWhenNobodyWroteIt() {
        assertThat(WeekRearranger.kindOf(null, SportType.RUNNING, "6×1000 m @ 4:15", new BigDecimal("10"),
                null)).isEqualTo(SessionKind.QUALITY);
        assertThat(WeekRearranger.kindOf(null, SportType.RUNNING, null, new BigDecimal("18"),
                new BigDecimal("8"))).isEqualTo(SessionKind.LONG_RUN);
        assertThat(WeekRearranger.kindOf(null, SportType.RUNNING, null, new BigDecimal("10"),
                new BigDecimal("9"))).isEqualTo(SessionKind.EASY_RUN);
        assertThat(WeekRearranger.kindOf(null, SportType.STRENGTH, null, null, null))
                .isEqualTo(SessionKind.STRENGTH);
        assertThat(WeekRearranger.kindOf(SessionKind.LONG_RUN, SportType.RUNNING, null,
                new BigDecimal("5"), null)).as("quello scritto vince").isEqualTo(SessionKind.LONG_RUN);
        assertThat(WeekRearranger.kindOf(null, SportType.WALKING, null, null, null)).isNull();
    }

    @Test
    @DisplayName("una gara segnata domenica: niente ci arriva da un altro giorno, nemmeno chiesto; quello che c'era resta")
    void nothingLandsOnARaceDay() {
        // Luca, 30/10: «Domenica ho una gara fissata non deve propormi di spostare altri allenamenti in quel giorno».
        Session gym = open(SportType.STRENGTH, SessionKind.STRENGTH, SAT, null);
        Session shakeOut = open(SportType.RUNNING, SessionKind.EASY_RUN, SUN, "3");
        List<Session> week = List.of(gym, shakeOut);
        Ask saturdayGone = new Ask(FRI, SUN, Set.of(SAT), null, null, Map.of(), Set.of(SUN));

        Plan plan = WeekRearranger.rearrange(week, List.of(), Habits.none(), saturdayGone);
        assertThat(plan.changes()).as("la palestra lascia sabato, ma non per domenica")
                .anyMatch(c -> c.session().equals(gym))
                .noneMatch(c -> c.op() == Op.MOVE && SUN.equals(c.to()));
        assertThat(plan.changes()).as("il lento che stava già sulla domenica resta").noneMatch(c -> c.session().equals(shakeOut));

        Plan asked = WeekRearranger.rearrange(week, List.of(), Habits.none(),
                new Ask(FRI, SUN, Set.of(), gym.id(), SUN, Map.of(), Set.of(SUN)));
        assertThat(asked.changes()).as("«mettila domenica» con la gara domenica: non ci va")
                .noneMatch(c -> c.op() == Op.MOVE && SUN.equals(c.to()));
    }

    @Test
    @DisplayName("chi ha scelto «mai»: la palestra spostata non finisce accanto a un'altra palestra")
    void neverTwoAlikeInARow() {
        // Luca, 30/10: «Mai mettere due attività consecutive se non lo specifico io». L'anteprima metteva la palestra di
        // martedì sulla domenica, dietro a quella di sabato.
        Session gymMon = open(SportType.STRENGTH, SessionKind.STRENGTH, MON, null);
        Session gymTue2 = open(SportType.STRENGTH, SessionKind.STRENGTH, TUE, null);
        Session gymSat2 = open(SportType.STRENGTH, SessionKind.STRENGTH, SAT, null);
        List<Session> week = List.of(gymMon, gymTue2, gymSat2);

        Plan plan = WeekRearranger.rearrange(week, List.of(), NEVER_ALIKE,
                new Ask(MON, SUN, Set.of(TUE, WED, THU), null, null));
        assertThat(plan.changes()).anyMatch(c -> c.session().equals(gymTue2));
        Map<LocalDate, List<Session>> placed = after(week, plan);
        for (LocalDate day = MON; day.isBefore(SUN); day = day.plusDays(1)) {
            assertThat(placed.getOrDefault(day, List.of()).stream().anyMatch(Session::isGym)
                    && placed.getOrDefault(day.plusDays(1), List.of()).stream().anyMatch(Session::isGym))
                    .as("due palestre di fila, %s e il giorno dopo", day).isFalse();
        }

        Plan asked = WeekRearranger.rearrange(week, List.of(), NEVER_ALIKE,
                new Ask(MON, SUN, Set.of(TUE, WED, THU), gymTue2.id(), SUN));
        assertThat(asked.changes()).as("chiesta domenica dall'atleta: ci va")
                .anyMatch(c -> c.session().equals(gymTue2) && c.op() == Op.MOVE && SUN.equals(c.to()));
    }

    @Test
    @DisplayName("due corse di fila scritte dal piano si separano dove c'è un giorno libero, e niente salta")
    void thePlansPairsAreSeparated() {
        // Luca, 30/10, alla domanda se le regole valgono anche per le sedute che il piano ha già scritto così: «Regole anche
        // sul piano».
        Session runThu = open(SportType.RUNNING, SessionKind.EASY_RUN, THU, "6");
        Session runFri = open(SportType.RUNNING, SessionKind.EASY_RUN, FRI, "8");
        Session runSat = open(SportType.RUNNING, SessionKind.EASY_RUN, SAT, "5");
        List<Session> week = List.of(runThu, runFri, runSat);

        Plan plan = WeekRearranger.rearrange(week, List.of(), NEVER_ALIKE, new Ask(MON, SUN, Set.of(SUN), null, null));
        assertThat(plan.changes()).as("niente salta per questa regola").noneMatch(c -> c.op() == Op.DROP);
        Map<LocalDate, List<Session>> placed = after(week, plan);
        for (LocalDate day = MON; day.isBefore(SUN); day = day.plusDays(1)) {
            assertThat(placed.getOrDefault(day, List.of()).stream().anyMatch(Session::isRun)
                    && placed.getOrDefault(day.plusDays(1), List.of()).stream().anyMatch(Session::isRun))
                    .as("due corse di fila, %s e il giorno dopo", day).isFalse();
        }
    }

    @Test
    @DisplayName("senza un giorno libero due corse restano vicine: cinque corse in sette giorni non perdono una corsa")
    void withoutRoomTheyStay() {
        List<Session> week = List.of(open(SportType.RUNNING, SessionKind.EASY_RUN, MON, "6"),
                open(SportType.RUNNING, SessionKind.EASY_RUN, TUE, "6"),
                open(SportType.RUNNING, SessionKind.QUALITY, THU, "8"),
                open(SportType.RUNNING, SessionKind.EASY_RUN, FRI, "6"),
                open(SportType.RUNNING, SessionKind.LONG_RUN, SAT, "16"));

        Plan plan = WeekRearranger.rearrange(week, List.of(), NEVER_ALIKE, new Ask(MON, SUN, Set.of(), null, null));
        assertThat(plan.found()).isTrue();
        assertThat(plan.changes()).noneMatch(c -> c.op() == Op.DROP);
    }

    @Test
    @DisplayName("due corse di fila che l'atleta ha chiesto lì restano lì")
    void whatTheAthleteAskedStays() {
        Session runThu = open(SportType.RUNNING, SessionKind.EASY_RUN, THU, "6");
        Session runFri = open(SportType.RUNNING, SessionKind.EASY_RUN, FRI, "8");

        Plan plan = WeekRearranger.rearrange(List.of(runThu, runFri), List.of(), NEVER_ALIKE,
                new Ask(MON, SUN, Set.of(), runFri.id(), FRI));
        assertThat(plan.changes()).isEmpty();
    }

    @Test
    @DisplayName("il giorno dopo una gara niente che pesi sulle gambe, nemmeno quello che il programma aveva messo lì")
    void notTheDayAfterARace() {
        // Luca, 30/10, con la gara della domenica prima e la corsa del lunedì: «Faccio una gara di corsa, avrò già le gambe
        // rotte».
        LocalDate sundayBefore = MON.minusDays(1);
        Session runMon = open(SportType.RUNNING, SessionKind.EASY_RUN, MON, "8");
        Ask afterTheRace = new Ask(MON, SUN, Set.of(), Map.of(), Map.of(), Map.of(sundayBefore, SportType.RUNNING));

        Plan plan = WeekRearranger.rearrange(List.of(runMon), List.of(), Habits.none(), afterTheRace);
        assertThat(plan.changes()).as("la corsa lascia il lunedì").anyMatch(c -> c.session().equals(runMon)
                && (c.op() == Op.DROP || (c.op() == Op.MOVE && !MON.equals(c.to()))));
        // Davide, 30/10: «corsa, trail running, bicicletta, nuoto e palestra (se presenti esercizi di gambe nella scheda)
        // pesano sulle gambe», e poi «Hyrox, OCR, CrossFit pesano sulle gambe» - anche con una scheda senza gambe pesanti.
        for (Session legs : List.of(open(SportType.SWIMMING, null, MON, null), open(SportType.CYCLING, null, MON, null),
                open(SportType.TRAIL, null, MON, "8"), gym(MON, true), gym(MON, null),
                new Session(UUID.randomUUID(), SportType.HYROX, SessionKind.METCON, MON, null, true, false),
                open(SportType.OCR, null, MON, null), open(SportType.CROSSFIT, null, MON, null))) {
            assertThat(WeekRearranger.rearrange(List.of(legs), List.of(), Habits.none(), afterTheRace).changes())
                    .as("%s %s pesa sulle gambe, e lascia il lunedì", legs.sport(), legs.heavyLegs())
                    .anyMatch(c -> c.session().equals(legs));
        }
        for (Session light : List.of(gym(MON, false), open(SportType.WALKING, null, MON, "3"))) {
            assertThat(WeekRearranger.rearrange(List.of(light), List.of(), Habits.none(), afterTheRace).changes())
                    .as("%s senza gambe resta", light.sport()).isEmpty();
        }

        Plan asked = WeekRearranger.rearrange(List.of(runMon), List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(), Map.of(runMon.id(), MON), Map.of(), Map.of(sundayBefore, SportType.RUNNING)));
        assertThat(asked.changes()).as("«la corsa lunedì la voglio»: resta").isEmpty();

        Plan noSport = WeekRearranger.rearrange(List.of(runMon), List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(), Map.of(), Map.of(), Set.of(sundayBefore)));
        assertThat(noSport.changes()).as("una gara senza sport (è facoltativo) vale come una gara di corsa")
                .anyMatch(c -> c.session().equals(runMon));
    }

    @Test
    @DisplayName("senza la scelta due attività uguali di fila si possono: sette corse in sette giorni restano dove sono")
    void withoutTheChoiceAWeekHoldsSeven() {
        // Davide, 30/10: «se utente non ha selezionato di non mettere due attività consecutive una settimana può reggerne 7».
        List<Session> seven = new ArrayList<>();
        for (LocalDate day = MON; !day.isAfter(SUN); day = day.plusDays(1)) {
            seven.add(open(SportType.RUNNING, SessionKind.EASY_RUN, day, "6"));
        }
        assertThat(WeekRearranger.rearrange(seven, List.of(), Habits.none(), new Ask(MON, SUN, Set.of(), null, null))
                .changes()).isEmpty();

        // Le tre corse di fila del piano restano dove sono, anche con la domenica libera.
        Session runThu = open(SportType.RUNNING, SessionKind.EASY_RUN, THU, "6");
        Session runFri = open(SportType.RUNNING, SessionKind.EASY_RUN, FRI, "8");
        Session runSat = open(SportType.RUNNING, SessionKind.EASY_RUN, SAT, "5");
        assertThat(WeekRearranger.rearrange(List.of(runThu, runFri, runSat), List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(), null, null)).changes()).isEmpty();

        // E la palestra che lascia martedì va nel giorno libero più vicino, giovedì, anche accanto a quella di mercoledì.
        Session gymMon = open(SportType.STRENGTH, SessionKind.STRENGTH, MON, null);
        Session gymTue2 = open(SportType.STRENGTH, SessionKind.STRENGTH, TUE, null);
        Session gymWed = open(SportType.STRENGTH, SessionKind.STRENGTH, WED, null);
        Plan plan = WeekRearranger.rearrange(List.of(gymMon, gymTue2, gymWed), List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(TUE), null, null));
        assertThat(plan.changes()).as("giovedì, accanto a mercoledì")
                .anyMatch(c -> c.session().equals(gymTue2) && c.op() == Op.MOVE && THU.equals(c.to()));
        assertThat(WeekRearranger.rearrange(List.of(gymMon, gymTue2, gymWed), List.of(), NEVER_ALIKE,
                new Ask(MON, SUN, Set.of(TUE), null, null)).changes()).as("con «mai» no")
                .noneMatch(c -> c.op() == Op.MOVE && THU.equals(c.to()));
    }

    @Test
    @DisplayName("la vigilia di una gara niente di duro della sua disciplina: si sposta o salta, salvo che l'atleta la voglia lì")
    void notTheEveOfARace() {
        // Davide, 30/10: «Vigilia di gara sempre non consigliare allenamento della stessa disciplina, se è presente
        // consigliare di spostarlo o diminuire intensità o annullarlo».
        Session runSat = open(SportType.RUNNING, SessionKind.QUALITY, SAT, "6");
        Ask raceOnSunday = new Ask(MON, SUN, Set.of(), Map.of(), Map.of(), Map.of(SUN, SportType.RUNNING));

        Plan plan = WeekRearranger.rearrange(List.of(runSat), List.of(), Habits.none(), raceOnSunday);
        assertThat(plan.changes()).as("le ripetute lasciano il sabato").anyMatch(c -> c.session().equals(runSat)
                && (c.op() == Op.DROP || (c.op() == Op.MOVE && !SAT.equals(c.to()))));
        assertThat(WeekRearranger.rearrange(List.of(gym(SAT, true)), List.of(), Habits.none(), raceOnSunday).changes())
                .as("la palestra non è la disciplina della gara, e la vigilia resta").isEmpty();

        Plan asked = WeekRearranger.rearrange(List.of(runSat), List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(), Map.of(runSat.id(), SAT), Map.of(), Map.of(SUN, SportType.RUNNING)));
        assertThat(asked.changes()).as("«la corsa sabato la voglio»: resta").isEmpty();

        Session runThu = open(SportType.RUNNING, SessionKind.EASY_RUN, THU, "6");
        Plan moved = WeekRearranger.rearrange(List.of(runThu), List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(THU, FRI), Map.of(), Map.of(), Map.of(SUN, SportType.RUNNING)));
        assertThat(moved.changes()).as("una corsa spostata non arriva sulla vigilia, nemmeno facile")
                .noneMatch(c -> c.op() == Op.MOVE && SAT.equals(c.to()));
    }

    @Test
    @DisplayName("la corsa facile della vigilia resta e diventa una sgambata: al più 4 km, e al più 20 minuti dove si sa")
    void theEveKeepsAShakeout() {
        // Davide, 30/10: «diminuire intensità». I numeri li propone Claude (02/11, Luca: «Proponi valori, Davide rivede»).
        Ask raceOnSunday = new Ask(MON, SUN, Set.of(), Map.of(), Map.of(), Map.of(SUN, SportType.RUNNING));
        Session easy = open(SportType.RUNNING, SessionKind.EASY_RUN, SAT, "8");

        Plan plan = WeekRearranger.rearrange(List.of(easy), List.of(), Habits.none(), raceOnSunday);
        assertThat(plan.changes()).singleElement().satisfies(c -> {
            assertThat(c.op()).isEqualTo(Op.SHORTEN);
            assertThat(c.km()).isEqualByComparingTo("4");
        });
        assertThat(plan.eveShakeouts()).containsExactly(easy.id());

        Session timed = new Session(UUID.randomUUID(), SportType.RUNNING, SessionKind.EASY_RUN, SAT, new BigDecimal("6"),
                true, null, 36, null);
        assertThat(WeekRearranger.rearrange(List.of(timed), List.of(), Habits.none(), raceOnSunday).changes())
                .as("6 km in 36 minuti: in 20 minuti sono 3").singleElement()
                .satisfies(c -> assertThat(c.km()).isEqualByComparingTo("3"));

        Session already = open(SportType.RUNNING, SessionKind.EASY_RUN, SAT, "3");
        assertThat(WeekRearranger.rearrange(List.of(already), List.of(), Habits.none(), raceOnSunday).changes())
                .as("già corta: resta com'è").isEmpty();
        assertThat(WeekRearranger.rearrange(List.of(easy), List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(), Map.of(easy.id(), SAT), Map.of(), Map.of(SUN, SportType.RUNNING))).changes())
                .as("«la corsa sabato la voglio»: com'è").isEmpty();
        assertThat(WeekRearranger.rearrange(List.of(easy), List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(), Map.of(), Map.of(), Map.of(SUN, SportType.SWIMMING))).changes())
                .as("la vigilia di una gara di nuoto la corsa non cambia").isEmpty();
    }

    @Test
    @DisplayName("la sgambata vale per ogni disciplina facile: il nuoto e la bici della vigilia, al più 20 minuti o il loro tetto")
    void theEveShakeoutIsForEveryDiscipline() {
        // Luca, 02/11: «Sgambata vale anche per altre discipline». I tetti senza durata li rivede Davide.
        Session swim = new Session(UUID.randomUUID(), SportType.SWIMMING, null, SAT, new BigDecimal("2.5"), true, null,
                null, null);
        Ask swimRace = new Ask(MON, SUN, Set.of(), Map.of(), Map.of(), Map.of(SUN, SportType.SWIMMING));
        Plan swimPlan = WeekRearranger.rearrange(List.of(swim), List.of(), Habits.none(), swimRace);
        assertThat(swimPlan.changes()).as("2,5 km a nuoto senza durata: il tetto del nuoto").singleElement()
                .satisfies(c -> assertThat(c.km()).isEqualByComparingTo("1"));
        assertThat(swimPlan.eveShakeouts()).containsExactly(swim.id());

        Session timedSwim = new Session(UUID.randomUUID(), SportType.SWIMMING, null, SAT, new BigDecimal("1.5"), true,
                null, 40, null);
        assertThat(WeekRearranger.rearrange(List.of(timedSwim), List.of(), Habits.none(), swimRace).changes())
                .as("1,5 km in 40 minuti: in 20 minuti sono 0,7").singleElement()
                .satisfies(c -> assertThat(c.km()).isEqualByComparingTo("0.7"));

        Session ride = new Session(UUID.randomUUID(), SportType.CYCLING, null, SAT, new BigDecimal("40"), true, null, 90,
                null);
        assertThat(WeekRearranger.rearrange(List.of(ride), List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(), Map.of(), Map.of(), Map.of(SUN, SportType.CYCLING))).changes())
                .as("40 km in 90 minuti: in 20 minuti sono 8").singleElement()
                .satisfies(c -> assertThat(c.km()).isEqualByComparingTo("8"));
    }

    @Test
    @DisplayName("due sedute nello stesso giorno solo con il permesso: di base una salta; con il sì si affiancano")
    void twoOnADayOnlyWhenAllowed() {
        // Luca, 02/11, con lo screenshot di «Riorganizza»: palestra lunedì, mercoledì e venerdì, corsa martedì, giovedì e
        // sabato, e martedì-giovedì no. Venerdì e domenica uscivano con corsa e palestra insieme: «non va bene mettere due
        // sedute assieme nello stesso giorno, doveva sacrificarne una».
        List<Session> week = List.of(gym(MON, true), open(SportType.RUNNING, SessionKind.QUALITY, TUE, "8"), gym(WED, true),
                open(SportType.RUNNING, SessionKind.EASY_RUN, THU, "8"), gym(FRI, true),
                open(SportType.RUNNING, SessionKind.LONG_RUN, SAT, "14"));
        Ask ask = new Ask(MON, SUN, Set.of(TUE, WED, THU), Map.of(), Map.of(), Map.of());

        Plan alone = WeekRearranger.rearrange(week, List.of(), Habits.none(), ask);
        assertThat(alone.changes()).as("qualcosa salta").anyMatch(c -> c.op() == Op.DROP);
        assertThat(daysWithTwo(week, alone)).as("nessun giorno con due sedute").isEmpty();

        Plan together = WeekRearranger.rearrange(week, List.of(), Habits.none(), ask.withDoubles(true));
        assertThat(together.changes().stream().filter(c -> c.op() == Op.DROP).count())
                .as("con il sì saltano meno sedute").isLessThan(alone.changes().stream().filter(c -> c.op() == Op.DROP).count());
        assertThat(daysWithTwo(week, together)).isNotEmpty();
    }

    @Test
    @DisplayName("il giorno dopo una seduta fatta: con più discipline la stessa non ci arriva; con una sola si può, ma non dopo una pesante")
    void notTheSameTheDayAfterADoneOne() {
        // Luca, 02/11: «Se la domenica c'è una disciplina o gara completata non deve rimettere stessa disciplina al lunedì
        // dopo», e poi «In caso di piani di allenamento di una sola disciplina è consentito mettere stessa disciplina più giorni
        // consecutivi ma possibilmente non dopo attività pesanti».
        Session sundayRun = done(SportType.RUNNING, SessionKind.EASY_RUN, MON.minusDays(1));
        Session easy = open(SportType.RUNNING, SessionKind.EASY_RUN, TUE, "8");
        Ask tuesdayNo = new Ask(MON, SUN, Set.of(TUE), Map.of(), Map.of(), Map.of()).withDone(Set.of(sundayRun.id()));

        Plan mixed = WeekRearranger.rearrange(List.of(sundayRun, easy, gym(THU, true)), List.of(), Habits.none(), tuesdayNo);
        assertThat(mixed.changes()).as("con la palestra nella settimana, la corsa non va lunedì dopo la corsa di domenica")
                .noneMatch(c -> c.op() == Op.MOVE && MON.equals(c.to()));

        Plan single = WeekRearranger.rearrange(List.of(sundayRun, easy), List.of(), Habits.none(), tuesdayNo);
        assertThat(single.changes()).as("di sola corsa, lunedì si può").anyMatch(c -> c.op() == Op.MOVE && MON.equals(c.to()));

        Session sundayLong = done(SportType.RUNNING, SessionKind.LONG_RUN, MON.minusDays(1));
        Plan afterHard = WeekRearranger.rearrange(List.of(sundayLong, easy), List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(TUE), Map.of(), Map.of(), Map.of()).withDone(Set.of(sundayLong.id())));
        assertThat(afterHard.changes()).as("dopo il lungo fatto, la corsa va in un altro giorno libero")
                .noneMatch(c -> c.op() == Op.MOVE && MON.equals(c.to()));
    }

    /** I giorni che restano con due sedute aperte. */
    private static List<LocalDate> daysWithTwo(List<Session> week, Plan plan) {
        Map<UUID, LocalDate> day = new java.util.HashMap<>();
        week.forEach(s -> day.put(s.id(), s.day()));
        plan.changes().forEach(c -> {
            if (c.op() == Op.DROP) {
                day.remove(c.session().id());
            } else if (c.op() == Op.MOVE) {
                day.put(c.session().id(), c.to());
            }
        });
        return day.values().stream().collect(java.util.stream.Collectors.groupingBy(d -> d, java.util.stream.Collectors.counting()))
                .entrySet().stream().filter(e -> e.getValue() > 1).map(Map.Entry::getKey).toList();
    }

    private static Session gym(LocalDate day, Boolean heavyLegs) {
        return new Session(UUID.randomUUID(), SportType.STRENGTH, SessionKind.STRENGTH, day, null, true, heavyLegs);
    }

    /**
     * Luca, 02/11, con l'anteprima che teneva le tre corse e faceva saltare due palestre su tre: «Non è equilibrato [...] entrambe
     * devono avere lo stesso peso come importanza». Lunedì palestra (oggi, ferma), martedì-giovedì non può, venerdì due ore,
     * sabato e domenica tre: quattro giorni per sei sedute. Saltano una palestra e il lento, e restano due e due.
     */
    @Test
    @DisplayName("una settimana di corsa e palestra con poco posto: saltano una per disciplina, non due palestre")
    void bothDisciplinesLoseTheSameShare() {
        Session gymMon = open(SportType.STRENGTH, SessionKind.STRENGTH, MON, null);
        Session qualityTue = open(SportType.RUNNING, SessionKind.QUALITY, TUE, "9");
        Session gymWed = open(SportType.STRENGTH, SessionKind.STRENGTH, WED, null);
        Session easyThu = open(SportType.RUNNING, SessionKind.EASY_RUN, THU, "6");
        Session gymFri = open(SportType.STRENGTH, SessionKind.STRENGTH, FRI, null);
        Session longSat = open(SportType.RUNNING, SessionKind.LONG_RUN, SAT, "9");
        List<Session> week = List.of(gymMon, qualityTue, gymWed, easyThu, gymFri, longSat);

        Plan plan = WeekRearranger.rearrange(week, List.of(), Habits.none(), new Ask(MON, SUN, Set.of(TUE, WED, THU),
                Map.of(gymMon.id(), MON), Map.of(MON, 120, FRI, 120, SAT, 180, SUN, 180), Map.of()));

        Map<LocalDate, List<Session>> after = after(week, plan);
        long gyms = after.values().stream().flatMap(List::stream).filter(s -> s.sport() == SportType.STRENGTH).count();
        long runs = after.values().stream().flatMap(List::stream).filter(s -> s.sport() == SportType.RUNNING).count();
        assertThat(gyms).as("palestre che restano").isEqualTo(2);
        assertThat(runs).as("corse che restano").isEqualTo(2);
        assertThat(after.values().stream().flatMap(List::stream).map(Session::id))
                .as("il lungo e le ripetute restano: sono le sedute chiave").contains(qualityTue.id(), longSat.id());
    }

    /**
     * Luca, 08/11, in «Sistema la settimana»: <i>«Domenica niente palestra»</i>, e la pagina rispondeva «Non ho capito cosa
     * cambiare». Un giorno senza una disciplina: la palestra se ne va da lì e nessuna ci arriva, e la corsa di quel giorno resta.
     */
    @Test
    @DisplayName("domenica niente palestra: la palestra lascia la domenica, nessuna ci arriva, il lungo resta")
    void aDayWithoutTheGym() {
        Session gymSun = open(SportType.STRENGTH, SessionKind.STRENGTH, SUN, null);
        List<Session> week = List.of(quality, gymThu, easyFri, longSun, gymSun);

        Plan plan = WeekRearranger.rearrange(week, List.of(), Habits.none(),
                new Ask(MON, SUN, Set.of(), Map.of(), Map.of(), Map.of(), Map.of(), true, Set.of(), Map.of())
                        .withOff(Map.of(SUN, Set.of(SportType.STRENGTH))));

        assertThat(plan.found()).isTrue();
        Map<LocalDate, List<Session>> after = after(week, plan);
        assertThat(after.getOrDefault(SUN, List.of())).extracting(Session::sport)
                .as("la domenica senza palestra").doesNotContain(SportType.STRENGTH);
        assertThat(after.getOrDefault(SUN, List.of())).extracting(Session::id).as("il lungo resta").contains(longSun.id());
        assertThat(plan.changes()).filteredOn(c -> c.op() == Op.DROP).extracting(c -> c.session().id())
                .as("la palestra trova un altro giorno").doesNotContain(gymSun.id());
    }
}
