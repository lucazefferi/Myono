package app.hybrx.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * One athlete's dated intentions.
 *
 * <p>Every finder takes the tenant id, as everything in this package does (spec §7.6). There is
 * deliberately no way to read a planned session by its id alone: the id travels in a URL, and a
 * lookup without the athlete is how somebody else's week becomes readable to anyone who guesses.
 *
 * <p>Ordered by day and then by time, with the timeless sessions first inside a day. That order is
 * written in JPQL rather than in a derived method name because "nulls first" cannot be spelled in
 * one, and the alternative — sorting in Java after the fetch — would be a second definition of the
 * order for somebody to change independently of this one.
 */
public interface PlannedSessionRepository extends JpaRepository<PlannedSession, UUID> {

    Optional<PlannedSession> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Several of this athlete's sessions at once. The athlete is in the query and not in a filter
     * afterwards: the week's rearrangement read them with {@code findAllById} and dropped the other
     * athletes' rows in Java (scan, giro 3, S-172), the one read in the project that did.
     */
    List<PlannedSession> findByUserIdAndIdIn(UUID userId, java.util.Collection<UUID> ids);

    /**
     * A span of days, in the order the athlete reads them.
     *
     * <p>The span is in the athlete's own calendar and is worked out by the caller: this repository
     * is given two dates and never a zone, so exactly one place decides where an athlete's day
     * begins. Bounded rather than open-ended for the same reason every list here is — a page that
     * grows with the account eventually stops loading.
     */
    @Query("""
            select p from PlannedSession p
            where p.userId = :userId and p.plannedOn between :from and :to
            order by p.plannedOn asc, p.plannedAt asc nulls first, p.id asc
            """)
    List<PlannedSession> between(UUID userId, LocalDate from, LocalDate to);

    /**
     * Le sedute da fare di una scheda che non sono di nessun piano, da {@code from}: le metteva in calendario la creazione
     * guidata fino al 31/10, senza un piano che le mostrasse (Luca: *«Il piano palestra non appare quindi non posso
     * cancellarlo»*). Limitate dal tetto delle sedute aperte ({@code PlannedSessionService.MOST_OPEN_SESSIONS}).
     */
    @Query("""
            select p from PlannedSession p
            where p.userId = :userId and p.status = app.hybrx.model.PlannedStatus.PLANNED
              and p.macroCycleId is null and p.planId is not null and p.plannedOn >= :from
            """)
    List<PlannedSession> looseCards(UUID userId, LocalDate from);

    /**
     * Le sedute scritte a mano ancora da fare, in una finestra di giorni e nelle discipline date: quelle che un piano nuovo
     * della stessa disciplina conta fra le sue (Luca, 02/11: *«Le sedute scritte a mano devono contare come piano, e se
     * l'utente crea un piano di allenamento deve integrare quelle sedute se sono della stessa disciplina del piano»*;
     * `docs/lavoro/DA-FARE.md` §65, passo 0).
     *
     * <p>«A mano» vuol dire di nessun piano ({@code macro_cycle_id} vuoto), con o senza una scheda: una scheda messa in
     * calendario dalla creazione guidata prima del 31/10 è una seduta che l'atleta ha già, come una scritta nel foglio. Solo
     * {@code PLANNED}: una fatta o saltata non occupa più niente. Una query sola sulla finestra, non {@link #between}
     * filtrata in Java: chi conta le sedute di dodici settimane le legge tutte insieme.
     */
    @Query("""
            select p from PlannedSession p
            where p.userId = :userId and p.status = app.hybrx.model.PlannedStatus.PLANNED
              and p.macroCycleId is null and p.plannedOn between :from and :to and p.sport in :sports
            order by p.plannedOn asc, p.plannedAt asc nulls first, p.id asc
            """)
    List<PlannedSession> handWrittenBetween(UUID userId, LocalDate from, LocalDate to,
            java.util.Collection<SportType> sports);

    /**
     * The next few still open, soonest first.
     *
     * <p>From a day rather than from an instant: a session planned for this morning is still the next
     * one at eleven o'clock, and dropping it at midday would blank the card on the day it matters
     * most.
     *
     * <p><b>Cinque, e non piu' tre.</b> Erano tre perche' il riquadro ne mostrava una - la prima -
     * e la pagina mostra la settimana da se'. Adesso il riquadro mostra la GIORNATA intera
     * ("piu' attivita' programmate nella stessa giornata vanno condensate in una singola pillola"),
     * quindi il limite non e' piu' "quante se ne disegnano": e' quante sedute puo' avere un giorno
     * prima che tagliarne una si veda. Tre sono poche - corsa, palestra e camminata sono una
     * giornata normale, e la quarta riga sarebbe gia' del giorno dopo e non verrebbe letta.
     */
    @Query("""
            select p from PlannedSession p
            where p.userId = :userId and p.status = app.hybrx.model.PlannedStatus.PLANNED
              and p.plannedOn >= :from
            order by p.plannedOn asc, p.plannedAt asc nulls first
            limit 5
            """)
    List<PlannedSession> nextOpen(UUID userId, LocalDate from);

    /**
     * L'ultimo giorno su cui questo atleta ha scritto qualcosa.
     *
     * <p>Serve a sapere fin dove ha senso sfogliare la settimana dell'agenda: <i>«tutte quelle del
     * piano di allenamento, quindi se sono 12 settimane devo poter scorrere di dodici settimane»</i>.
     * Il numero non si chiede al blocco di preparazione ma alle sedute stesse, perché l'agenda
     * mostra anche quello che il blocco non ha scritto — una gara aggiunta a mano fra sei mesi, una
     * seduta spostata oltre la fine del programma — e un limite preso dal blocco le taglierebbe
     * fuori dalla pagina in cui si correggono.
     *
     * <p>Una riga e un {@code max} su una colonna indicizzata: costa quanto contare.
     */
    @Query("select max(p.plannedOn) from PlannedSession p where p.userId = :userId")
    Optional<LocalDate> furthestPlanned(UUID userId);

    /**
     * The sessions still open on a day and in a discipline: the candidates a landed workout fulfils.
     *
     * <p>Only {@code PLANNED} rows. A session the athlete deliberately skipped must not be revived by
     * a workout that happens to share its day, and one already fulfilled must not be fulfilled again
     * by a second workout — that second workout is training on top of the plan, which is a different
     * fact and one the coach should be able to see as such.
     *
     * <p><b>Nell'ordine della home</b> (lotto 1b, 10/10), come {@link #between}: ora e id. La prima di questa lista e' quella
     * che un allenamento chiude, e «Inizia» sulla home sta sulla prima della sua; senza un ordine per lo stesso giorno le
     * due liste potevano non coincidere, e una corsa partita dalla seduta del mattino chiudeva quella della sera.
     */
    @Query("""
            select p from PlannedSession p
            where p.userId = :userId and p.plannedOn = :day and p.sport = :sport and p.status = :status
            order by p.plannedAt asc nulls first, p.id asc
            """)
    List<PlannedSession> findByUserIdAndPlannedOnAndSportAndStatus(
            UUID userId, LocalDate day, SportType sport, PlannedStatus status);

    /**
     * The sessions a particular workout closed: whether it already closed one, before a session
     * planned on its day takes it ({@code closeIfAlreadyDone}).
     *
     * <p>A list rather than an Optional. Nothing should ever record two sessions against one workout —
     * fulfilment takes the oldest open match and closes exactly one — but a repository that returns
     * one row and finds two throws, and the athlete would meet that as an error page.
     */
    List<PlannedSession> findByUserIdAndDoneActivityId(UUID userId, UUID doneActivityId);

    /**
     * The sessions these workouts closed, reopened when they are deleted: one from the home or a
     * whole source withdrawn, one query for each thousand workouts (S-196).
     *
     * <p>By the activity id rather than by the day: only the session a workout actually fulfilled goes
     * back to open. A second session on the same day, closed by a different workout, is none of its
     * business.
     */
    List<PlannedSession> findByUserIdAndDoneActivityIdIn(UUID userId, java.util.Collection<UUID> doneActivityIds);

    /**
     * Le sedute scritte da un blocco di preparazione, da un giorno in avanti.
     *
     * <p>Serve a risalvare un programma senza raddoppiare l'agenda: queste si tolgono e si
     * riscrivono. Da un giorno in avanti e non tutte, perché il passato non si riscrive — una seduta
     * di mercoledì scorso è un fatto, anche se il programma che la conteneva è cambiato.
     *
     * <p>L'atleta è nella query come ovunque qui: l'id del blocco da solo basterebbe a trovarle, e
     * proprio per questo scriverlo da solo sarebbe l'unica query di questo pacchetto che si fida di
     * un identificativo invece che di chi lo chiede.
     */
    List<PlannedSession> findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(
            UUID userId, UUID macroCycleId, LocalDate from);

    /**
     * Tutte le sedute scritte da un blocco, senza limite di data.
     *
     * <p>Diversa da quella qui sopra, e la differenza è tutta nel verbo: quella serve a
     * <b>risalvare</b> un programma, e il passato non si risalva; questa serve a <b>eliminarlo</b>,
     * e un piano eliminato non deve lasciare dietro di sé le sedute di tre settimane fa che nessuno
     * ha fatto. Cosa se ne fa di ciascuna riga lo decide il servizio, che è l'unico posto in cui sta
     * scritto che una seduta già eseguita sopravvive al piano che l'aveva prevista.
     */
    List<PlannedSession> findByUserIdAndMacroCycleId(UUID userId, UUID macroCycleId);

    /**
     * Se un piano ha sedute fra due giorni in uno stato: la regola dell'arresto di un piano «Sempre» (V152) chiede se
     * nelle ultime tre settimane ce n'erano, e se una e' stata fatta.
     */
    boolean existsByUserIdAndMacroCycleIdAndStatusInAndPlannedOnBetween(UUID userId, UUID macroCycleId,
            java.util.Collection<app.hybrx.model.PlannedStatus> statuses, LocalDate from, LocalDate to);

    /**
     * Le sedute di un piano scritte per i giorni fra due date ({@code plan_day}, V150): i posti della settimana tipo che
     * hanno gia' la loro seduta, ovunque l'atleta l'abbia spostata. Per la finestra mobile e la pagina del piano, che
     * guardano poche settimane: un piano «Sempre» di due anni non si legge intero.
     */
    List<PlannedSession> findByUserIdAndMacroCycleIdAndPlanDayBetween(UUID userId, UUID macroCycleId, LocalDate from,
            LocalDate to);

    /**
     * Le sedute di un piano fra due giorni: una settimana della sua pagina (DA-FARE §37 L2). Per data, sull'indice
     * {@code idx_planned_sessions_cycle}: un piano di un anno non si legge intero per mostrarne sette giorni.
     */
    List<PlannedSession> findByUserIdAndMacroCycleIdAndPlannedOnBetweenOrderByPlannedOnAscIdAsc(
            UUID userId, UUID macroCycleId, LocalDate from, LocalDate to);

    /**
     * Quante sedute tiene in agenda ciascun piano, in una query sola.
     *
     * <p>Serve all'elenco dei piani, che esiste perché <i>"più piani di allenamento generano più
     * allenamenti che si sovrappongono"</i>: senza questi numeri l'elenco direbbe che ci sono tre
     * piani e non quale dei tre sta riempiendo il mese.
     *
     * <p>Raggruppata invece che contata piano per piano: due conteggi derivati per riga sarebbero
     * dodici query per sei piani. Il giorno da cui contare arriva da chi chiama, come ovunque qui —
     * questa interfaccia non conosce fusi orari.
     */
    @Query("""
            select new app.hybrx.dto.PlanSessionCount(
                p.macroCycleId,
                count(p),
                sum(case when p.plannedOn >= :from then 1L else 0L end),
                sum(case when p.status = app.hybrx.model.PlannedStatus.DONE then 1L else 0L end))
            from PlannedSession p
            where p.userId = :userId and p.macroCycleId is not null
            group by p.macroCycleId
            """)
    List<app.hybrx.dto.PlanSessionCount> countByCycle(UUID userId, LocalDate from);

    /**
     * Le sedute in calendario fra due giorni, sport per sport, e quante sono fatte.
     *
     * <p>Per la casella «Questa settimana» della home: da quando Luca l'ha vista contare solo gli
     * obiettivi della pagina Discipline (01/10), il suo denominatore e' il calendario, qualunque
     * sezione l'abbia scritto - il piano di una gara, l'agenda, «Programma una settimana». Raggruppata
     * nel database: una settimana sono una manciata di righe, ma contarle in Java vorrebbe dire
     * caricarle tutte per due numeri.
     */
    @Query("""
            select new app.hybrx.dto.PlannedWeekCount(
                p.sport,
                count(p),
                sum(case when p.status = app.hybrx.model.PlannedStatus.DONE then 1L else 0L end))
            from PlannedSession p
            where p.userId = :userId and p.plannedOn between :from and :to
            group by p.sport
            """)
    List<app.hybrx.dto.PlannedWeekCount> countBySportBetween(UUID userId, LocalDate from, LocalDate to);

    /**
     * I test segnati fra due giorni che in calendario non hanno una seduta della loro disciplina quel giorno, sport per
     * sport: per la casella «Questa settimana», che li conta fra le programmate (07/11, Luca: <i>«il test di corsa non viene
     * conteggiato nel programma, un test va considerato come un allenamento qualsiasi solo con inserimento dei
     * risultati»</i>). Un test con la sua seduta (i piani dal 05/11) è già contato da {@link #countBySportBetween}; uno
     * segnato da solo, o da un piano di prima, no. Le fatte restano zero qui: le conta l'allenamento di quel giorno.
     */
    @Query("""
            select new app.hybrx.dto.PlannedWeekCount(e.sport, count(e), 0L)
            from AthleteEvent e
            where e.userId = :userId and e.kind = app.hybrx.model.EventKind.TEST and e.sport is not null
              and e.eventOn between :from and :to
              and not exists (select 1 from PlannedSession p
                              where p.userId = e.userId and p.sport = e.sport and p.plannedOn = e.eventOn)
            group by e.sport
            """)
    List<app.hybrx.dto.PlannedWeekCount> testsWithoutTheirSessionBetween(UUID userId, LocalDate from, LocalDate to);

    /** How many are still open, for the per-athlete ceiling. Counted rather than fetched and sized. */
    long countByUserIdAndStatus(UUID userId, PlannedStatus status);
}
