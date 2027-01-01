package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.DisciplineMix;
import app.myono.dto.GymDays;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.repository.MacroCycleCardRepository;
import app.myono.repository.MacroCycleDayRepository;
import app.myono.repository.TrainingPlanRepository;

/**
 * <b>Le schede dell'atleta in un piano scritto da Myono</b> (V193, `docs/lavoro/DA-FARE.md` §65 passo 3), su PostgreSQL: le
 * righe di {@code macro_cycle_cards} nell'ordine spuntato, le sedute del calendario con la scheda e il piano, la risposta a
 * «Due attività uguali di fila» scritta dove la scrive «Organizza», una scheda usata da un piano aperto che non si elimina, e
 * le schede di un altro atleta o troppe che non entrano.
 */
@SpringBootTest
@RequiresDocker
class TheAthletesCardsInAPlanIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private TrainingPlanRepository schedules;
    @Autowired private MacroCycleCardRepository planCards;
    @Autowired private MacroCycleDayRepository weekDays;
    @Autowired private PlanBookService book;
    @Autowired private TrainingPlanService library;

    private UUID aGym(UUID athlete, String name) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> schedules.save(new TrainingPlan(id, athlete, name)));
        return id;
    }

    private UUID aRun(UUID athlete) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> schedules.save(new TrainingPlan(id, athlete, "Lento",
                SportType.RUNNING)));
        return id;
    }

    private static PlanBookService.Request runAndGym(List<UUID> cards, Boolean alike) {
        return runAndGym(new PlanBookService.Gym(alike == null ? null : alike ? "si" : "mai", null, new GymDays(null, null, cards)));
    }

    private static PlanBookService.Request runAndGym(PlanBookService.Gym gym) {
        return new PlanBookService.Request(EnumSet.of(PlanPurpose.IMPROVE_SPORT), null, SportType.RUNNING, null, 6, null,
                null, null, null, null, (short) 4, null, null, false, Set.of(), PlanBookService.Choice.ASK,
                DisciplineMix.read("RUNNING:2,STRENGTH:2"), gym);
    }

    @Autowired private StrengthTestCard testCard;
    @Autowired private PlanProposals proposals;
    @Autowired private ExerciseReader reader;

    /**
     * La proposta del piano (06/11, Davide: <i>«in questa fase lui ha già creato e inserito il piano, no»</i>): la stessa
     * creazione, annullata. Niente resta nel database - né il piano, né le sedute, né la scheda del test - e le sedute che
     * mostra sono quelle che la conferma scrive.
     */
    @Test
    @DisplayName("la proposta non scrive niente, e mostra le stesse sedute che la conferma mette in calendario")
    void theProposalWritesNothingAndShowsWhatTheConfirmationWrites() {
        UUID athlete = ItUsers.insert(jdbc, "plan-proposal");
        UUID legs = aGym(athlete, "Gambe");
        String counts = """
                SELECT (SELECT count(*) FROM planned_sessions WHERE user_id = ?) || '/'
                    || (SELECT count(*) FROM macro_cycles WHERE user_id = ?) || '/'
                    || (SELECT count(*) FROM training_plans WHERE user_id = ?)""";
        String before = jdbc.queryForObject(counts, String.class, athlete, athlete, athlete);

        PlanProposals.Proposal proposal = proposals.propose(athlete, runAndGym(List.of(legs), null), null,
                java.util.Locale.ITALIAN);

        assertThat(proposal.created()).isTrue();
        assertThat(proposal.plan()).isNotNull();
        assertThat(proposal.weeks()).hasSize(6);
        assertThat(gymsOf(proposal)).as("«Scelte io le schede palestra e non me le mostra» (Davide, 28/12)")
                .extracting(app.myono.dto.ProposedWeek.Session::detail).contains("Gambe");
        assertThat(gymsOf(proposal)).filteredOn(one -> "Gambe".equals(one.detail()))
                .as("il tocco la apre, e la durata è della scheda: non la dice Myono")
                .allSatisfy(one -> assertThat(one.card()).isNotNull()).allSatisfy(one -> assertThat(one.minutes()).isNull());
        assertThat(proposal.weeks()).as("una settimana di scarico c'è, e non lo sono tutte")
                .anyMatch(app.myono.dto.PlanWeek::lighter).anyMatch(week -> !week.lighter());
        assertThat(proposal.weeks().get(0).sessions()).filteredOn(one -> one.sport() == SportType.RUNNING)
                .as("ogni corsa dice il suo numero").isNotEmpty().allMatch(one -> one.amount() != null);
        assertThat(jdbc.queryForObject(counts, String.class, athlete, athlete, athlete))
                .as("piani, sedute e schede come prima").isEqualTo(before);

        var confirmed = book.create(athlete, runAndGym(List.of(legs), null));
        long shown = proposal.weeks().stream().mapToLong(week -> week.sessions().size()).sum();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ?", Long.class,
                confirmed.planId())).as("le sedute della proposta").isEqualTo(shown);

        // The week it shows (28/12): seven days from a Monday, and in each the sports the yes writes on that very day.
        assertThat(proposal.week().days()).extracting(day -> day.on().getDayOfWeek()).containsExactly(java.time.DayOfWeek.values());
        for (app.myono.dto.ProposedWeek.Day day : proposal.week().days()) {
            assertThat(day.sessions().stream().map(one -> one.sport().name()).sorted().toList()).as(day.on().toString())
                    .isEqualTo(jdbc.queryForList("SELECT sport_type FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ? "
                            + "ORDER BY sport_type", String.class, confirmed.planId(), day.on()));
        }
        assertThat(proposal.week().sessions()).filteredOn(one -> one.sport() == SportType.RUNNING).as("una corsa si apre: sui suoi blocchi, o su come si fa")
                .isNotEmpty().allSatisfy(one -> assertThat(one.opens()).isTrue())
                .allSatisfy(one -> assertThat(one.amount()).isNotNull());
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * A sport written by hand beside the gym (01/01): it has its sessions with its name, what it loads comes from the reading of
     * that name, and a football written by hand counts as one of them, where a yoga does not.
     */
    @Test
    @DisplayName("calcio e palestra: le sedute hanno il nome, mai gambe pesanti il giorno prima, e solo un calcio scritto a mano conta")
    void aSportWrittenByHandIsInTheWeek() {
        UUID athlete = ItUsers.insert(jdbc, "plan-own-sport");
        jdbc.update("""
                INSERT INTO named_sport_loads (user_id, name_key, recognised, lower_load, upper_load, core_load, hard, effort)
                VALUES (?, 'calcio', true, 'MODERATE', 'LIGHT', 'LIGHT', true, 'VIGOROUS')""", athlete);
        LocalDate monday = LocalDate.now().with(java.time.DayOfWeek.MONDAY).plusWeeks(2);
        for (String name : List.of("calcio", "Yoga")) {
            jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, sport_name, planned_on, status) VALUES (?, ?, 'OTHER', ?, ?, 'PLANNED')",
                    UUID.randomUUID(), athlete, name, "Yoga".equals(name) ? monday.plusDays(2) : monday.plusDays(1));
        }
        var asked = new PlanBookService.Request(EnumSet.of(PlanPurpose.IMPROVE_SPORT), null, SportType.STRENGTH, "Calcio", 6, null,
                null, null, null, null, (short) 5, null, null, false, Set.of(), PlanBookService.Choice.ASK,
                DisciplineMix.read("STRENGTH:3,OTHER:2"), PlanBookService.Gym.NONE);
        List<app.myono.dto.PlanWeek> weeks = proposals.propose(athlete, asked, null, java.util.Locale.ITALIAN).weeks();
        int fullest = weeks.stream().filter(week -> !week.lighter()).mapToInt(app.myono.dto.PlanWeek::minutes).max().orElseThrow();
        assertThat(weeks).filteredOn(app.myono.dto.PlanWeek::lighter).as("una settimana di scarico, col suo test di forza, è più bassa")
                .isNotEmpty().allMatch(week -> week.minutes() < fullest);
        var made = book.create(athlete, asked);
        String ours = "SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND sport_type = 'OTHER' AND sport_name = 'Calcio' "
                + "AND planned_on BETWEEN ? AND ?";
        assertThat(jdbc.queryForObject(ours, Long.class, made.planId(), monday, monday.plusDays(6))).as("una è già scritta a mano").isEqualTo(1);
        assertThat(jdbc.queryForObject(ours, Long.class, made.planId(), monday.plusWeeks(1), monday.plusWeeks(1).plusDays(6))).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT hard FROM planned_sessions WHERE macro_cycle_id = ? AND sport_type = 'OTHER'", Boolean.class, made.planId()))
                .as("dura, come la dice la lettura").containsOnly(true);
        assertThat(jdbc.queryForObject("SELECT sport_name || '/' || discipline || '/' || discipline_mix FROM macro_cycles WHERE id = ?", String.class, made.planId()))
                .isEqualTo("Calcio/STRENGTH/STRENGTH:3,OTHER:2");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * Myono's gym cards are the first thing of the proposal (23/12, Luca: <i>«le cose principali sono le schede che ora sono in
     * basso»</i>): they are saved and put in the plan inside the transaction that is rolled back, so the proposal says on which
     * day each one falls, the calendar calls the sessions by their names, and the yes writes the same.
     */
    @Test
    @DisplayName("le schede di Myono nella proposta: il giorno, i muscoli e i nomi del calendario; niente resta, e il sì scrive lo stesso")
    void myonosCardsAreInTheProposal() {
        UUID athlete = ItUsers.insert(jdbc, "plan-proposal-myono");
        var draft = app.myono.dto.GymDraft.of(List.of(aCard("Gambe e tirata", "Squat con bilanciere", "Leg curl seduto"),
                aCard("Parte alta", "Panca piana con bilanciere", "Pulley basso")));
        String counts = """
                SELECT (SELECT count(*) FROM planned_sessions WHERE user_id = ?) || '/'
                    || (SELECT count(*) FROM macro_cycles WHERE user_id = ?) || '/'
                    || (SELECT count(*) FROM training_plans WHERE user_id = ?)""";
        String before = jdbc.queryForObject(counts, String.class, athlete, athlete, athlete);

        PlanBookService.Request asked = runAndGym(new PlanBookService.Gym(null,
                new app.myono.dto.GymBrief(2, false, null, 45, null, null, null, true), null));
        PlanProposals.Proposal proposal = proposals.propose(athlete, asked, draft, java.util.Locale.ITALIAN);

        assertThat(jdbc.queryForObject(counts, String.class, athlete, athlete, athlete))
                .as("piani, sedute e schede come prima").isEqualTo(before);
        assertThat(gymsOf(proposal)).extracting(app.myono.dto.ProposedWeek.Session::detail)
                .containsExactlyInAnyOrder("Gambe e tirata", "Parte alta");
        assertThat(gymsOf(proposal)).allSatisfy(gym -> assertThat(gym.card().exercises()).as(gym.detail()).hasSize(2));
        assertThat(proposal.week().hasGymWithoutCard()).isFalse();
        assertThat(gymsOf(proposal)).extracting(app.myono.dto.ProposedWeek.Session::minutes).as("quanto dura la scheda chiesta").containsOnly(45);
        assertThat(gymsOf(proposals.propose(athlete, asked, null, java.util.Locale.ITALIAN)))
                .as("senza scheda lo dicono le parole, e il loro numero è un altro («60 min» e «65'» sulla stessa riga)")
                .isNotEmpty().allSatisfy(gym -> assertThat(gym.how()).containsPattern("\\d+['′]")).allSatisfy(gym -> assertThat(gym.minutes()).isNull());
        assertThat(proposal.weeks().stream().flatMap(week -> week.sessions().stream()).map(app.myono.dto.ProposedWeek.Session::detail))
                .contains("Gambe e tirata", "Parte alta");

        var confirmed = book.create(athlete, runAndGym(List.of(), null));
        proposals.writeCards(athlete, confirmed.planId(), asked, draft);
        for (app.myono.dto.ProposedWeek.Day day : proposal.week().days()) {
            for (app.myono.dto.ProposedWeek.Session gym : day.sessions().stream().filter(one -> one.card() != null).toList()) {
                assertThat(daysOf(confirmed.planId(), gym.detail())).as(gym.detail()).contains(day.on());
            }
        }
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * What a card loads decides its day, and it was read on another thread after the save: the proposal, which is rolled back,
     * never knew it, and the yes knew it when that thread was faster (28/12, seen on a red run: Monday in the proposal,
     * Tuesday in the plan). Here the reading always wins the race.
     */
    @Test
    @DisplayName("la lettura degli esercizi finita prima del sì non sposta le schede dai giorni della proposta")
    void theReadingOfTheExercisesMovesNoCard() {
        UUID athlete = ItUsers.insert(jdbc, "plan-proposal-reading");
        var draft = app.myono.dto.GymDraft.of(List.of(aCard("Gambe e tirata", "Squat con bilanciere", "Leg curl seduto"),
                aCard("Parte alta", "Panca piana con bilanciere", "Pulley basso")));
        PlanProposals.Proposal proposal = proposals.propose(athlete, runAndGym(List.of(), null), draft, java.util.Locale.ITALIAN);

        var confirmed = book.create(athlete, runAndGym(List.of(), null));
        List<UUID> saved = builder.saveForAPlan(athlete, draft);
        theExercisesAreRead(athlete);
        book.attachMyonoCards(athlete, confirmed.planId(), saved, List.of());

        for (String card : List.of("Gambe e tirata", "Parte alta")) {
            assertThat(daysOf(confirmed.planId(), card)).as(card + " nei giorni della proposta").isEqualTo(daysShown(proposal, card));
        }
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /** The gym sessions of the week the proposal shows. */
    private static List<app.myono.dto.ProposedWeek.Session> gymsOf(PlanProposals.Proposal proposal) {
        return proposal.week().sessions().stream().filter(one -> one.sport() == SportType.STRENGTH).toList();
    }

    /** Waits for the reading that starts after the save, and helps it: whoever arrives while it runs comes back at once. */
    private void theExercisesAreRead(UUID athlete) {
        for (int turn = 0; turn < 100; turn++) {
            reader.readPending(athlete);
            if (jdbc.queryForObject("""
                    SELECT count(*) FROM training_plan_exercises e JOIN training_plans c ON c.id = e.plan_id
                     WHERE c.user_id = ? AND e.muscle_load IS NULL""", Long.class, athlete) == 0) {
                return;
            }
            java.util.concurrent.locks.LockSupport.parkNanos(20_000_000);
        }
        throw new AssertionError("the exercises were not read");
    }

    /** The days a card falls on, in a written plan. */
    private List<LocalDate> daysOf(UUID plan, String card) {
        return jdbc.queryForList("""
                SELECT s.planned_on FROM planned_sessions s JOIN training_plans c ON c.id = s.plan_id
                 WHERE s.macro_cycle_id = ? AND c.name = ? ORDER BY s.planned_on
                """, LocalDate.class, plan, card);
    }

    /** The same, as the weeks of a proposal say them. */
    private static List<LocalDate> daysShown(PlanProposals.Proposal proposal, String card) {
        return proposal.weeks().stream().flatMap(week -> week.week().days().stream())
                .filter(day -> day.sessions().stream().anyMatch(one -> card.equals(one.detail()))).map(app.myono.dto.ProposedWeek.Day::on).sorted().toList();
    }

    private static app.myono.dto.GymCard aCard(String name, String... exercises) {
        var set = new app.myono.dto.ScannedSchedule.ScannedSet("8", null, null, null);
        return new app.myono.dto.GymCard(name, java.time.DayOfWeek.MONDAY, null, java.util.Arrays.stream(exercises)
                .map(one -> new app.myono.dto.ScannedSchedule.ScannedExercise(one, List.of(set, set, set), null, null, null, false))
                .toList());
    }

    /**
     * La scheda del test di forza non è una palestra del piano (06/11, Davide: <i>«le schede di test non devono essere
     * selezionabili nel piano di allenamento [...] usate una volta non ripetibili»</i>): il modulo non la offre, il server la
     * rifiuta, e un legame scritto prima non la fa entrare nelle settimane.
     */
    @Test
    @DisplayName("la scheda del test: non fra le schede del modulo, rifiutata dal server, ignorata dalle settimane")
    void theTestCardIsNotAPlanCard() {
        UUID athlete = ItUsers.insert(jdbc, "plan-cards-test");
        UUID legs = aGym(athlete, "Gambe");
        UUID test = testCard.idFor(athlete, java.util.Locale.ITALIAN).orElseThrow();

        assertThat(book.gymCards(athlete, java.util.Locale.ITALIAN)).extracting(app.myono.dto.PlanGymCard::id)
                .contains(legs).doesNotContain(test);
        assertThat(book.create(athlete, runAndGym(List.of(legs, test), null)).error())
                .as("spuntata a mano nel modulo").isEqualTo("trainingPlan.error.cards");

        var outcome = book.create(athlete, runAndGym(List.of(legs), null));
        transactions.executeWithoutResult(status -> planCards.save(new app.myono.model.MacroCycleCard(athlete,
                outcome.planId(), test, 1, false)));
        calendar.write(athlete, outcome.planId(), java.util.Locale.ITALIAN);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND plan_id = ? AND note NOT LIKE 'Test ·%'
                """, Long.class, outcome.planId(), test)).as("la scheda del test solo nel giorno del test").isZero();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /** Davide, 28/12: <i>«devo vedere data di creazione e chi le ha create»</i>, on the cards of «Nuovo piano». */
    @Test
    @DisplayName("le schede del modulo dicono chi le ha create e quando, le sue prima di quelle di Myono e delle importate")
    void theFormsCardsSayWhoMadeThem() {
        UUID athlete = ItUsers.insert(jdbc, "plan-cards-origin");
        UUID photo = aGym(athlete, "Da una foto");
        UUID myono = aGym(athlete, "Di Myono");
        UUID mine = aGym(athlete, "Mia");
        jdbc.update("UPDATE training_plans SET imported = TRUE WHERE id = ?", photo);
        jdbc.update("UPDATE training_plans SET myono_wrote = TRUE, created_at = '2026-12-12T23:30:00Z' WHERE id = ?", myono);
        jdbc.update("INSERT INTO training_plan_exercises (id, plan_id, name, position) VALUES (?, ?, 'Squat', 0)",
                UUID.randomUUID(), myono);

        var cards = book.gymCards(athlete, java.util.Locale.ITALIAN);
        assertThat(cards).extracting(app.myono.dto.PlanGymCard::id).containsExactly(mine, myono, photo);
        assertThat(cards).extracting(app.myono.dto.PlanGymCard::origin).containsExactly(app.myono.dto.PlanGymCard.Origin.MINE,
                app.myono.dto.PlanGymCard.Origin.APP, app.myono.dto.PlanGymCard.Origin.IMPORTED);
        assertThat(cards.get(1).born()).as("il giorno dell'atleta, non quello del server").isEqualTo("13 dic 2026");
        assertThat(cards.get(1).lines()).extracting(app.myono.dto.PlanGymCard.Line::name).containsExactly("Squat");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("due schede per due palestre: le righe in ordine, le sedute con scheda e piano, il «Si può» scritto, la scheda tenuta")
    void theCardsLandWithThePlan() {
        UUID athlete = ItUsers.insert(jdbc, "plan-cards");
        UUID legs = aGym(athlete, "Gambe");
        UUID push = aGym(athlete, "Spinta");

        var outcome = book.create(athlete, runAndGym(List.of(push, legs), true));

        assertThat(outcome.error()).isNull();
        assertThat(planCards.ofPlan(athlete, outcome.planId())).extracting(card -> card.getPlanId())
                .containsExactly(push, legs);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE user_id = ? AND macro_cycle_id = ? AND plan_id IS NOT NULL
                  AND sport_type = 'STRENGTH'
                """, Long.class, athlete, outcome.planId())).isPositive();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE user_id = ? AND macro_cycle_id = ? AND plan_id = ?
                  AND note LIKE 'Gambe%'
                """, Long.class, athlete, outcome.planId(), legs)).isPositive();
        assertThat(jdbc.queryForObject("SELECT alike_days_apart FROM users WHERE id = ?", Boolean.class, athlete))
                .as("«Si può» è alike_days_apart falso, come in «Organizza»").isFalse();

        assertThat(weekDays.usedByAnOpenPlan(athlete, legs)).as("una scheda di un piano aperto").isTrue();
        assertThat(library.delete(athlete, legs)).as("non si elimina").isFalse();
        assertThat(book.close(athlete, outcome.planId())).isTrue();
        assertThat(weekDays.usedByAnOpenPlan(athlete, legs)).as("il piano chiuso non la tiene più").isFalse();
        assertThat(library.delete(athlete, legs)).isTrue();
        assertThat(planCards.ofPlan(athlete, outcome.planId())).extracting(card -> card.getPlanId())
                .as("la riga se ne va con la scheda").containsExactly(push);
    }

    @Autowired private GymBuilder builder;
    @Autowired private PlanCalendar calendar;
    @Autowired private SessionLoads loads;
    @Autowired private ExerciseCatalog catalog;

    /**
     * Senza il coach non c'è una scheda di ripiego (28/11: fino ad allora la scriveva Java con il suo scheletro, qui una
     * parte alta accanto alle gambe). Le schede le progetta il coach; se non risponde il piano tiene le sue palestre e
     * nella libreria non arriva niente. Che cosa chiede al coach lo prova {@code TheGymBuilderTest}.
     */
    @Test
    @DisplayName("senza il coach nessuna scheda di ripiego: la libreria resta com'era")
    void withoutTheCoachNoCardIsWritten() {
        UUID athlete = ItUsers.insert(jdbc, "plan-cards-complement");
        UUID legs = UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            TrainingPlan card = new TrainingPlan(legs, athlete, "Gambe");
            for (String id : List.of("Barbell_Squat", "Romanian_Deadlift", "Leg_Press", "Barbell_Lunge")) {
                var exercise = card.addExercise(UUID.randomUUID(), id.replace('_', ' '), null);
                exercise.linkToCatalog(id, app.myono.model.CatalogLinkedBy.CHOICE);
                // Letto, come dopo la lettura in sottofondo: un esercizio non letto non sposta la forma.
                exercise.read(exercise.getName(), app.myono.model.ExerciseLoad.HEAVY_LEGS, null);
                exercise.addSet(UUID.randomUUID(), "8", new java.math.BigDecimal("60"), (short) 150);
            }
            schedules.save(card);
        });
        assertThat(loads.ofCards(athlete, List.of(legs)).get(legs).shape()).as("la scheda dell'atleta è di gambe")
                .isEqualTo(SessionLoads.Shape.LEGS);

        List<UUID> written = builder.writeForAPlan(athlete, 1, List.of(legs));

        assertThat(written).as("nessun modello nelle prove: niente scheda").isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM training_plans WHERE user_id = ?", Long.class, athlete))
                .as("solo la scheda dell'atleta").isEqualTo(1L);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * Le schede che mancano (passo 4): una spuntata per due palestre, e Myono scrive l'altra come scheda vera - qui una
     * proposta già pronta, scritta dalla stessa strada del coach - che si attacca al piano dopo quella dell'atleta, segnata come sua, e prende le palestre
     * che erano del generatore. La pagina del piano la dice «Scritta da Myono».
     */
    @Test
    @DisplayName("una scheda per due palestre: Myono scrive l'altra, vera, nella libreria e nel piano, «Scritta da Myono»")
    void theMissingCardIsWrittenAndAttached() {
        UUID athlete = ItUsers.insert(jdbc, "plan-cards-missing");
        UUID legs = aGym(athlete, "Gambe");
        var outcome = book.create(athlete, runAndGym(List.of(legs), null));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND sport_type = 'STRENGTH' AND plan_id IS NULL
                """, Long.class, outcome.planId())).as("prima, l'altra palestra è del generatore").isPositive();

        List<UUID> written = builder.createAll(athlete, proposed(1)).ids();
        var again = book.attachMyonoCards(athlete, outcome.planId(), written, List.of());

        assertThat(written).hasSize(1);
        assertThat(again).isPresent();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM training_plans WHERE user_id = ? AND sport = 'STRENGTH' AND NOT strength_test",
                Long.class, athlete)).as("la scheda è nella libreria dell'atleta").isEqualTo(2L);
        UUID testCard = jdbc.queryForObject("SELECT id FROM training_plans WHERE user_id = ? AND strength_test", UUID.class,
                athlete);
        assertThat(jdbc.queryForObject("SELECT myono_wrote FROM macro_cycle_cards WHERE cycle_id = ? AND position = 1",
                Boolean.class, outcome.planId())).isTrue();
        // Il test di forza resta del piano (03/11, «la prima seduta di ogni disciplina dovrebbe essere un test»), e dal 06/11
        // apre la scheda del test (StrengthTestCard): le altre palestre sono tutte schede dell'atleta o di Myono.
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND sport_type = 'STRENGTH' AND plan_id IS NULL
                AND note NOT LIKE 'Test%'
                """, Long.class, outcome.planId())).as("le palestre sono tutte schede, fuori che i test").isZero();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND sport_type = 'STRENGTH' AND plan_id = ?
                AND note LIKE 'Test%'
                """, Long.class, outcome.planId(), testCard)).as("il test di forza c'è, con la sua scheda").isPositive();
        LocalDate first = jdbc.queryForObject("""
                SELECT min(planned_on) FROM planned_sessions WHERE macro_cycle_id = ? AND plan_id = ?
                """, LocalDate.class, outcome.planId(), written.get(0));
        int number = (int) java.time.temporal.ChronoUnit.WEEKS.between(
                jdbc.queryForObject("SELECT started_on FROM macro_cycles WHERE id = ?", LocalDate.class, outcome.planId())
                        .with(java.time.DayOfWeek.MONDAY), first.with(java.time.DayOfWeek.MONDAY)) + 1;
        assertThat(calendar.week(athlete, outcome.planId(), number, java.util.Locale.ITALIAN).orElseThrow().rows())
                .filteredOn(row -> "trainingPlan.weeks.byMyono".equals(row.tag())).isNotEmpty();
        book.attachMyonoCards(athlete, outcome.planId(), List.of(legs), List.of());
        assertThat(planCards.ofPlan(athlete, outcome.planId())).as("una scheda già nel piano non entra due volte")
                .hasSize(2);
    }

    /**
     * La scheda che Myono scrive per un piano è una scheda vera (03/11, Luca: <i>«Non vanno bene le schede così myono deve
     * creare delle vere e proprie schede con l'editor, eseguibili»</i>): dell'atleta e nella sua libreria, ogni esercizio
     * collegato al catalogo con le sue serie - ripetizioni e recupero sulla griglia da 60 a 300 ogni 30 -, le sedute del
     * piano che la portano, e la riga della pagina del piano che la apre.
     */
    @Test
    @DisplayName("la scheda di Myono è vera: nella libreria, esercizi del catalogo con le serie, le sedute la portano, la riga la apre")
    void theWrittenCardIsARealCard() {
        UUID athlete = ItUsers.insert(jdbc, "plan-cards-real");
        var outcome = book.create(athlete, runAndGym(List.of(), null));
        List<UUID> written = builder.createAll(athlete, proposed(2)).ids();
        book.attachMyonoCards(athlete, outcome.planId(), written, List.of());
        assertThat(written).hasSize(2);
        UUID card = written.get(0);

        assertThat(library.library(athlete)).extracting(app.myono.dto.TrainingPlanView::id)
                .as("nella libreria dell'atleta, «Scegli la scheda»").containsAll(written);
        assertThat(jdbc.queryForObject("SELECT user_id FROM training_plans WHERE id = ?", UUID.class, card))
                .isEqualTo(athlete);
        var view = library.find(athlete, card).orElseThrow();
        assertThat(view.exercises()).isNotEmpty().allSatisfy(exercise -> {
            assertThat(exercise.catalogId()).as("collegato al catalogo: %s", exercise.name()).isNotNull();
            assertThat(exercise.sets()).as("con le sue serie: %s", exercise.name()).isNotEmpty().allSatisfy(set -> {
                assertThat(set.reps()).isNotBlank();
                assertThat(set.restSeconds()).isNotNull().isBetween((short) 60, (short) 300);
                assertThat(set.restSeconds() % 30).as("sulla griglia ogni 30").isZero();
            });
        });
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE user_id = ? AND macro_cycle_id = ? AND plan_id = ?
                """, Long.class, athlete, outcome.planId(), card)).as("le sedute del piano la portano").isPositive();

        LocalDate first = jdbc.queryForObject("""
                SELECT min(planned_on) FROM planned_sessions WHERE macro_cycle_id = ? AND plan_id = ?
                """, LocalDate.class, outcome.planId(), card);
        int number = (int) java.time.temporal.ChronoUnit.WEEKS.between(
                jdbc.queryForObject("SELECT started_on FROM macro_cycles WHERE id = ?", LocalDate.class, outcome.planId())
                        .with(java.time.DayOfWeek.MONDAY), first.with(java.time.DayOfWeek.MONDAY)) + 1;
        assertThat(calendar.week(athlete, outcome.planId(), number, java.util.Locale.ITALIAN).orElseThrow().rows())
                .filteredOn(row -> card.equals(row.card())).isNotEmpty()
                .allSatisfy(row -> assertThat(row.tag()).isEqualTo("trainingPlan.weeks.byMyono"));
    }

    /**
     * «Mettila anche in calendario» della creazione guidata (03/11, Luca: «Mettila anche in calendario anche in guidata»):
     * le schede appena create prendono le palestre del piano aperto dell'atleta, al posto di quelle che aveva, e le sedute
     * del piano da oggi le portano. Nessun piano di schede nuovo; la scheda di un altro atleta non entra, e l'altro
     * atleta, senza un piano, non riceve niente.
     */
    @Test
    @DisplayName("le schede della guidata prendono le palestre del piano aperto: righe, sedute, nessun piano di schede")
    void theGuidedCardsTakeTheGymDays() {
        UUID athlete = ItUsers.insert(jdbc, "plan-cards-guided");
        UUID other = ItUsers.insert(jdbc, "plan-cards-guided-other");
        UUID legs = aGym(athlete, "Gambe");
        var outcome = book.create(athlete, runAndGym(List.of(legs), true));
        assertThat(outcome.error()).isNull();
        UUID push = aGym(athlete, "Spinta guidata");
        UUID pull = aGym(athlete, "Trazione guidata");
        UUID theirs = aGym(other, "Gambe d'altri");

        var taken = book.takeTheGymDays(athlete, List.of(push, theirs, pull)).orElseThrow();

        assertThat(taken.planId()).isEqualTo(outcome.planId());
        assertThat(planCards.ofPlan(athlete, outcome.planId())).extracting(card -> card.getPlanId())
                .as("al posto della scheda di prima, nell'ordine dei giorni, senza quella di un altro")
                .containsExactly(push, pull);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE user_id = ? AND macro_cycle_id = ? AND plan_id IN (?, ?)
                  AND status = 'PLANNED' AND planned_on >= current_date
                """, Long.class, athlete, outcome.planId(), push, pull)).as("le sedute del piano le portano").isPositive();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE user_id = ? AND macro_cycle_id = ? AND plan_id = ?
                  AND planned_on >= current_date AND status = 'PLANNED'
                """, Long.class, athlete, outcome.planId(), legs)).as("la scheda di prima non è più del piano").isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM macro_cycles WHERE user_id = ? AND kind = 'SCHEDULES'",
                Long.class, athlete)).as("nessun piano di schede").isZero();
        assertThat(book.takeTheGymDays(other, List.of(theirs))).as("senza un piano: «Nuovo piano»").isEmpty();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }

    @Test
    @DisplayName("la scheda di un altro, una di corsa, o più del doppio delle palestre: il piano non nasce")
    void otherCardsDoNotEnter() {
        UUID athlete = ItUsers.insert(jdbc, "plan-cards-mine");
        UUID other = ItUsers.insert(jdbc, "plan-cards-other");
        UUID theirs = aGym(other, "Gambe");
        UUID mine = aGym(athlete, "Spinta");
        UUID run = aRun(athlete);
        List<UUID> five = List.of(mine, aGym(athlete, "A"), aGym(athlete, "B"), aGym(athlete, "C"), aGym(athlete, "D"));

        assertThat(book.create(athlete, runAndGym(List.of(mine, theirs), null)).error()).isEqualTo("trainingPlan.error.cards");
        assertThat(book.create(athlete, runAndGym(List.of(run), null)).error()).isEqualTo("trainingPlan.error.cards");
        assertThat(book.create(athlete, runAndGym(five, null)).error()).isEqualTo("trainingPlan.error.cards.tooMany");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM macro_cycles WHERE user_id = ?", Long.class, athlete))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT alike_days_apart FROM users WHERE id = ?", Boolean.class, athlete))
                .as("senza risposta resta com'era").isNull();
        assertThat(schedules.findByUserIdAndIdIn(athlete, List.of(mine, theirs, run))).extracting(TrainingPlan::getId)
                .containsExactlyInAnyOrder(mine, run);
    }

    /** Le schede come le propone il coach dopo i controlli: esercizi del catalogo, serie uguali, nessun carico. */
    private List<app.myono.dto.GymCard> proposed(int cards) {
        List<List<String>> ids = List.of(
                List.of("Barbell_Bench_Press_-_Medium_Grip", "Seated_Cable_Rows", "Plank"),
                List.of("Barbell_Squat", "Romanian_Deadlift", "Plank"));
        List<app.myono.dto.GymCard> proposed = new java.util.ArrayList<>();
        for (int card = 0; card < cards; card++) {
            List<app.myono.dto.ScannedSchedule.ScannedExercise> exercises = ids.get(card).stream()
                    .map(id -> new app.myono.dto.ScannedSchedule.ScannedExercise(
                            // Il nome che dà il catalogo, come dopo GymCardCheck: è lui che tiene il collegamento.
                            catalog.find(id).orElseThrow().name("it"),
                            List.of(new app.myono.dto.ScannedSchedule.ScannedSet("10", null, (short) 120),
                                    new app.myono.dto.ScannedSchedule.ScannedSet("10", null, (short) 120)), null, id))
                    .toList();
            proposed.add(new app.myono.dto.GymCard("Scheda " + (card + 1), "Perché.", exercises));
        }
        return proposed;
    }
}
