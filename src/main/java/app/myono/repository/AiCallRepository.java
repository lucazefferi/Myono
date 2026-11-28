package app.myono.repository;

import app.myono.model.AiCall;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** The shared ledger of billed model calls, across every feature that makes one. */
public interface AiCallRepository extends JpaRepository<AiCall, UUID> {

    /**
     * Ogni chiamata dell'atleta da un istante, in ordine di tempo, con la sua corsia e i suoi token: quello che i secchi
     * leggono ({@code AllowanceBucket}, 04/11), tutte le corsie in una lettura sola. Le ultime ventiquattro ore, sull'indice
     * {@code (user_id, created_at)}: per un atleta qualche decina di righe, qualche centinaio con le note e i controlli.
     *
     * <p>I token sono null per una riga che non li ha ancora scritti - una chiamata in volo, o una fallita - e non zero
     * (14/11): il tetto le conta alla stima della loro corsia ({@code AiBudgetGuard.estimateOf}), e uno zero le avrebbe
     * fatte passare per gratis. Con il modello, la cache e l'uscita (22/11): la spesa in dollari di oggi per il tetto del
     * piano ({@code MonthlySpend}) si calcola da qui, senza un'altra lettura.
     */
    @Query("""
            SELECT new app.myono.repository.AiCallMoment(c.createdAt, c.feature,
                       CASE WHEN c.inputTokens IS NULL AND c.outputTokens IS NULL THEN CAST(NULL AS Long)
                            ELSE CAST(COALESCE(c.inputTokens, 0) + COALESCE(c.outputTokens, 0) AS Long) END,
                       c.model, CAST(c.cachedInputTokens AS Long), CAST(c.outputTokens AS Long))
            FROM AiCall c WHERE c.userId = :userId AND c.createdAt > :since
            ORDER BY c.createdAt
            """)
    java.util.List<AiCallMoment> momentsFor(@Param("userId") UUID userId, @Param("since") Instant since);

    /**
     * Calls of one kind in a window, for the one lane still counted per day: the work done at night
     * ({@code AiBudgetGuard.reserveService}). Every lane of the athlete is a bucket since 04/11, read from
     * {@link #momentsFor}.
     */
    @Query("""
            SELECT count(c) FROM AiCall c
            WHERE c.userId = :userId AND c.createdAt > :since AND c.feature LIKE :prefix
            """)
    long countWithPrefixFor(@Param("userId") UUID userId, @Param("since") Instant since,
            @Param("prefix") String prefix);

    /**
     * The same count across every athlete, for the platform-wide ceiling.
     *
     * <p>The one query in this application that is deliberately not scoped to a tenant, because the
     * question it answers is about the whole deployment's spending rather than one person's. It
     * returns a number and nothing else — no ids, no rows — so it cannot leak anything about who
     * spent it.
     *
     * <p>Two lanes stay out, embeddings and the second check of an answer: both are parts of an
     * answer already counted, not calls of their own ({@code AiBudgetGuard.CHECK_PREFIX}).
     */
    @Query("""
            SELECT count(c) FROM AiCall c
            WHERE c.createdAt > :since AND c.feature NOT LIKE :excludedPrefix
              AND c.feature NOT LIKE :alsoExcluded
            """)
    long countCappedAcrossAllUsers(@Param("since") Instant since,
            @Param("excludedPrefix") String excludedPrefix, @Param("alsoExcluded") String alsoExcluded);

    /**
     * Calls of one kind by everybody, for a share of the platform ceiling: the service lane may take
     * at most a part of it, so the night can never spend the day (scan S-007).
     */
    @Query("""
            SELECT count(c) FROM AiCall c
            WHERE c.createdAt > :since AND c.feature LIKE :prefix
            """)
    long countWithPrefixAcrossAllUsers(@Param("since") Instant since, @Param("prefix") String prefix);

    /**
     * What the calls cost per model, since the start of a month, with the part since the start of a
     * day apart: tokens in (the cached ones included), of which cached, and out.
     *
     * <p>For the menu of the admins ({@code ADMIN_ACCOUNTS}) (04/10, Luca: «un conteggio nel menu
     * laterale di token giornalieri spesi e token mensili spesi»). One query for the two periods - the
     * day is inside the month - on the {@code (user_id, created_at)} index. A failed call wrote no
     * tokens and adds nothing.
     */
    interface ModelSpend {
        String getModel();

        Long getTodayInput();

        Long getTodayCached();

        Long getTodayOutput();

        Long getMonthInput();

        Long getMonthCached();

        Long getMonthOutput();
    }

    /** {@link ModelSpend} for one athlete's calls. */
    @Query("""
            SELECT c.model AS model,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.inputTokens END), 0) AS todayInput,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.cachedInputTokens END), 0) AS todayCached,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.outputTokens END), 0) AS todayOutput,
                   COALESCE(SUM(c.inputTokens), 0) AS monthInput,
                   COALESCE(SUM(c.cachedInputTokens), 0) AS monthCached,
                   COALESCE(SUM(c.outputTokens), 0) AS monthOutput
            FROM AiCall c
            WHERE c.userId = :userId AND c.createdAt >= :month
            GROUP BY c.model
            """)
    java.util.List<ModelSpend> spendByModelFor(@Param("userId") UUID userId, @Param("month") Instant month,
            @Param("day") Instant day);

    /**
     * {@link ModelSpend} for everybody's calls: what the deployment as a whole is spending, which is
     * what ends up on the bill. Like {@link #countCappedAcrossAllUsers} it is not scoped to a tenant on
     * purpose, and returns sums per model and nothing else - no ids, no rows.
     */
    @Query("""
            SELECT c.model AS model,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.inputTokens END), 0) AS todayInput,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.cachedInputTokens END), 0) AS todayCached,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :day THEN c.outputTokens END), 0) AS todayOutput,
                   COALESCE(SUM(c.inputTokens), 0) AS monthInput,
                   COALESCE(SUM(c.cachedInputTokens), 0) AS monthCached,
                   COALESCE(SUM(c.outputTokens), 0) AS monthOutput
            FROM AiCall c
            WHERE c.createdAt >= :month
            GROUP BY c.model
            """)
    java.util.List<ModelSpend> spendByModelAcrossAllUsers(@Param("month") Instant month,
            @Param("day") Instant day);

    /**
     * Quello che {@link #spentInTheMonthBefore} restituisce: un modello, quanto hanno speso le sue righe nel mese e nella
     * settimana (in entrata, di cui in cache, in uscita), e quante domande e foto nella settimana.
     */
    interface MonthSpend {
        String getModel();

        Long getMonthInput();

        Long getMonthCached();

        Long getMonthOutput();

        Long getWeekInput();

        Long getWeekCached();

        Long getWeekOutput();

        Long getWeekQuestions();

        Long getWeekPhotos();

        /** In entrata, nella settimana, le sole chiamate che l'app fa da sola ({@code AiBudgetGuard.isUnprompted}). */
        Long getWeekUnpromptedInput();

        Long getWeekUnpromptedCached();

        Long getWeekUnpromptedOutput();
    }

    /**
     * Quello che un atleta ha speso nel mese del suo piano prima di oggi, per modello, con la parte della settimana a parte;
     * e quante domande e quante foto ha fatto nella settimana (lotto 4, i tetti per piano: DECISIONI 2026-11-21 (8); le foto
     * a settimana dal 24/11, DA-FARE §107). Le righe di oggi non ci sono ({@code < :day}): quelle le legge {@link #momentsFor}, che il guardiano legge
     * comunque, e la parte prima di oggi non cambia più, quindi chi chiama la tiene in memoria (una lettura al giorno per
     * atleta, non una per chiamata).
     *
     * <p><b>E la parte della settimana che l'app spende da sola</b> (27/11, {@code AiBudgetGuard.isUnprompted}): la corsia
     * dei commenti ({@code advice:}, il bottone del cibo compreso), i messaggi della giornata ({@code service:day-}) e la domanda su una nota
     * ({@code service:note-follow-up}), per il tetto del {@code AiBudgetGuard.UNPROMPTED_SHARE_PERCENT}%. I tre modelli sono
     * scritti qui come testo, e {@code TheUnpromptedShareIsOneRuleTest} li tiene uguali a quelli di Java.
     *
     * <p>Una domanda della settimana è un messaggio in chat, la riga {@code chat} ({@code AiBudgetGuard.CHAT_FEATURE}; Luca,
     * 22/11: «Solo i messaggi in chat»), non ogni riga senza corsia; una foto una riga della corsia {@code photo:}, e una foto che
     * il modello non ha letto non c'è più (è passata alla corsia {@code unread:}, {@code AiBudgetGuard.photoUnread}), ma i suoi
     * token restano nella spesa. Una domanda fallita è una domanda tentata, come nei secchi, e non costa niente (nessun token). Sull'indice {@code (user_id, created_at)}: un mese di un atleta, sommato nel database.
     *
     * @param month l'inizio del mese (il più tardi fra il primo giorno e la partenza del piano)
     * @param week  l'inizio della settimana, mai prima di {@code month}
     * @param day   l'inizio di oggi, escluso
     * @param chat  la funzione dei messaggi in chat, le sole righe che contano fra le domande della settimana
     */
    @Query("""
            SELECT c.model AS model,
                   COALESCE(SUM(c.inputTokens), 0) AS monthInput,
                   COALESCE(SUM(c.cachedInputTokens), 0) AS monthCached,
                   COALESCE(SUM(c.outputTokens), 0) AS monthOutput,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :week THEN c.inputTokens END), 0) AS weekInput,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :week THEN c.cachedInputTokens END), 0) AS weekCached,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :week THEN c.outputTokens END), 0) AS weekOutput,
                   SUM(CASE WHEN c.createdAt >= :week AND c.feature = :chat THEN 1 ELSE 0 END) AS weekQuestions,
                   SUM(CASE WHEN c.createdAt >= :week AND c.feature LIKE 'photo:%' THEN 1 ELSE 0 END) AS weekPhotos,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :week AND (c.feature LIKE 'advice:%'
                       OR c.feature LIKE 'service:day-%' OR c.feature = 'service:note-follow-up')
                       THEN c.inputTokens END), 0) AS weekUnpromptedInput,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :week AND (c.feature LIKE 'advice:%'
                       OR c.feature LIKE 'service:day-%' OR c.feature = 'service:note-follow-up')
                       THEN c.cachedInputTokens END), 0) AS weekUnpromptedCached,
                   COALESCE(SUM(CASE WHEN c.createdAt >= :week AND (c.feature LIKE 'advice:%'
                       OR c.feature LIKE 'service:day-%' OR c.feature = 'service:note-follow-up')
                       THEN c.outputTokens END), 0) AS weekUnpromptedOutput
            FROM AiCall c
            WHERE c.userId = :userId AND c.createdAt >= :month AND c.createdAt < :day
            GROUP BY c.model
            """)
    java.util.List<MonthSpend> spentInTheMonthBefore(@Param("userId") UUID userId, @Param("month") Instant month,
            @Param("week") Instant week, @Param("day") Instant day, @Param("chat") String chat);

    /**
     * {@link ModelSpend} with the athlete it belongs to, for the «Utenti» page of the admins: read per page and from each
     * athlete's own month by {@code AdminUsersRepository.spendFrom}, which needs an array per athlete that JPQL cannot
     * take, and priced by {@code AiSpendMeter.forAthletes}.
     */
    interface UserModelSpend extends ModelSpend {
        UUID getUserId();
    }

    /** What {@link #tokensByFeatureSince} returns: one feature, the tokens its rows wrote, and its rows without any. */
    interface FeatureTokens {
        String getFeature();

        Long getSpent();

        Long getUnanswered();
    }

    /**
     * Tokens spent by everybody since the instant, per feature, for the platform's token ceiling; and, apart, how many rows
     * written after {@code inFlightSince} have none yet - a call that may still be in flight - which the ceiling counts at
     * their lane's estimate ({@code AiBudgetGuard.estimateOf}, 14/11). An older row without tokens is a call that failed
     * and weighs nothing: an hour of the provider down left a day of estimates and switched the coach off for everybody.
     * A row with a model and no tokens is an answer that came without its usage block, and counts at the estimate however
     * old (22/11, {@code AiBudgetGuard.weighsItsEstimate}): it was paid for. It used to be one sum in which those rows were zero, so twenty calls in
     * flight weighed nothing. Grouped in the database: a few dozen features, never the rows. Like
     * {@link #countCappedAcrossAllUsers} it is not scoped to a tenant on purpose, and returns sums and nothing else.
     */
    @Query("""
            SELECT c.feature AS feature,
                   COALESCE(SUM(COALESCE(c.inputTokens, 0) + COALESCE(c.outputTokens, 0)), 0) AS spent,
                   SUM(CASE WHEN c.inputTokens IS NULL AND c.outputTokens IS NULL
                                 AND (c.createdAt > :inFlightSince OR c.model IS NOT NULL)
                            THEN 1 ELSE 0 END) AS unanswered
            FROM AiCall c WHERE c.createdAt > :since
            GROUP BY c.feature
            """)
    java.util.List<FeatureTokens> tokensByFeatureSince(@Param("since") Instant since,
            @Param("inFlightSince") Instant inFlightSince);

    /**
     * Drops ledger rows older than a cut-off, in bounded slices.
     *
     * <p>The ledger is written on every billed call and, until this existed, was never pruned: the
     * table grew for the life of the deployment and the global count on the hot path grew with it.
     * Nothing reads a row older than a day — every cap is daily — so keeping months of them buys
     * only the ability to answer a billing question after the fact.
     *
     * <p>Sliced rather than one big DELETE. A single statement over a year of rows takes one long
     * transaction, a lot of WAL and a table-wide lock footprint at exactly the hour other
     * housekeeping runs; the caller loops over this instead and can stop whenever it likes.
     *
     * @param limit how many rows this call may delete at most
     * @return how many it actually deleted, so the caller knows whether to come back
     */
    @Modifying
    @Transactional
    @Query(value = """
            DELETE FROM ai_calls
            WHERE id IN (SELECT id FROM ai_calls WHERE created_at < :before LIMIT :limit)
            """, nativeQuery = true)
    int deleteOlderThan(@Param("before") Instant before, @Param("limit") int limit);

    /**
     * Sposta la riga di una foto che il modello non ha letto dalla corsia delle foto a quella delle foto non lette
     * ({@code AiBudgetGuard.photoUnread}, 24/11): il nome della funzione resta, cambia il prefisso. Solo una riga che è
     * ancora una foto, per id: una seconda chiamata non fa niente.
     */
    @Modifying
    @Transactional
    @Query(value = """
            UPDATE ai_calls SET feature = :unread || substring(feature FROM length(:photo) + 1)
            WHERE id = :id AND starts_with(feature, :photo)
            """, nativeQuery = true)
    int markPhotoUnread(@Param("id") UUID id, @Param("photo") String photo, @Param("unread") String unread);

    /**
     * Writes what a call cost, once it has answered.
     *
     * <p>A second step, and it has to be: the row is created before the provider is contacted - so
     * that a provider failing on every attempt still spends the athlete's attempts - and at that
     * moment there are no tokens to write. What lands here is the {@code usage} block the provider
     * returns - with the part of the input the provider had cached (V117) - plus the model that
     * actually answered.
     *
     * <p>A targeted update rather than reading the row, changing it and saving it back. Four
     * columns on one row by primary key, on a path that runs after every model call: a
     * read-modify-write would be two statements and an entity held in the persistence context for
     * no reason.
     *
     * <p>Silent when the id is not there. The token ceilings read these columns, and a row whose update never landed
     * keeps counting at its lane's estimate ({@code AiBudgetGuard.estimateOf}). A failure to record what something cost
     * must never be the reason an athlete does not get their answer.
     */
    @Modifying
    @Transactional
    @Query("""
            UPDATE AiCall c
            SET c.inputTokens = :inputTokens, c.outputTokens = :outputTokens,
                c.cachedInputTokens = :cachedInputTokens, c.model = :model
            WHERE c.id = :id
            """)
    int recordSpend(@Param("id") UUID id,
            @Param("inputTokens") Integer inputTokens,
            @Param("outputTokens") Integer outputTokens,
            @Param("cachedInputTokens") Integer cachedInputTokens,
            @Param("model") String model);
}
