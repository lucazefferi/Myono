package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.myono.CountedStatements;
import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.AccountStatus;
import app.myono.model.Role;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserPrincipal;
import app.myono.service.YearRecapService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Scan S-042: quante query costa aprire la home, misurato e non stimato.
 *
 * <p>Il registro diceva 60-90 contando i punti del codice che toccano un repository - un conto fatto
 * leggendo, non eseguendo. Qui ogni istruzione che arriva al driver passa da un contatore attaccato
 * alla connessione, su PostgreSQL vero, con la pagina resa dalla catena vera di Spring MVC. La prima
 * apertura riempie le cache, la seconda è quella che un atleta paga ogni volta: tutte e due si
 * stampano, e la soglia è fissata sulla seconda.
 *
 * <p>Chiesto così: <i>«misura, e decidiamo»</i>. Il primo numero visto in CI è stato 64 alla prima
 * apertura e 53 alla seconda - lo scan ne stimava 60-90 leggendo il codice. La soglia era 60: una
 * regressione non passa, e un'ottimizzazione si vede abbassandola. Quanto vale oggi, e perché, è
 * accanto all'asserzione; dal 03/10 su un'atleta con un anno di dati (scan S-247).
 */
@SpringBootTest(properties = "app.admin-accounts=" + TheHomeCountsItsQueriesIT.ADMIN)
@AutoConfigureMockMvc
@Import(CountedStatements.class)
@RequiresDocker
class TheHomeCountsItsQueriesIT extends DatabaseIntegrationTestBase {

    /** The card of the year recap is for the admins alone for now (27/12). */
    static final String ADMIN = "it-home-admin@admin.test";

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("la home si apre con un numero di query misurato, e sotto la soglia")
    void theHomeIsCounted() throws Exception {
        CurrentUserPrincipal athlete = anAthleteWithAYear();

        CountedStatements.startOnThisThread();
        mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk());
        int first = CountedStatements.STATEMENTS.getAndSet(0);
        String page = mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        int second = CountedStatements.STATEMENTS.get();

        // E la pagina e' arrivata intera: una home che Thymeleaf ferma a meta' risponde 200 lo
        // stesso, e le query contate sarebbero quelle di mezza pagina. Le date segnate stanno in fondo
        // a <main> (la riga che lo chiudeva prima, e' uscita il 19/10), lo script chiude il telaio
        // (TheHomeRendersWholeTest fa lo stesso senza database).
        assertThat(page).as("fino in fondo alla home").contains("id=\"date-segnate\"").contains("</main>");
        assertThat(page).as("e fino allo script in fondo al telaio").containsPattern("/js/app[-\\w]*\\.js");

        // Stampato apposta: e' il numero che si legge nel log della CI per decidere.
        System.out.println("S-042 home statements: first=" + first + " second=" + second);
        // Misurato in CI il 23/09: first=64, second=53, soglia a 60. Il 25/09 (S-042) note e
        // infortuni si leggono una volta per pagina e non una per riquadro, e la carta della
        // nutrizione legge l'account una volta invece di quattro: second=44 sul banco, e la soglia
        // scende li'. Chi la supera o toglie query o la alza qui, dicendo perche'. Dal 26/09, con
        // la sola porta del cibo, 42; dal 27/09 il monitor intero e' di nuovo sulla home e legge
        // anche gli obiettivi e i sette giorni: 44 (DECISIONI 2026-09-27 (8)).
        // Il 03/10 (scan S-247) quei 44 erano di un'atleta senza niente; con un anno di dati, sotto,
        // first=64 e second=51. La differenza sono i rami che l'atleta vuota non apriva (le schede,
        // l'allenamento in corso, il programma, le gare, l'infortunio), non righe: con il doppio di
        // schede, esercizi, note e gare il numero resta 51, cioe' nessuna query per riga. La soglia
        // sta li'. Lo stesso giorno gli orari dell'atleta entrano nei prompt (DECISIONI 2026-10-03 (30)):
        // la settimana tipo degli orari e quella di questa settimana, lette una volta per pagina
        // (athlete_lifestyle, athlete_lifestyle_weeks, tolte con la V181) - 50 diventa 52 sul banco, due letture e non una
        // per riga, confrontate istruzione per istruzione con il commit di prima.
        // Il 04/10, una domenica, 53: la soglia era misurata a meta' settimana. La domenica e il lunedi' l'invito a
        // programmare la settimana leggeva le sedute della settimana da pianificare - una lettura limitata, non una per
        // riga - e gli altri giorni usciva senza leggere (tolto il 09/10, L7). La prova legge l'orologio vero: la soglia
        // vale per il giorno piu' caro della settimana, non per quello in cui la si misura. Lo stesso giorno la chat e' diventata
        // una conversazione sola (V132, un indice unico per atleta), e il fixture ne inserisce una con i cinquanta
        // messaggi che prima erano divisi in due.
        // E la sera stessa le gare finite entrano nelle attivita' recenti (DECISIONI 2026-10-04 (5)): una lettura dei
        // risultati delle gare disegnate, una per pagina e solo quando una gara c'e'. Il fixture ne ha una finita ieri,
        // con il suo risultato, perche' la soglia e' quella del giorno piu' caro: 54.
        // Il 06/10 il lotto 3 del dolore aggiunge due letture per pagina, sull'indice dell'atleta e non una per riga:
        // i dolori aperti per «Come va?» (pain_reports, al piu' 68 righe) e il check-up piu' recente per i DOMS
        // (daily_check_ins); le sedute dei due giorni si leggono solo quando i DOMS contano, e qui non contano (DOMS 1,
        // nessuna zona). Misurato in CI: 55 con la prima, 56 con la seconda (DECISIONI 2026-10-06 (13), (15)).
        // Il 09/10 la finestra mobile dei piani di schede (DA-FARE §37 L4) chiede all'apertura se c'e' un piano da
        // allungare: una query sull'indice dell'atleta, che quasi sempre risponde «no» (SchedulePlanService.topUpIfDue).
        // Un venerdi' sul banco resta sotto 56; la domenica e il lunedi', il giorno piu' caro, 57.
        // Il 09/10 l'invito della domenica e del lunedi' se ne va con la settimana proposta (L7): una lettura in meno, 56.
        // Il 19/10 il lunedi' era tornato a 57 (main rosso in CI): i commenti dei riquadri si leggevano due volte, una per
        // quello che si mostra e una per quello che si riscrive (DashboardCommentService.onFile). Una volta sola: 56.
        // Restano doppie l'elenco delle schede (il coach e la carta della palestra), i dolori e gli obiettivi: DECISIONI 2026-10-19 (10).
        // Il 23/10 il tetto in token per atleta (S-251) aggiunge la somma dei token a «Uso di oggi», che e' su ogni pagina: 57,
        // main rosso. I tre numeri della barra - domande, commenti, token - diventano una lettura sola (AiCallRepository.spentFor):
        // 55 sul banco, un venerdi'.
        // E lo stesso giorno (Luca: «Riducila adesso») le schede si leggono una volta per il coach dei riquadri e la carta
        // della palestra (erano un conto e tre letture, e tre), e la carta del cibo legge gli obiettivi una volta per il
        // giorno e per la stima (NutritionService.card): 50. Il giorno della settimana non conta piu' dal 09/10 (L7), e la
        // soglia scende li'. Restano doppi i dolori aperti («Come va?» e l'impronta del coach) e l'account, letto in sei
        // transazioni diverse.
        // Il 29/10 «Come sarà la tua settimana?» torna la domenica e il lunedì (i sette giorni di «Stile di vita e orari», V180): una
        // lettura della settimana in vigore, sulla chiave primaria, solo in quei due giorni. Un giovedì sul banco 50; il giorno più
        // caro 51. Gli orari dei prompt restano due letture (questa settimana e la prossima), come le due tabelle di prima.
        // Il 31/10, domenica, 56 su main senza altri cambi: la domenica e il lunedì la home propone la settimana dopo
        // («Myono propone», «Sistema la settimana», DECISIONI 2026-10-31 (3) e (5)), e per farlo legge le sedute delle due
        // settimane, cosa caricano le loro schede, le abitudini imparate, gli orari e le gare. Misurato: 56 su main e 56 con il
        // ramo dei distretti (2026-10-31 (10)), che quindi non aggiunge letture.
        // Il 01/11 una in più, 57, quando nella striscia c'è una gara già arrivata (qui la «Mezza di ieri»): le corse dei
        // giorni delle gare, per dire quale gara una corsa ha corso (AthleteEventService.racesRun, DECISIONI 2026-11-01 (5)).
        // Una query per tutte le gare delle tre settimane, e nessuna senza gare.
        // Il 02/11, un lunedì, una in più, 58: la settimana proposta legge la zona stanca dell'ultimo check-up (M3, DECISIONI
        // 2026-11-01 (7)), solo la domenica e il lunedì, quando la home la propone. Misurato: senza quella lettura, 57.
        // Lo stesso giorno una in più, 59: «Imposta il tuo piano» (DECISIONI 2026-11-02 (31)) chiede a ogni apertura se l'atleta
        // ha un piano aperto e quando ha toccato la carta - una query sola, la riga dell'account con un EXISTS sui piani
        // (PlanNudgeRepository.of). Misurato un lunedì: 58 senza, 59 con.
        // Il 03/11 una in più, 60: gli alimenti dei pasti di oggi per il foglio «Correggi il pasto» (V198, DECISIONI
        // 2026-11-03 (18)), una query per tutti i pasti del giorno (NutritionItemRepository.of), e nessuna senza pasti. Il
        // fixture ne ha tre oggi. Misurato un martedì: 53 con, 52 senza.
        // L'08/11, domenica, 65: la CI di main è diventata rossa a mezzanotte e un minuto di Roma, su un commit che non
        // toccava le letture. Misurato sul main di prima (1d139cf6) e su quello dopo: 65 tutti e due, e il giorno prima,
        // sabato, verde - il tetto era stato fissato in giorni feriali, e quello che la home ha imparato a leggere dal 03/11 la
        // domenica, quando propone la settimana dopo, lo supera. Il benvenuto (V217) non aggiunge: la sua lettura prende il
        // posto di quella di «Imposta il tuo piano», che con il benvenuto non si chiede. Quali letture della domenica sono
        // cresciute, e se una si può togliere, è in DA-FARE §83.
        // Il 09/11, lunedì a mezzanotte e mezza di Roma (domenica sera in UTC), 66: rossa la CI della v1.10.0, e rosso uguale il
        // commit di prima (0674f219, verde alle 23:51 della domenica). Il lunedì, con la settimana proposta e il messaggio del
        // giorno in chat (V221, che il giro di CoachNudges legge prima di disegnare la home), è il giorno più caro: 66. Quale
        // lettura si può togliere resta in DA-FARE §83.
        // Il 15/11, domenica, 68: rossa anche su main da prima delle unioni del 14/11 (misurato su 1f99172f9), quindi non una
        // funzione nuova ma la domenica, che legge di più. Stampate le 68 istruzioni con la loro pila, due letture erano di
        // cose che la home aveva già in mano: gli obiettivi, riletti dalla carta del cibo (NutritionService.card ora li
        // riceve), e l'account, riletto da «Attività recenti» per la frequenza massima e le calorie attive
        // (LastSessionsService.forAthlete ora riceve il profilo della richiesta). 66, sul tetto e senza alzarlo (Luca, 15/11:
        // «Trovo e tolgo le 2 letture»). E il lunedì, misurato con l'orologio della JVM spostato di un giorno (faketime), 65.
        // E lo stesso giorno altre due (Luca: «Vai»): il sesso per la carta dello sforzo, dal profilo della richiesta
        // (EffortAsk.waiting), e i dolori aperti, letti per «Come va?» e passati all'impronta del coach
        // (DashboardCommentService.needingAdvice, OpenInjuries.fingerprint). Misurata la settimana intera spostando
        // l'orologio della JVM (faketime): domenica e lunedì 64, da martedì a sabato 54. Il tetto scende a 64, il giorno più
        // caro. Restano doppi l'ultimo check-up e le settimane degli orari: DA-FARE §83.
        // Il 20/11 anche quelle (Luca: «Fai la fix doppia lettura home»): la domenica e il lunedì la settimana della carta
        // «Sistema la settimana» si leggeva per la carta, per la sua settimana del piano e per i giorni di riposo dei riquadri,
        // i giorni «no» dei piani due volte e l'ultimo check-up due (la settimana del piano e la riga dei DOMS). Ora li legge
        // una volta OnePageReads, creata dalla home e passata ai servizi. Con faketime: domenica 63 (rimisurata su main il
        // 20/11, una in meno del 15/11) → 59, lunedì 64 → 60, gli altri giorni 54 come prima (la carta non c'è). Il tetto
        // scende a 60. Che le letture arrivino fino in fondo al riorganizzatore lo vede solo questa prova, la domenica e il
        // lunedì: gli altri giorni conta 54.
        // Dal 25/11 (398a835) rossa su main: 62 il lunedì 30/11. Stampate le istruzioni con la loro pila, una era nuova - i
        // chilometri di corsa delle sedute Hyrox fatte, in una query loro accanto a quella degli allenamenti della settimana
        // (WeekProgressRepository.since) - e una doppia da prima: le note del coach, lette tutte per la pagina e di nuovo le
        // sole aperte per l'impronta dei riquadri. Ora la corsa dell'Hyrox sta nella stessa lettura degli allenamenti, e le
        // note aperte l'impronta le prende da quelle che la pagina ha letto (OnePageReads.notesRead, MemoryService.openOf):
        // 60, sul tetto, senza alzarlo.
        // Il 23/12 Vetro diventa lo stile di tutti (V299), e questa prova conta la sua Home: la sagoma del recupero legge gli
        // allenamenti degli ultimi due giorni e mezzo, cosa c'è dietro e le sedute del piano che hanno chiuso. Con faketime,
        // spostando anche le date del seme: 65 la domenica, sopra il tetto. Tre letture erano doppie e sono uscite (DOMS, dolori e
        // infortuni, che la Home legge per il coach: MuscleRecovery le riceve da OnePageReads): 62 la domenica e il lunedì, 56 di
        // mercoledì. Le tre che restano non le legge nessun altro, e il tetto sale a 62.
        // Il 27/12, una domenica vera, 63: quel 62 era misurato con il solo orologio della JVM spostato, e PostgreSQL restava al
        // suo giorno. Stampate le istruzioni con la loro pila, le date segnate della settimana proposta si leggevano tre volte -
        // i test, le gare, i test con i giorni attorno (WeekRearrangementService) - e ora una: 61 la domenica, e il lunedì con
        // l'orologio spostato nella JVM e in PostgreSQL. Il tetto scende a 61. Chi misura un altro giorno sposta tutti e due.
        assertThat(second).as("query della seconda apertura della home").isLessThanOrEqualTo(HOME_CEILING);

        // Il bilancio del giorno (V271, 01/12) si scrive dopo e fuori dalla richiesta: dentro la transazione di sola lettura
        // della home la scrittura la faceva fallire tutta (un 500, visto qui prima del rilascio), e una scrittura dopo non
        // si conta fra le query della pagina. Ma arriva: la visita lascia il giorno nella tabella.
        long until = System.currentTimeMillis() + 5_000;
        Integer kept = 0;
        while (kept == 0 && System.currentTimeMillis() < until) {
            kept = jdbc.queryForObject("SELECT COUNT(*) FROM nutrition_day_balances WHERE user_id = ?", Integer.class,
                    athlete.userId());
            if (kept == 0) {
                Thread.sleep(50);
            }
        }
        assertThat(kept).as("la visita della home tiene il bilancio di oggi").isEqualTo(1);
    }

    /** Il tetto della seconda apertura: il giorno più caro della settimana, com'è misurato qui sopra. */
    private static final int HOME_CEILING = 61;

    /**
     * La stessa atleta con uno sport «Altro» col suo nome (15/11): «Motocross» in programma domani, e ieri un'ora di
     * motocross scritta a mano, senza battito né sforzo detto. La lettura del nome ({@code NamedSports}) aggiunge letture
     * di {@code named_sport_loads} solo qui - per l'impronta del blocco di oggi e domani, le colonne dei sette giorni e la
     * condizione - e la prova di sopra non le vedeva, perché la sua atleta non ha nessun «Altro». Misurata due volte:
     * con il nome ancora da leggere, e con la lettura arrivata.
     *
     * <p>Misurato il 15/11: 66 e 66 con una lettura della tabella per conto; 65 e 65 da quando {@code NamedSports}
     * ricorda per trenta minuti quello che la tabella ha detto, cioè nessuna lettura dei nomi alla seconda apertura.
     * Quella che restava, stampata con la sua pila, non era dei nomi: la carta delle ultime sessioni leggeva una volta in
     * più gli allenamenti per ogni allenamento disegnato senza un voto, per sapere se chiederlo al modello. Dal 02/12 il voto
     * non si chiede più (DECISIONI 2026-12-02 (1)) e quella lettura non c'è; il motocross di ieri tiene il suo voto, che
     * ora si mostra e basta.
     */
    @Test
    @DisplayName("la home di chi ha uno sport «Altro» col suo nome resta sotto la stessa soglia, prima e dopo la lettura")
    void theHomeWithAnotherSportIsCounted() throws Exception {
        CurrentUserPrincipal athlete = anAthleteWithAYear();
        UUID id = athlete.userId();
        jdbc.update("""
                INSERT INTO planned_sessions (id, user_id, sport_type, sport_name, planned_on, duration_min, status)
                VALUES (gen_random_uuid(), ?, 'OTHER', 'Motocross', current_date + 1, 90, 'PLANNED')
                """, id);
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, moving_time_s,
                                        title, effectiveness)
                VALUES (gen_random_uuid(), ?, 'MANUAL', 'motocross-di-ieri', (current_date - 1) + time '18:00', 'OTHER',
                        3600, 3600, 'Motocross', 'GOOD')
                """, id);

        CountedStatements.startOnThisThread();
        mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk());
        CountedStatements.STATEMENTS.getAndSet(0);
        mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk());
        int unread = CountedStatements.STATEMENTS.getAndSet(0);

        jdbc.update("""
                INSERT INTO named_sport_loads (user_id, name_key, recognised, lower_load, upper_load, core_load, hard, effort)
                VALUES (?, 'motocross', true, 'HEAVY', 'MODERATE', 'MODERATE', true, 'VIGOROUS')
                ON CONFLICT DO NOTHING
                """, id);
        CountedStatements.STATEMENTS.getAndSet(0);
        mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk());
        CountedStatements.STATEMENTS.getAndSet(0);
        mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk());
        int read = CountedStatements.STATEMENTS.get();

        System.out.println("S-042 home statements with a named sport: unread=" + unread + " read=" + read);
        assertThat(unread).as("query della home con un nome ancora da leggere").isLessThanOrEqualTo(HOME_CEILING);
        assertThat(read).as("query della home con il nome letto").isLessThanOrEqualTo(HOME_CEILING);
    }

    /**
     * The Vetro home reads the silhouette of the recovery on top of what Bento reads (22/12): a fixed few, whatever the athlete
     * did in the last two days and a half. Measured as a difference, on the same athlete and on the same day of the week, and
     * again with twice the gym workouts: a read for each would show there.
     *
     * <p>Measured on 22/12 with three gym workouts done in the app: 58 for Bento, 68 for Vetro, and 68 again with six. On 23/12, with
     * what the page had already read handed over: 65, seven more than Bento, and on a Sunday 71 against 64. On 24/12 one more,
     * eight: the athlete's best sets, which every set of those workouts is weighed against ({@code MuscleWork.bests}) - one
     * read grouped by the database, and none without a gym workout in the window.
     */
    @Test
    @DisplayName("la home di Vetro aggiunge poche letture, e non una per allenamento")
    void theVetroHomeAddsAFixedFew() throws Exception {
        CurrentUserPrincipal athlete = anAthleteWithAYear();
        gymInTheApp(athlete.userId(), 1, 3);
        jdbc.update("UPDATE users SET preferred_style = 'bento' WHERE id = ?", athlete.userId());
        int bento = secondOpening(athlete);
        jdbc.update("UPDATE users SET preferred_style = 'galassia' WHERE id = ?", athlete.userId());
        int three = secondOpening(athlete);
        gymInTheApp(athlete.userId(), 4, 6);
        int six = secondOpening(athlete);

        System.out.println("S-042 home statements: bento=" + bento + " vetro=" + three + " vetro, il doppio delle palestre=" + six);
        assertThat(three - bento).as("le letture della sagoma").isBetween(1, VETRO_READS);
        assertThat(six).as("con il doppio delle palestre").isLessThanOrEqualTo(three);
    }

    /**
     * What the silhouette may read: the workouts, what is behind them, their sessions with exercises, sets and blocks, the
     * planned ones, and the athlete's best sets (24/12).
     */
    private static final int VETRO_READS = 8;

    /** Gym workouts of one exercise and four sets done in the app, one every four hours back from now, each behind its activity. */
    private void gymInTheApp(UUID athlete, int from, int to) {
        for (int n = from; n <= to; n++) {
            UUID session = UUID.randomUUID();
            UUID exercise = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at, sport)
                    VALUES (?, ?, 'Gambe', now() - make_interval(hours => ?), now() - make_interval(hours => ?), 'STRENGTH')
                    """, session, athlete, n * 4 + 1, n * 4);
            jdbc.update("""
                    INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, catalog_id)
                    VALUES (?, ?, 0, 'Squat con bilanciere', 'Barbell_Squat')
                    """, exercise, session);
            jdbc.update("""
                    INSERT INTO workout_set_logs (id, exercise_note_id, position, planned_reps, reps, weight_kg, completed)
                    SELECT gen_random_uuid(), ?, s, '8', '8', 60, true FROM generate_series(1, 4) s
                    """, exercise);
            jdbc.update("""
                    INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, moving_time_s)
                    VALUES (gen_random_uuid(), ?, 'IN_APP', ?, now() - make_interval(hours => ?), 'STRENGTH', 3600, 3600)
                    """, athlete, session.toString(), n * 4 + 1);
        }
    }

    /**
     * The card of «Il tuo 2026» (27/12) asks at the first opening whether the year has enough workouts, and the second finds
     * the answer in memory: counted as a difference on the same athlete, because the ceiling alone would hide one more read
     * on a quiet day. No ceiling here: while the card is for the admins the athlete is one, whose Home reads once more than
     * the others', with the card and without (62 and 62 against 61 on 27/12). The season is forced, and only it: with the real one the case would be empty from 16 January. The year
     * is the one of thirty days ago, which has at least a month of workouts on any day of the calendar.
     */
    @Test
    @DisplayName("la carta del riepilogo dell'anno non aggiunge letture alla seconda apertura")
    void theYearRecapCardAddsNothing() throws Exception {
        CurrentUserPrincipal athlete = anAthleteWithAYear(ADMIN);
        int year = LocalDate.now().minusDays(30).getYear();

        int outside = secondOpeningInASeasonOf(OptionalInt.empty(), athlete, false);
        int inside = secondOpeningInASeasonOf(OptionalInt.of(year), athlete, true);

        System.out.println("S-042 home statements: without the year recap=" + outside + " with=" + inside);
        assertThat(inside).as("la risposta è in memoria").isEqualTo(outside);
    }

    /** The second opening while the recap tells this year, or none, checking that the page has its card or has not. */
    private int secondOpeningInASeasonOf(OptionalInt year, CurrentUserPrincipal athlete, boolean card) throws Exception {
        try (MockedStatic<YearRecapService> season = mockStatic(YearRecapService.class, call ->
                call.getMethod().getName().equals("yearToldOn") ? year : call.callRealMethod())) {
            int statements = secondOpening(athlete);
            String page = mvc.perform(get("/dashboard").with(user(athlete))).andReturn().getResponse().getContentAsString();
            assertThat(page.contains("/resoconto/anno")).as("la carta è sulla Home").isEqualTo(card);
            return statements;
        }
    }

    private int secondOpening(CurrentUserPrincipal athlete) throws Exception {
        CountedStatements.startOnThisThread();
        mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk());
        CountedStatements.STATEMENTS.getAndSet(0);
        mvc.perform(get("/dashboard").with(user(athlete))).andExpect(status().isOk());
        return CountedStatements.STATEMENTS.getAndSet(0);
    }

    /**
     * Un'atleta con un anno di dati, come quella che apre la home tutti i giorni (scan S-247).
     *
     * <p>Fino al 03/10 erano cinque corse e nient'altro: la home non entrava nei rami delle schede, delle sedute in
     * palestra, del programma, dei pasti, delle note e degli infortuni, e una regressione «una query per riga» in
     * uno di quei rami non l'avrebbe fatta diventare rossa. Lo scan l'ha misurata con un anno di dati per mille
     * atlete: 66 istruzioni alla prima apertura, 54 alla seconda, contro la soglia di 44. Qui la stessa forma per
     * un'atleta sola - la forma del seme dello scan: un'attività al giorno per un anno, corsa e palestra alternate,
     * quattro schede da sei esercizi e quattro serie, una seduta in palestra per ogni attività di forza (e una
     * aperta da venti minuti), un programma attivo verso una gara con una seduta pianificata al giorno (l'anno
     * passato e due mesi avanti), tre pasti al giorno, check-up, pesate, passi e sonno, trenta note, dieci gare (passate e future), dieci
     * record, un infortunio aperto, gli obiettivi della settimana, due conversazioni.
     */
    private CurrentUserPrincipal anAthleteWithAYear() {
        return anAthleteWithAYear(UUID.randomUUID() + "@example.com");
    }

    private CurrentUserPrincipal anAthleteWithAYear(String email) {
        UUID id = UUID.randomUUID();
        UserAccount account = new UserAccount(id, email, "unused-test-hash", "Test athlete", Instant.now());
        account.setBirthDate(LocalDate.of(1990, 1, 1));
        account.setAccountStatus(AccountStatus.ACTIVE);
        ReflectionTestUtils.setField(account, "onboardingDoneAt", Instant.now());
        account.setTimeZone("Europe/Rome");
        users.saveAndFlush(account);
        for (String sql : A_YEAR) {
            jdbc.update(sql, ps -> {
                int marks = (int) sql.chars().filter(c -> c == '?').count();
                for (int i = 1; i <= marks; i++) {
                    ps.setObject(i, id);
                }
            });
        }
        return new CurrentUserPrincipal(new CurrentUser(id, email, "Test athlete", Role.USER),
                "unused-test-hash", app.myono.model.AccountStatus.ACTIVE);
    }

    /** Ogni istruzione prende l'atleta in ogni {@code ?}. */
    private static final List<String> A_YEAR = List.of(
            """
            UPDATE users SET weight_kg = 70, height_cm = 175, max_hr = 190, sex = 'female', athlete_type = 'hybrid',
                   health_consent_at = now() - interval '400 days' WHERE id = ?
            """,
            "INSERT INTO user_disciplines (user_id, discipline, weekly_sessions) VALUES (?, 'RUNNING', 3)",
            "INSERT INTO user_disciplines (user_id, discipline, weekly_sessions) VALUES (?, 'STRENGTH', 2)",
            "INSERT INTO user_goals (user_id, goal) VALUES (?, 'HALF_MARATHON')",
            """
            INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, moving_time_s,
                                    distance_m, avg_hr, max_hr, avg_pace_s_km, elevation_gain_m, calories, training_load,
                                    title)
            SELECT gen_random_uuid(), ?, CASE WHEN d % 4 = 0 THEN 'WATCH' ELSE 'FIT_UPLOAD' END, 'ext-' || d,
                   (current_date - d) + time '07:00', CASE WHEN d % 3 = 0 THEN 'STRENGTH' ELSE 'RUNNING' END, 3600, 3400,
                   CASE WHEN d % 3 = 0 THEN NULL ELSE 10000 END, 145, 175, CASE WHEN d % 3 = 0 THEN NULL ELSE 340 END,
                   50, 600, 70, 'Allenamento ' || d
              FROM generate_series(1, 364) d
            """,
            """
            INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id, start_time, sport_type,
                                          duration_s, moving_time_s, distance_m, data_quality, title)
            SELECT gen_random_uuid(), user_id, id, source, external_id, start_time, sport_type, duration_s,
                   moving_time_s, distance_m, 80, title
              FROM activities WHERE user_id = ?
            """,
            "INSERT INTO training_plans (id, user_id, name, position, summary) "
                    + "SELECT gen_random_uuid(), ?, 'Scheda ' || p, p, 'Forza' FROM generate_series(1, 4) p",
            """
            INSERT INTO training_plan_exercises (id, plan_id, position, name, read_name)
            SELECT gen_random_uuid(), tp.id, e, 'Esercizio ' || e, 'Esercizio ' || e
              FROM training_plans tp, generate_series(1, 6) e WHERE tp.user_id = ?
            """,
            """
            INSERT INTO training_plan_sets (id, exercise_id, position, reps, weight_kg, rest_seconds)
            SELECT gen_random_uuid(), x.id, s, '8', 60, 90
              FROM training_plan_exercises x JOIN training_plans tp ON tp.id = x.plan_id, generate_series(1, 4) s
             WHERE tp.user_id = ?
            """,
            """
            INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, started_at, finished_at, notes)
            SELECT gen_random_uuid(), a.user_id, tp.id, tp.name, a.start_time, a.start_time + interval '1 hour', 'ok'
              FROM activities a JOIN training_plans tp ON tp.user_id = a.user_id AND tp.position = 1
             WHERE a.user_id = ? AND a.sport_type = 'STRENGTH'
            """,
            """
            INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, plan_exercise_id)
            SELECT gen_random_uuid(), ws.id, x.position, x.name, x.id
              FROM workout_sessions ws JOIN training_plan_exercises x ON x.plan_id = ws.plan_id
             WHERE ws.user_id = ?
            """,
            """
            INSERT INTO workout_set_logs (id, exercise_note_id, position, planned_reps, planned_weight_kg, reps,
                                          weight_kg, completed)
            SELECT gen_random_uuid(), n.id, s, '8', 60, '8', 60, true
              FROM workout_exercise_notes n JOIN workout_sessions ws ON ws.id = n.session_id, generate_series(1, 4) s
             WHERE ws.user_id = ?
            """,
            """
            INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, started_at)
            SELECT gen_random_uuid(), tp.user_id, tp.id, tp.name, now() - interval '20 minutes'
              FROM training_plans tp WHERE tp.user_id = ? AND tp.position = 2
            """,
            """
            INSERT INTO athlete_events (id, user_id, event_on, kind, title)
            SELECT gen_random_uuid(), ?, current_date - 300 + e * 40, 'RACE', 'Gara ' || e FROM generate_series(1, 10) e
            """,
            """
            INSERT INTO athlete_events (id, user_id, event_on, kind, title)
            VALUES (gen_random_uuid(), ?, current_date - 1, 'RACE', 'Mezza di ieri')
            """,
            """
            INSERT INTO athlete_results (id, user_id, event_id, happened_on, duration_s, distance_m)
            SELECT gen_random_uuid(), e.user_id, e.id, e.event_on, 6127, 21100
              FROM athlete_events e WHERE e.user_id = ? AND e.title = 'Mezza di ieri'
            """,
            """
            INSERT INTO macro_cycles (id, user_id, goal, race_on, started_on, status, days_per_week)
            VALUES (gen_random_uuid(), ?, 'HALF_MARATHON', current_date + 60, current_date - 30, 'ACTIVE', 5)
            """,
            """
            INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, duration_min, status, session_kind,
                                          macro_cycle_id)
            SELECT gen_random_uuid(), ?, CASE WHEN d % 3 = 0 THEN 'STRENGTH' ELSE 'RUNNING' END, current_date - d, 60,
                   CASE WHEN d > 0 THEN 'DONE' ELSE 'PLANNED' END,
                   CASE WHEN d % 3 = 0 THEN 'STRENGTH' ELSE 'EASY_RUN' END,
                   CASE WHEN d <= 30 THEN (SELECT id FROM macro_cycles WHERE user_id = ? AND status = 'ACTIVE') END
              FROM generate_series(-60, 364) d
            """,
            """
            INSERT INTO nutrition_entries (id, user_id, logged_on, description, kcal, carbs_g, protein_g, fat_g, source)
            SELECT gen_random_uuid(), ?, current_date - d, 'Pasto ' || m, 600, 70, 30, 20, 'TEXT'
              FROM generate_series(0, 364) d, generate_series(1, 3) m
            """,
            """
            INSERT INTO daily_check_ins (user_id, check_in_date, sleep_quality, fatigue_level, soreness_level,
                                         stress_level, motivation_level, soreness_areas_mask)
            SELECT ?, current_date - d, 3, 3, 1, 3, 3, 0 FROM generate_series(0, 364) d
            """,
            "INSERT INTO weight_entries (user_id, weighed_on, weight_kg) "
                    + "SELECT ?, current_date - d, 70 FROM generate_series(0, 364, 3) d",
            """
            INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
            SELECT ?, 'HEALTHKIT', current_date - d, 'Europe/Rome', 9000, now() FROM generate_series(0, 364) d
            """,
            """
            INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, observed_at)
            SELECT ?, 'HEALTHKIT', current_date - d, 'Europe/Rome', 420, now() FROM generate_series(0, 364) d
            """,
            """
            INSERT INTO ai_memory (id, user_id, content, embedding, source)
            SELECT gen_random_uuid(), ?, 'Nota ' || n,
                   CAST(CAST(array_fill((n % 7) / 10.0 + 0.01, ARRAY[1536]) AS real[]) AS vector), 'CHAT_NOTE'
              FROM generate_series(1, 30) n
            """,
            """
            INSERT INTO athlete_records (id, user_id, area, label, measure, value)
            SELECT gen_random_uuid(), ?, 'RUN', 'Record ' || r, 'TIME', 1000 + r FROM generate_series(1, 10) r
            """,
            "INSERT INTO athlete_injuries (id, user_id, name, started_on) "
                    + "VALUES (gen_random_uuid(), ?, 'Polpaccio destro', current_date - 10)",
            """
            INSERT INTO week_targets (user_id, week_monday, discipline, weekly_sessions)
            SELECT ?, CAST(date_trunc('week', current_date) AS date) - 7 * w, 'RUNNING', 3 FROM generate_series(0, 51) w
            """,
            """
            INSERT INTO chat_conversations (id, user_id, title, created_at)
            VALUES (gen_random_uuid(), ?, 'Conversazione', now() - interval '15 days')
            """,
            """
            INSERT INTO chat_messages (id, conversation_id, user_id, role, content, created_at)
            SELECT gen_random_uuid(), cc.id, cc.user_id, CASE WHEN m % 2 = 0 THEN 'USER' ELSE 'ASSISTANT' END,
                   'Testo del messaggio di prova.', cc.created_at + m * interval '1 minute'
              FROM chat_conversations cc, generate_series(1, 50) m WHERE cc.user_id = ?
            """);
}
