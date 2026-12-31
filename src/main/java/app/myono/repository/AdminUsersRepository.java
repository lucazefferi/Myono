package app.myono.repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.NewUsers;

/**
 * La pagina «Utenti» degli admin (DECISIONI 2026-11-21 (8), regola 9; lotto 2 di DA-FARE §97): l'elenco degli account con
 * le loro aperture, i cambi di piano e di stato, e il registro di quei cambi ({@code account_changes}, V246).
 *
 * <p><b>Non è di un atleta, di proposito</b>: è la pagina che fa vedere agli admin i dati degli altri, e solo a loro
 * ({@code AdminGate}, a ogni richiesta). Le scritture prendono l'id dell'account dall'indirizzo e lo controllano nel
 * servizio ({@code AdminUsers}), che rifiuta l'altro admin prima di arrivare qui.
 */
@Repository
public class AdminUsersRepository {

    private final JdbcTemplate jdbc;

    public AdminUsersRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Una riga dell'elenco: l'account com'è salvato, le sue aperture di oggi, e i due totali di tutto l'elenco. Le aperture
     * e la spesa del mese no: il mese è quello del piano di ogni atleta (dal suo rinnovo), che si calcola in Java
     * ({@code RenewalMonth}), e arrivano dopo con una query per pagina ({@link #monthOpens}, {@link #spendFrom}).
     *
     * @param planSince  il giorno in cui un admin ha assegnato il piano, o null
     * @param todayOpens le aperture di oggi
     * @param lastSeenAt l'ora dell'ultimo accesso ({@code users.last_seen_at}, V247: l'ultima apertura contata o l'ultimo
     *                   accesso con la password), o null se non è mai stata registrata
     * @param lastSeenOn il dispositivo di quell'accesso ({@code users.last_seen_on}, V255): {@code IPHONE}, {@code ANDROID}
     *                   o {@code WEB}, o null per gli accessi di prima del 26/11
     * @param pending    quanti account sono in attesa, in tutto l'elenco (anche con una ricerca)
     * @param enrolled   quanti sono iscritti (tutti gli altri), in tutto l'elenco (anche con una ricerca)
     * @param matches    quante righe trova la ricerca, in tutte le pagine (senza ricerca, tutto l'elenco)
     * @param planAnchor il giorno vero del piano ({@code users.plan_anchor}, V259, 28/11): l'ultimo cambio verso un piano
     *                   diverso, che riassegnare lo stesso piano non sposta; {@code planSince} se non è mai stato scritto
     * @param signupPhone il telefono detto all'iscrizione ({@code users.signup_phone}, V311), o null
     * @param isNew      iscritto dopo l'ultimo «OK, li ho visti» dell'admin che guarda
     * @param newestAt   l'iscrizione più recente fra i nuovi di tutte le pagine, o null se non ce ne sono
     */
    public record Row(UUID id, String displayName, String email, String status, String plan, boolean adminLivesPlan,
            Instant trialEndsAt, Instant planSince, Instant createdAt, long todayOpens, Instant lastSeenAt,
            String lastSeenOn, long pending, long enrolled, long matches, Instant planAnchor, String signupPhone,
            boolean isNew, Instant newestAt) {

        /** Uno che non è un nuovo utente: per le prove che costruiscono una riga a mano. */
        public Row(UUID id, String displayName, String email, String status, String plan, boolean adminLivesPlan,
                Instant trialEndsAt, Instant planSince, Instant createdAt, long todayOpens, Instant lastSeenAt,
                String lastSeenOn, long pending, long enrolled, long matches, Instant planAnchor) {
            this(id, displayName, email, status, plan, adminLivesPlan, trialEndsAt, planSince, createdAt, todayOpens,
                    lastSeenAt, lastSeenOn, pending, enrolled, matches, planAnchor, null, false, null);
        }

        /** Senza il giorno vero del piano, che è allora {@code planSince}: per le prove che costruiscono una riga a mano. */
        public Row(UUID id, String displayName, String email, String status, String plan, boolean adminLivesPlan,
                Instant trialEndsAt, Instant planSince, Instant createdAt, long todayOpens, Instant lastSeenAt,
                String lastSeenOn, long pending, long enrolled, long matches) {
            this(id, displayName, email, status, plan, adminLivesPlan, trialEndsAt, planSince, createdAt, todayOpens,
                    lastSeenAt, lastSeenOn, pending, enrolled, matches, planSince);
        }
    }

    /**
     * Una pagina dell'elenco, in una query sola con le aperture di ogni riga (mai una query per riga): prima i nuovi
     * utenti, dal più recente, finché chi guarda non preme «OK, li ho visti»; poi chi è in attesa, dal più recente; poi gli
     * altri per ultimo accesso, e in fondo chi non è mai entrato (Davide, 31/12: <i>«elenca non per ordine cronologico ma
     * per ultimo accesso»</i>; dal 16/12 venivano prima gli ultimi approvati). L'id chiude ogni pari merito, o una riga cambia pagina fra una richiesta e l'altra.
     *
     * <p><b>La ricerca</b> (Luca, 22/11: <i>«metti anche campo per inserire nome da cercare»</i>): ogni parola deve stare nel
     * nome o nell'email, in qualunque ordine, senza badare alle maiuscole - «zefferi luca» trova «Luca Zefferi». Le parole
     * arrivano come pattern già pronti ({@link #containing}), con {@code %} e {@code _} protetti: una parola è un pezzo di
     * testo, non un pattern. Nessun indice: {@code ILIKE '%…%'} legge la tabella, che per la pagina di due admin con
     * qualche migliaio di account è niente. I due totali restano quelli di tutto l'elenco; {@code matches} conta i trovati.
     *
     * @param viewer      l'admin che guarda: i nuovi sono quelli dopo il suo «OK», e mai lui
     * @param today       oggi, nel fuso della pagina
     * @param words       le parole da cercare, come le dà {@link #containing}; vuota per tutto l'elenco
     * @param offset      quante righe saltare: un {@code long}, perché il numero di pagina viene dall'indirizzo
     */
    public List<Row> page(UUID viewer, LocalDate today, List<String> words, int limit, long offset) {
        return jdbc.query("""
                WITH opens AS (
                    SELECT user_id, sum(opens) AS today_opens
                      FROM app_opens WHERE day = ? GROUP BY user_id),
                totals AS (
                    SELECT count(*) FILTER (WHERE account_status = 'PENDING') AS pending,
                           count(*) FILTER (WHERE account_status <> 'PENDING') AS enrolled
                      FROM users),
                mine AS (
                    SELECT id AS viewer, users_seen_until FROM users WHERE id = ?)
                SELECT u.id, u.display_name, u.email, u.account_status, u.plan, u.admin_lives_plan, u.trial_ends_at,
                       u.plan_since, COALESCE(u.plan_anchor, u.plan_since) AS plan_anchor, u.created_at, u.last_seen_at,
                       u.last_seen_on, u.signup_phone, f.is_new,
                       max(u.created_at) FILTER (WHERE f.is_new) OVER () AS newest_at,
                       COALESCE(o.today_opens, 0) AS today_opens, t.pending, t.enrolled,
                       count(*) OVER () AS matches
                  FROM users u LEFT JOIN opens o ON o.user_id = u.id
                 CROSS JOIN totals t CROSS JOIN mine m
                 CROSS JOIN LATERAL (SELECT u.created_at > m.users_seen_until AND u.id <> m.viewer AS is_new) f
                 WHERE NOT EXISTS (
                       SELECT 1 FROM unnest(CAST(? AS text[])) AS w(pattern)
                        WHERE NOT (u.display_name ILIKE w.pattern ESCAPE '\\' OR u.email ILIKE w.pattern ESCAPE '\\'))
                 ORDER BY CASE WHEN f.is_new THEN 0 WHEN u.account_status = 'PENDING' THEN 1 ELSE 2 END,
                          CASE WHEN f.is_new OR u.account_status = 'PENDING' THEN u.created_at ELSE u.last_seen_at END
                              DESC NULLS LAST, u.created_at DESC, u.id
                 LIMIT ? OFFSET ?
                """, (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("display_name"),
                        rs.getString("email"), rs.getString("account_status"), rs.getString("plan"),
                        rs.getBoolean("admin_lives_plan"), instant(rs.getTimestamp("trial_ends_at")),
                        instant(rs.getTimestamp("plan_since")), rs.getTimestamp("created_at").toInstant(),
                        rs.getLong("today_opens"), instant(rs.getTimestamp("last_seen_at")), rs.getString("last_seen_on"),
                        rs.getLong("pending"),
                        rs.getLong("enrolled"), rs.getLong("matches"), instant(rs.getTimestamp("plan_anchor")),
                        rs.getString("signup_phone"), rs.getBoolean("is_new"), instant(rs.getTimestamp("newest_at"))),
                Date.valueOf(today), viewer,
                words.toArray(String[]::new), limit, offset);
    }

    /** The new users of an admin, counted, with the latest one: one row, for the menu's dot and the notice in the chat. */
    public NewUsers newUsers(UUID viewer) {
        return jdbc.query("""
                SELECT count(*) OVER () AS how_many, u.display_name, u.signup_phone, u.created_at
                  FROM users u
                 WHERE u.created_at > (SELECT m.users_seen_until FROM users m WHERE m.id = ?) AND u.id <> ?
                 ORDER BY u.created_at DESC, u.id LIMIT 1
                """, (rs, n) -> new NewUsers(rs.getLong("how_many"), rs.getString("display_name"),
                        rs.getString("signup_phone"), rs.getTimestamp("created_at").toInstant()), viewer, viewer)
                .stream().findFirst().orElse(NewUsers.NONE);
    }

    /** «OK, li ho visti»: up to the sign-up the page showed, never backwards and never past now. */
    public void sawNewUsers(UUID viewer, Instant until) {
        jdbc.update("UPDATE users SET users_seen_until = LEAST(now(), GREATEST(users_seen_until, ?)) WHERE id = ?",
                Timestamp.from(until), viewer);
    }

    /** I due totali dell'elenco intero, per la pagina di una ricerca che non trova nessuno (le righe non ci sono). */
    public record Totals(long pending, long enrolled) {
    }

    /** I due totali, da soli: quelli che {@link #page} scrive su ogni riga. */
    public Totals totals() {
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE account_status = 'PENDING') AS pending,
                       count(*) FILTER (WHERE account_status <> 'PENDING') AS enrolled
                  FROM users
                """, (rs, n) -> new Totals(rs.getLong("pending"), rs.getLong("enrolled")));
    }

    /**
     * Una parola della ricerca come pattern di {@code ILIKE}: contenuta ovunque, con la barra rovescia, {@code %} e {@code _}
     * protetti, così «a_b» cerca «a_b» e «%» non trova tutti.
     */
    public static String containing(String word) {
        return "%" + word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    /**
     * Le aperture di ogni atleta di una pagina dal primo giorno del suo mese, in una query sola (mai una per riga): gli
     * atleti e i loro primi giorni arrivano come due array della stessa lunghezza, letti insieme da {@code unnest}. Chi non
     * ha aperto l'app non è nella mappa.
     *
     * @param ids   gli atleti della pagina
     * @param froms il primo giorno del mese di ognuno, nello stesso ordine (il giorno di Roma, come {@code app_opens.day})
     */
    public Map<UUID, Long> monthOpens(List<UUID> ids, List<LocalDate> froms) {
        Map<UUID, Long> opens = new HashMap<>();
        if (ids.isEmpty()) {
            return opens;
        }
        jdbc.query("""
                WITH starts AS (
                    SELECT * FROM unnest(CAST(? AS uuid[]), CAST(? AS date[])) AS s(user_id, month_day))
                SELECT o.user_id, sum(o.opens) AS opens
                  FROM starts s JOIN app_opens o ON o.user_id = s.user_id AND o.day >= s.month_day
                 GROUP BY o.user_id
                """, statement -> {
                    var connection = statement.getConnection();
                    statement.setArray(1, connection.createArrayOf("uuid", ids.toArray()));
                    statement.setArray(2, connection.createArrayOf("date", froms.stream().map(Date::valueOf).toArray()));
                }, (java.sql.ResultSet rs) -> {
                    opens.put(rs.getObject("user_id", UUID.class), rs.getLong("opens"));
                });
        return opens;
    }

    /**
     * Quello che {@link #spendFrom} restituisce: un atleta, un modello, i token di oggi, della settimana e del mese del suo
     * piano, e del mese vero (dal giorno in cui il piano è cambiato davvero, 28/11); e di oggi, solo le corsie che l'app usa
     * da sola (la riga «Automatica»: della settimana dal 30/11, di oggi dal 01/12, come la conta il guardiano; le stesse tre
     * di {@code AiBudgetGuard.isUnprompted}, scritte come testo, e {@code TheUnpromptedShareIsOneRuleTest} le tiene uguali).
     * Le stesse cifre di {@link AiCallRepository.ModelSpend}, che {@code AiSpendMeter} mette in dollari.
     */
    public record Spend(UUID userId, String model, long todayIn, long todayCached, long todayOut, long monthIn,
            long monthCached, long monthOut, long weekIn, long weekCached, long weekOut, long realIn, long realCached,
            long realOut, long todayUnpromptedIn, long todayUnpromptedCached, long todayUnpromptedOut)
            implements AiCallRepository.UserModelSpend {

        /** Senza la settimana e il mese vero: per le prove che costruiscono una riga a mano. */
        public Spend(UUID userId, String model, long todayIn, long todayCached, long todayOut, long monthIn,
                long monthCached, long monthOut) {
            this(userId, model, todayIn, todayCached, todayOut, monthIn, monthCached, monthOut, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        @Override
        public UUID getUserId() {
            return userId;
        }

        @Override
        public String getModel() {
            return model;
        }

        @Override
        public Long getTodayInput() {
            return todayIn;
        }

        @Override
        public Long getTodayCached() {
            return todayCached;
        }

        @Override
        public Long getTodayOutput() {
            return todayOut;
        }

        @Override
        public Long getMonthInput() {
            return monthIn;
        }

        @Override
        public Long getMonthCached() {
            return monthCached;
        }

        @Override
        public Long getMonthOutput() {
            return monthOut;
        }
    }

    /**
     * La spesa di ogni atleta di una pagina, per modello: oggi, e dall'istante da cui conta il mese del suo piano
     * ({@code RenewalMonth.countsFrom}), che per ognuno è diverso - per questo non il primo del mese uguale per tutti. Una
     * query sola per la pagina: gli atleti e i loro inizi come due array letti insieme da {@code unnest}, sull'indice
     * {@code (user_id, created_at)} di {@code ai_calls}. Non di un atleta, di proposito: la vede solo un admin.
     *
     * <p>Gli istanti viaggiano come testo ISO ({@code 2026-11-10T08:00:00Z}) e li legge PostgreSQL: un array di
     * {@code Timestamp} del driver passerebbe per il fuso della JVM.
     *
     * <p>E dal 28/11 la settimana di ognuno, per la barra di consumo sotto la riga ({@code weekFroms}: l'inizio della sua
     * settimana del piano, mai prima del mese). Il mese arriva già dopo l'azzeramento del 01/12
     * ({@code RenewalMonth.LIMITS_COUNT_FROM}), quindi la settimana e oggi anche.
     *
     * <p><b>Oggi non parte prima del mese</b> (28/11, Luca con il Pro riassegnato alle 13: «come fa la settimana ad avere
     * un valore più basso di oggi?»): con un piano partito oggi, la spesa di stamattina non è del suo mese né della sua
     * settimana, e non è nemmeno dell'«oggi» che il tetto conta ({@code MonthlySpend}: da mezzanotte o dalla partenza del
     * piano, il più tardi).
     *
     * <p><b>E il mese vero</b> (28/11, Luca: «se supera le 2,81 lo vedi graficamente o non lo puoi sapere?»): il mese dal
     * giorno in cui il piano è cambiato davvero ({@code plan_anchor}, V259), che riassegnare lo stesso piano non sposta.
     * Dopo un reset è la spesa vera di quel mese; per chi non è stato resettato è il mese stesso.
     *
     * @param ids       gli atleti della pagina
     * @param froms     l'inizio del mese di ognuno, nello stesso ordine
     * @param weekFroms l'inizio della settimana di ognuno, nello stesso ordine
     * @param day       l'inizio di oggi
     * @param realFroms l'inizio del mese vero di ognuno, nello stesso ordine
     */
    public List<Spend> spendFrom(List<UUID> ids, List<Instant> froms, List<Instant> weekFroms, Instant day,
            List<Instant> realFroms) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                WITH starts AS (
                    SELECT s.user_id, s.month_from, s.week_from, s.real_from, CAST(? AS timestamptz) AS day
                      FROM unnest(CAST(? AS uuid[]), CAST(CAST(? AS text[]) AS timestamptz[]),
                                  CAST(CAST(? AS text[]) AS timestamptz[]), CAST(CAST(? AS text[]) AS timestamptz[]))
                           AS s(user_id, month_from, week_from, real_from))
                SELECT c.user_id, c.model,
                       COALESCE(sum(c.input_tokens) FILTER (WHERE c.created_at >= GREATEST(s.day, s.month_from)), 0) AS today_in,
                       COALESCE(sum(c.cached_input_tokens) FILTER (WHERE c.created_at >= GREATEST(s.day, s.month_from)), 0) AS today_cached,
                       COALESCE(sum(c.output_tokens) FILTER (WHERE c.created_at >= GREATEST(s.day, s.month_from)), 0) AS today_out,
                       COALESCE(sum(c.input_tokens) FILTER (WHERE c.created_at >= s.month_from), 0) AS month_in,
                       COALESCE(sum(c.cached_input_tokens) FILTER (WHERE c.created_at >= s.month_from), 0) AS month_cached,
                       COALESCE(sum(c.output_tokens) FILTER (WHERE c.created_at >= s.month_from), 0) AS month_out,
                       COALESCE(sum(c.input_tokens) FILTER (WHERE c.created_at >= s.week_from), 0) AS week_in,
                       COALESCE(sum(c.cached_input_tokens) FILTER (WHERE c.created_at >= s.week_from), 0) AS week_cached,
                       COALESCE(sum(c.output_tokens) FILTER (WHERE c.created_at >= s.week_from), 0) AS week_out,
                       COALESCE(sum(c.input_tokens) FILTER (WHERE c.created_at >= s.real_from), 0) AS real_in,
                       COALESCE(sum(c.cached_input_tokens) FILTER (WHERE c.created_at >= s.real_from), 0) AS real_cached,
                       COALESCE(sum(c.output_tokens) FILTER (WHERE c.created_at >= s.real_from), 0) AS real_out,
                       COALESCE(sum(c.input_tokens) FILTER (WHERE c.created_at >= GREATEST(s.day, s.month_from) AND ((c.feature LIKE 'advice:%' AND c.feature NOT LIKE 'advice:asked-%')
                           OR c.feature LIKE 'service:day-%' OR c.feature = 'service:note-follow-up')), 0) AS today_unprompted_in,
                       COALESCE(sum(c.cached_input_tokens) FILTER (WHERE c.created_at >= GREATEST(s.day, s.month_from) AND ((c.feature LIKE 'advice:%' AND c.feature NOT LIKE 'advice:asked-%')
                           OR c.feature LIKE 'service:day-%' OR c.feature = 'service:note-follow-up')), 0) AS today_unprompted_cached,
                       COALESCE(sum(c.output_tokens) FILTER (WHERE c.created_at >= GREATEST(s.day, s.month_from) AND ((c.feature LIKE 'advice:%' AND c.feature NOT LIKE 'advice:asked-%')
                           OR c.feature LIKE 'service:day-%' OR c.feature = 'service:note-follow-up')), 0) AS today_unprompted_out
                  FROM starts s
                  JOIN ai_calls c ON c.user_id = s.user_id AND c.created_at >= LEAST(s.month_from, s.day, s.real_from)
                 GROUP BY c.user_id, c.model
                """, statement -> {
                    var connection = statement.getConnection();
                    statement.setTimestamp(1, Timestamp.from(day));
                    statement.setArray(2, connection.createArrayOf("uuid", ids.toArray()));
                    statement.setArray(3, connection.createArrayOf("text",
                            froms.stream().map(Instant::toString).toArray()));
                    statement.setArray(4, connection.createArrayOf("text",
                            weekFroms.stream().map(Instant::toString).toArray()));
                    statement.setArray(5, connection.createArrayOf("text",
                            realFroms.stream().map(Instant::toString).toArray()));
                }, (rs, n) -> new Spend(rs.getObject("user_id", UUID.class), rs.getString("model"),
                        rs.getLong("today_in"), rs.getLong("today_cached"), rs.getLong("today_out"),
                        rs.getLong("month_in"), rs.getLong("month_cached"), rs.getLong("month_out"),
                        rs.getLong("week_in"), rs.getLong("week_cached"), rs.getLong("week_out"),
                        rs.getLong("real_in"), rs.getLong("real_cached"), rs.getLong("real_out"),
                        rs.getLong("today_unprompted_in"), rs.getLong("today_unprompted_cached"),
                        rs.getLong("today_unprompted_out")));
    }

    private static Instant instant(Timestamp at) {
        return at == null ? null : at.toInstant();
    }

    /** L'account di un id, com'è salvato, per chi lo cambia; null se non c'è. */
    public record Account(UUID id, String email, String status, String plan, boolean adminLivesPlan,
            Instant trialEndsAt) {
    }

    /** Legge l'account da cambiare, con il lucchetto della riga: due cambi insieme non leggono lo stesso «prima». */
    public Account lockForChange(UUID id) {
        List<Account> found = jdbc.query("""
                SELECT id, email, account_status, plan, admin_lives_plan, trial_ends_at FROM users WHERE id = ? FOR UPDATE
                """, AdminUsersRepository::account, id);
        return found.isEmpty() ? null : found.getFirst();
    }

    /**
     * Legge l'account da eliminare, senza lucchetto: la cancellazione prende i suoi cancelli e la riga dopo, nella sua
     * transazione ({@code GdprService}), e un lucchetto sulla riga preso prima dei cancelli è l'ordine del deadlock che
     * quella strada ha già chiuso (verifiche del taglio 9). Null se l'account non c'è.
     */
    public Account find(UUID id) {
        List<Account> found = jdbc.query("""
                SELECT id, email, account_status, plan, admin_lives_plan, trial_ends_at FROM users WHERE id = ?
                """, AdminUsersRepository::account, id);
        return found.isEmpty() ? null : found.getFirst();
    }

    private static Account account(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Account(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("account_status"),
                rs.getString("plan"), rs.getBoolean("admin_lives_plan"), instant(rs.getTimestamp("trial_ends_at")));
    }

    /**
     * Il piano salvato, da adesso: il piano e il giorno da cui parte il suo mese (DECISIONI 2026-11-22 (10), punto 4).
     * Un'istruzione sola e non il salvataggio dell'entità, che {@code plan_since} non lo scrive (S-101). Con il piano, le
     * scelte di Luca del 22/11 (la nota «[22/11, dopo]» delle sue risposte):
     * <ul>
     *   <li><b>la prova non ancora partita si consuma</b> ({@code trial_owed = false}): un piano assegnato a mano prende il
     *       suo posto, e non arriva dopo, sopra a un Gratuito scelto più avanti;</li>
     *   <li><b>il Gratuito chiude una prova in corso</b>, adesso ({@code trial_ends_at = since}): fino ad allora la prova
     *       restava in vigore sopra al Gratuito scelto, e il registro diceva un cambio che non c'era;</li>
     *   <li><b>{@code admin_lives_plan} diventa vero solo per il proprio piano</b> ({@code ownPlan}): per un atleta resta
     *       com'è. Scritto vero per tutti, un atleta che un giorno entra in {@code ADMIN_ACCOUNTS} viveva il piano invece
     *       di «Senza limiti».</li>
     *   <li><b>il giorno vero del piano si sposta solo con un piano diverso</b> ({@code plan_anchor}, V259, 28/11): lo
     *       stesso piano riassegnato fa ripartire mese e settimana ({@code plan_since}), ed è il reset; il giorno vero resta,
     *       e la pagina ne conta il «mese vero», la spesa che il reset non azzera. Il primo reset lo fissa al
     *       {@code plan_since} di prima, o all'iscrizione per chi non l'ha mai avuto (un account nato dopo la V245, una prova
     *       finita da sola): {@code AthletePlans.monthFrom} parte da lì, e per il Gratuito comunque dalla fine della prova
     *       (revisione del 28/11).</li>
     * </ul>
     *
     * @param ownPlan se l'admin cambia il proprio piano, e quindi lo vive com'è
     * @param moves   se il piano cambia davvero (un altro piano in vigore, come lo scrive il registro dei cambi): solo
     *                allora si sposta anche il giorno vero
     */
    public void setPlan(UUID id, String plan, boolean ownPlan, Instant since, boolean moves) {
        Timestamp at = Timestamp.from(since);
        jdbc.update("""
                UPDATE users SET plan = ?, plan_since = ?, trial_owed = false,
                       plan_anchor = CASE WHEN ? THEN ? ELSE COALESCE(plan_anchor, plan_since, created_at) END,
                       admin_lives_plan = (admin_lives_plan OR ?),
                       trial_ends_at = CASE WHEN ? = 'FREE' AND trial_ends_at > ? THEN ? ELSE trial_ends_at END
                 WHERE id = ?
                """, plan, at, moves, at, ownPlan, plan, at, at, id);
    }

    /** L'admin torna «Senza limiti»: il piano salvato resta com'è, per quando sceglierà di nuovo di viverlo. */
    public void liveWithoutLimits(UUID id) {
        jdbc.update("UPDATE users SET admin_lives_plan = false WHERE id = ?", id);
    }

    /**
     * Attiva un account in attesa, e solo se è ancora in attesa: un doppio tocco o un account sospeso nel frattempo non
     * cambiano niente.
     *
     * @return se l'account è stato attivato adesso
     */
    public boolean activate(UUID id) {
        return jdbc.update("UPDATE users SET account_status = 'ACTIVE' WHERE id = ? AND account_status = 'PENDING'",
                id) == 1;
    }

    /** Una riga del registro dei cambi: chi, a chi, cosa, prima e dopo. Il momento lo scrive il database. */
    public void recordChange(UUID changeId, UUID actor, UUID target, String what, String before, String after) {
        jdbc.update("""
                INSERT INTO account_changes (id, user_id, actor_id, what, before_value, after_value)
                VALUES (?, ?, ?, ?, ?, ?)
                """, changeId, target, actor, what, before, after);
    }
}
