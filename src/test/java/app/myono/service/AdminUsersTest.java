package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlanInForce;
import app.myono.repository.AdminUsersRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;

/**
 * Chi può cambiare cosa dalla pagina «Utenti» (DECISIONI 2026-11-21 (8), regola 9; 2026-11-22 (10), punto 7), deciso nel
 * server: mai l'altro admin, «Senza limiti» solo per sé, un valore che non è un piano è un 400 e non un Gratuito. Sulla
 * catena vera lo prova {@code TheAdminPagesIT}.
 */
class AdminUsersTest {

    private static final Instant NOW = Instant.parse("2026-11-22T10:00:00Z");

    private final AdminUsersRepository rows = mock(AdminUsersRepository.class);
    private final AdminAccounts admins = new AdminAccounts(mock(UserAccountRepository.class),
            "luca@example.test, davide@example.test");
    private final AthletePlans plans = spy(new AthletePlans(mock(UserAccountRepository.class), admins, 14,
            Clock.fixed(NOW, AppOpens.ZONE)));
    /** I tetti al mese dei piani come la configurazione (DECISIONI 2026-11-21 (8)), dal posto che li fa rispettare. */
    private final PlanCaps caps = new PlanCaps(month("0.20"), month("1.00"), month("1.50"),
            TestCaps.daily(10, 10, 10, 0));
    private final GdprService gdpr = mock(GdprService.class);
    private final app.myono.security.SessionTerminator sessions = mock(app.myono.security.SessionTerminator.class);
    private final app.myono.util.RateLimiter limits = new app.myono.util.RateLimiter();
    private final AiSpendMeter meter = mock(AiSpendMeter.class);
    private final AdminUsers users = new AdminUsers(rows, admins, plans, caps, meter,
            new IdGenerator(), Clock.fixed(NOW, AppOpens.ZONE), new AdminUsers.Erasure(gdpr, sessions, limits));
    private final UUID me = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final UUID athlete = UUID.randomUUID();

    /** Una ricerca che non trova nessuno chiede i totali a parte: quelli di un elenco vuoto. */
    @org.junit.jupiter.api.BeforeEach
    void noTotals() {
        when(rows.totals()).thenReturn(new AdminUsersRepository.Totals(0, 0));
    }

    private static PlanCaps.Caps month(String euros) {
        return TestCaps.withMonth(TestCaps.daily(10, 10, 10, 0), euros);
    }

    private void exists(UUID id, String email, String plan) {
        when(rows.lockForChange(id)).thenReturn(new AdminUsersRepository.Account(id, email, "ACTIVE", plan, false, null));
    }

    @Test
    @DisplayName("il piano dell'altro admin si rifiuta, e non si scrive niente")
    void theOtherAdminIsReadOnly() {
        exists(other, "davide@example.test", "FREE");
        assertThatThrownBy(() -> users.changePlan(me, other, "FREE"))
                .isInstanceOfSatisfying(AdminUsers.Refused.class, refused -> assertThat(refused.forbidden()).isTrue());
        assertThatThrownBy(() -> users.activate(me, other)).isInstanceOf(AdminUsers.Refused.class);
        verify(rows, never()).setPlan(any(), anyString(), anyBoolean(), any(), anyBoolean());
        verify(rows, never()).liveWithoutLimits(any());
        verify(rows, never()).activate(any());
        verify(rows, never()).recordChange(any(), any(), any(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("un valore che non è un piano è un 400, e «Senza limiti» per un altro anche")
    void readStrictly() {
        exists(athlete, "atleta@example.test", "FREE");
        for (String wrong : new String[] {"PAID", "free", "TRIAL", "", null}) {
            assertThatThrownBy(() -> users.changePlan(me, athlete, wrong))
                    .as(String.valueOf(wrong)).isInstanceOfSatisfying(AdminUsers.Refused.class,
                            refused -> assertThat(refused.forbidden()).isFalse());
        }
        assertThatThrownBy(() -> users.changePlan(me, athlete, "UNLIMITED"))
                .isInstanceOfSatisfying(AdminUsers.Refused.class, refused -> assertThat(refused.forbidden()).isFalse());
        verify(rows, never()).setPlan(any(), anyString(), anyBoolean(), any(), anyBoolean());
    }

    @Test
    @DisplayName("il piano di un atleta: scritto da adesso, una riga nel registro, e il piano in vigore dimenticato")
    void aPlanIsWrittenRecordedAndForgotten() {
        exists(athlete, "atleta@example.test", "FREE");
        users.changePlan(me, athlete, "PRO");
        verify(rows).setPlan(athlete, "PRO", false, NOW, true);
        verify(rows).recordChange(any(), org.mockito.ArgumentMatchers.eq(me), org.mockito.ArgumentMatchers.eq(athlete),
                org.mockito.ArgumentMatchers.eq("PLAN"), org.mockito.ArgumentMatchers.eq("FREE"),
                org.mockito.ArgumentMatchers.eq("PRO"));
        verify(plans).forget(athlete);
    }

    @Test
    @DisplayName("il Premium non si assegna più (24/11): un modulo di prima che lo manda si rifiuta senza scrivere niente")
    void premiumIsGone() {
        exists(athlete, "atleta@example.test", "FREE");
        assertThatThrownBy(() -> users.changePlan(me, athlete, "PREMIUM")).isInstanceOf(AdminUsers.Refused.class);
        verify(rows, never()).setPlan(any(), anyString(), anyBoolean(), any(), anyBoolean());
    }

    @Test
    @DisplayName("per sé l'admin torna «Senza limiti» senza toccare il piano salvato")
    void unlimitedIsMine() {
        exists(me, "luca@example.test", "PRO");
        users.changePlan(me, me, "UNLIMITED");
        verify(rows).liveWithoutLimits(me);
        verify(rows, never()).setPlan(any(), anyString(), anyBoolean(), any(), anyBoolean());
        verify(rows).recordChange(any(), org.mockito.ArgumentMatchers.eq(me), org.mockito.ArgumentMatchers.eq(me),
                org.mockito.ArgumentMatchers.eq("PLAN"), org.mockito.ArgumentMatchers.eq(PlanInForce.UNLIMITED.name()),
                org.mockito.ArgumentMatchers.eq("UNLIMITED"));
    }

    /**
     * Il mese di ogni riga è quello del piano di quell'atleta, dal suo rinnovo, come lo conta il guardiano, e il tetto è
     * quello di {@link PlanCaps}: fino al lotto 4 era il mese di calendario per tutti e una tabella di tetti in
     * {@code AdminUsers}. Le query restano per pagina, con gli inizi di ogni riga come array.
     */
    @Test
    @DisplayName("«Utenti»: la spesa e le aperture di ogni riga dal mese del suo piano, «su» il tetto del piano")
    void eachRowHasTheMonthOfItsPlan() {
        UUID pro = UUID.randomUUID();
        UUID free = UUID.randomUUID();
        // Il Pro dal 10/11 alle 9 di Roma: il suo mese parte lì, non il primo e non a mezzanotte.
        Instant proSince = Instant.parse("2026-11-10T08:00:00Z");
        // Il Gratuito iscritto il 25/09 senza prova: il suo mese va dal 25/10 al 25/11, dalla mezzanotte di Roma.
        Instant freeJoined = Instant.parse("2026-09-25T12:00:00Z");
        when(rows.page(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(java.util.List.of(
                        row(me, "luca@example.test", "PRO", false, null, null, freeJoined),
                        row(pro, "pro@example.test", "PRO", false, null, proSince, freeJoined),
                        row(free, "free@example.test", "FREE", false, null, null, freeJoined)));

        app.myono.dto.AdminUsersPage page = users.page(me, 0, null);

        Instant romeMidnight = Instant.parse("2026-11-21T23:00:00Z");
        verify(rows).spendFrom(org.mockito.ArgumentMatchers.eq(java.util.List.of(me, pro, free)),
                org.mockito.ArgumentMatchers.eq(java.util.List.of(Instant.parse("2026-10-31T23:00:00Z"), proSince,
                        Instant.parse("2026-10-24T22:00:00Z"))),
                org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.eq(romeMidnight),
                org.mockito.ArgumentMatchers.anyList());
        verify(rows).monthOpens(java.util.List.of(me, pro, free), java.util.List.of(
                java.time.LocalDate.of(2026, 11, 1), java.time.LocalDate.of(2026, 11, 10),
                java.time.LocalDate.of(2026, 10, 25)));
        assertThat(page.members()).extracting(app.myono.dto.AdminUsersPage.Line::capDollars)
                .as("«Senza limiti» senza tetto, poi Pro e Gratuito dai tetti del piano")
                .containsExactly(null, new java.math.BigDecimal("1.00"), new java.math.BigDecimal("0.20"));
    }

    /**
     * Un admin vive il piano che sceglie per sé, un atleta no (revisione del 22/11): {@code admin_lives_plan} scritto vero
     * per ogni atleta faceva vivere il piano, invece di «Senza limiti», a chi un giorno entra in {@code ADMIN_ACCOUNTS}.
     */
    @Test
    @DisplayName("il proprio piano lo si vive com'è, quello di un atleta non tocca admin_lives_plan")
    void onlyMyOwnPlanIsLived() {
        exists(me, "luca@example.test", "FREE");
        users.changePlan(me, me, "PRO");
        verify(rows).setPlan(me, "PRO", true, NOW, true);
        exists(athlete, "atleta@example.test", "FREE");
        users.changePlan(me, athlete, "PRO");
        verify(rows).setPlan(athlete, "PRO", false, NOW, true);
    }

    /**
     * «Attiva» rifiuta un account in attesa con l'email di un admin (Luca, 22/11): la registrazione non verifica l'email, e
     * uno sconosciuto registrato con quella di un admin non ancora iscritto, attivato dalla pagina, sarebbe admin. Il
     * confronto è quello di {@code AdminAccounts}, in minuscole.
     */
    @Test
    @DisplayName("un account in attesa con l'email di un admin non si attiva dalla pagina: 403, e niente scritto")
    void anAdminEmailIsNotActivatedHere() {
        UUID stranger = UUID.randomUUID();
        when(rows.lockForChange(stranger)).thenReturn(
                new AdminUsersRepository.Account(stranger, "Davide@Example.test", "PENDING", "FREE", false, null));
        assertThatThrownBy(() -> users.activate(me, stranger))
                .isInstanceOfSatisfying(AdminUsers.Refused.class, refused -> assertThat(refused.forbidden()).isTrue());
        verify(rows, never()).activate(any());
        verify(rows, never()).recordChange(any(), any(), any(), anyString(), any(), anyString());

        when(rows.page(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(java.util.List.of(new AdminUsersRepository.Row(stranger, "Sconosciuto", "davide@example.test",
                        "PENDING", "FREE", false, null, null, NOW, 0, null, null, 2, 3, 5),
                        new AdminUsersRepository.Row(athlete, "Paolo", "paolo@example.test", "PENDING", "FREE", false,
                                null, null, NOW, 0, null, null, 2, 3, 5)));
        assertThat(users.page(me, 0, null).waiting()).extracting(app.myono.dto.AdminUsersPage.Line::adminEmail)
                .as("la riga lo dice, quella di un altro no").containsExactly(true, false);
    }

    /**
     * Il numero di pagina viene dall'indirizzo: {@code ?p=2147483647} per dieci righe traboccava in un {@code OFFSET}
     * negativo, che PostgreSQL rifiuta, e la pagina era un 500 (revisione del 22/11).
     */
    @Test
    @DisplayName("una pagina enorme nell'indirizzo non trabocca: l'offset resta positivo, e si torna alla prima")
    void aHugePageDoesNotOverflow() {
        users.page(me, Integer.MAX_VALUE, null);
        verify(rows).page(any(), any(), any(), any(), org.mockito.ArgumentMatchers.eq(AdminUsers.A_PAGE + 1),
                org.mockito.ArgumentMatchers.eq((long) Integer.MAX_VALUE * AdminUsers.A_PAGE));
        verify(rows).page(any(), any(), any(), any(), org.mockito.ArgumentMatchers.eq(AdminUsers.A_PAGE + 1),
                org.mockito.ArgumentMatchers.eq(0L));
    }

    /**
     * La ricerca come arriva dall'indirizzo (22/11): senza gli spazi in più, tagliata al tetto del campo - una richiesta
     * scritta a mano non fa una query lunga -, e al più cinque parole, ognuna un pezzo di testo protetto.
     */
    @Test
    @DisplayName("la ricerca si ripulisce, si taglia al tetto del campo, e conta al più cinque parole")
    void theSearchIsCleaned() {
        assertThat(AdminUsers.searched(null)).isNull();
        assertThat(AdminUsers.searched("   ")).isNull();
        assertThat(AdminUsers.searched("  Luca \t  Zefferi ")).isEqualTo("Luca Zefferi");
        assertThat(AdminUsers.searched("x".repeat(500))).hasSize(app.myono.dto.TextLimits.ADMIN_SEARCH);

        users.page(me, 0, "a b c d e f g");
        verify(rows).page(any(), any(), any(),
                org.mockito.ArgumentMatchers.eq(java.util.List.of("%a%", "%b%", "%c%", "%d%", "%e%")),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong());
        assertThat(AdminUsersRepository.containing("50%_a\\b")).isEqualTo("%50\\%\\_a\\\\b%");
    }

    private void findable(UUID id, String email, String status) {
        when(rows.find(id)).thenReturn(new AdminUsersRepository.Account(id, email, status, "FREE", false, null));
    }

    /**
     * Chi non si elimina dalla pagina (Luca, 22/11): sé stessi - per il proprio account c'è «I tuoi dati», con la password -
     * e l'altro admin, così un account admin rubato non cancella l'altro. Un 403, e niente toccato.
     */
    @Test
    @DisplayName("eliminare sé stessi o l'altro admin si rifiuta, senza toccare niente; un id che non c'è è un 404")
    void notMeNotTheOtherAdmin() {
        findable(me, "luca@example.test", "ACTIVE");
        findable(other, "Davide@example.test", "ACTIVE");
        assertThatThrownBy(() -> users.deleteAccount(me, me, "luca@example.test"))
                .isInstanceOfSatisfying(AdminUsers.Refused.class, refused -> assertThat(refused.forbidden()).isTrue());
        // Sé stessi anche dove l'elenco degli admin non lo direbbe: la regola è «non il proprio account», non «non un admin».
        findable(athlete, "paolo@example.test", "ACTIVE");
        assertThatThrownBy(() -> users.deleteAccount(athlete, athlete, "paolo@example.test"))
                .isInstanceOfSatisfying(AdminUsers.Refused.class, refused -> assertThat(refused.forbidden()).isTrue());
        assertThatThrownBy(() -> users.deleteAccount(me, other, "davide@example.test"))
                .isInstanceOfSatisfying(AdminUsers.Refused.class, refused -> assertThat(refused.forbidden()).isTrue());
        assertThatThrownBy(() -> users.deleteAccount(me, UUID.randomUUID(), "x@example.test"))
                .isInstanceOf(app.myono.exception.NotFoundException.class);
        verify(gdpr, never()).erase(any());
        verify(sessions, never()).endSessionsOf(any());
    }

    @Test
    @DisplayName("l'email riscritta decide: sbagliata non tocca niente; giusta, senza badare a maiuscole e spazi, elimina e chiude le sessioni")
    void theEmailConfirms() {
        findable(athlete, "paolo@example.test", "ACTIVE");
        assertThat(users.deleteAccount(me, athlete, "paola@example.test")).isEqualTo(AdminUsers.Deletion.WRONG_CONFIRMATION);
        assertThat(users.deleteAccount(me, athlete, null)).isEqualTo(AdminUsers.Deletion.WRONG_CONFIRMATION);
        assertThat(users.deleteAccount(me, athlete, "paolo@example.test" + "x".repeat(400)))
                .isEqualTo(AdminUsers.Deletion.WRONG_CONFIRMATION);
        verify(gdpr, never()).erase(any());

        when(gdpr.erase(athlete)).thenReturn(GdprService.Deletion.DELETED);
        assertThat(users.deleteAccount(me, athlete, "  Paolo@Example.TEST ")).isEqualTo(AdminUsers.Deletion.DELETED);
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(gdpr, sessions);
        order.verify(gdpr).erase(athlete);
        order.verify(sessions).endSessionsOf(athlete);
    }

    /** Un account in attesa con l'email di un admin non è admin: è lo sconosciuto che l'ha presa, e si elimina. */
    @Test
    @DisplayName("un account in attesa con l'email di un admin si elimina")
    void aSquatterGoes() {
        UUID stranger = UUID.randomUUID();
        findable(stranger, "davide@example.test", "PENDING");
        when(gdpr.erase(stranger)).thenReturn(GdprService.Deletion.DELETED);
        assertThat(users.deleteAccount(me, stranger, "davide@example.test")).isEqualTo(AdminUsers.Deletion.DELETED);
    }

    @Test
    @DisplayName("al più dieci eliminazioni all'ora per admin: l'undicesima non tocca niente, e le conferme sbagliate non contano")
    void aModestLimit() {
        for (int i = 0; i < 30; i++) {
            UUID one = UUID.randomUUID();
            findable(one, "a" + i + "@example.test", "ACTIVE");
            users.deleteAccount(me, one, "sbagliata@example.test");
        }
        for (int i = 0; i < AdminUsers.DELETIONS_PER_HOUR; i++) {
            UUID one = UUID.randomUUID();
            findable(one, "b" + i + "@example.test", "ACTIVE");
            assertThat(users.deleteAccount(me, one, "b" + i + "@example.test")).isEqualTo(AdminUsers.Deletion.DELETED);
        }
        findable(athlete, "paolo@example.test", "ACTIVE");
        assertThat(users.deleteAccount(me, athlete, "paolo@example.test")).isEqualTo(AdminUsers.Deletion.TOO_MANY);
        verify(gdpr, never()).erase(athlete);
    }

    /**
     * L'ultimo accesso con l'ora (Luca, 22/11: «Non dice ora degli ultimi accessi»), nel giorno e nell'ora di Roma: oggi
     * con l'ora, ieri con l'ora, poi i giorni; e chi non l'ha mai avuto registrato non è «mai», è «non ancora».
     */
    @Test
    @DisplayName("l'ultimo accesso: oggi e ieri con l'ora di Roma, poi i giorni; mai registrato è vuoto")
    void theLastAccessHasItsHour() {
        UUID today = UUID.randomUUID();
        UUID yesterday = UUID.randomUUID();
        UUID longAgo = UUID.randomUUID();
        UUID never = UUID.randomUUID();
        when(rows.page(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(java.util.List.of(
                        seen(today, Instant.parse("2026-11-22T08:42:00Z")),
                        seen(yesterday, Instant.parse("2026-11-21T22:30:00Z")),
                        seen(longAgo, Instant.parse("2026-11-10T09:00:00Z")),
                        seen(never, null)));
        java.util.List<app.myono.dto.AdminUsersPage.Line> lines = users.page(me, 0, null).members();
        assertThat(lines).extracting(app.myono.dto.AdminUsersPage.Line::daysSinceSeen).containsExactly(0L, 1L, 12L, null);
        assertThat(lines).extracting(app.myono.dto.AdminUsersPage.Line::seenTime)
                .as("le 22:30 UTC del 21 sono le 23:30 di Roma del 21: ieri, con l'ora di Roma")
                .containsExactly("09:42", "23:30", "10:00", null);
        assertThat(lines).extracting(app.myono.dto.AdminUsersPage.Line::email).containsOnly("x@example.test");
        assertThat(lines).extracting(app.myono.dto.AdminUsersPage.Line::seenOn).as("e da dove, accanto all'ora")
                .containsExactly("IPHONE", "IPHONE", "IPHONE", null);
    }

    /**
     * I token di oggi di ogni riga (Luca, 27/11: «il numero di token che ha usato quell'utente in quel giorno»): quelli che
     * il freno giornaliero conta, cache compresa, per vedere se un atleta è stato fermato da poche domande lunghe. Si dicono
     * nella misura che si legge: sotto mille interi, poi in migliaia, poi in milioni con un decimale.
     */
    @Test
    @DisplayName("i token di oggi arrivano alla riga, e si dicono in migliaia o milioni")
    void theTokensOfTodayAreOnTheRow() {
        UUID ivan = UUID.randomUUID();
        UUID quiet = UUID.randomUUID();
        when(rows.page(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(java.util.List.of(seen(ivan, NOW), seen(quiet, NOW)));
        when(meter.forAthletes(any())).thenReturn(java.util.Map.of(ivan, new app.myono.dto.AiSpend.Spent(
                new app.myono.dto.AiSpend.Figure(912_345, new java.math.BigDecimal("0.04")),
                new app.myono.dto.AiSpend.Figure(2_000_000, new java.math.BigDecimal("0.11")))));
        java.util.List<app.myono.dto.AdminUsersPage.Line> lines = users.page(me, 0, null).members();
        assertThat(lines).extracting(line -> line.figures().today().tokens()).containsExactly(912_345L, 0L);
        assertThat(lines.get(0).figures().today().tokensScale()).isEqualTo("thousands");
        assertThat(lines.get(0).figures().today().tokensFigure()).isEqualTo(912L);
        assertThat(lines.get(1).figures().today().tokensScale()).isEqualTo("few");
    }

    @Test
    @DisplayName("la misura dei token: 640, 412 mila, 1,2 milioni")
    void theTokensHaveTheirScale() {
        assertThat(period(640, null).tokensScale()).isEqualTo("few");
        assertThat(period(640, null).tokensFigure()).isEqualTo(640L);
        assertThat(period(412_499, null).tokensFigure()).isEqualTo(412L);
        assertThat(period(1_249_999, null).tokensScale()).isEqualTo("millions");
        assertThat(period(1_249_999, null).tokensFigure()).isEqualTo(new java.math.BigDecimal("1.2"));
    }

    /**
     * La barra di un periodo (28/11): i dollari sul massimo; piena quando il massimo è zero - oggi non resta niente - che è
     * proprio quando deve vedersi (la revisione: con il massimo a zero la barra spariva); per «Senza limiti» i token sul
     * tetto; niente barra senza un massimo.
     */
    @Test
    @DisplayName("la barra di un periodo: sui dollari, piena a massimo zero, sui token per Senza limiti")
    void thePeriodHasItsBar() {
        assertThat(period(0, "0.29").percent()).as("0,03 su 0,29").isEqualTo(10);
        assertThat(period(0, "0.29").barOnDollars()).isTrue();
        assertThat(period(0, "0").percent()).as("oggi non resta niente: piena").isEqualTo(100);
        assertThat(period(0, "0").level()).isEqualTo("ai-left-fill--spent");
        assertThat(new app.myono.dto.AdminFigures.Period(java.math.BigDecimal.ONE, null, 1_000_000, 2_000_000, false, 0, null, null)
                .percent()).as("Senza limiti: un milione su due").isEqualTo(50);
        assertThat(period(640, null).percent()).as("senza un massimo, niente barra").isNull();
    }

    /**
     * Lo stesso piano riassegnato non sposta il giorno vero (28/11, Luca: «se supera le 2,81 lo vedi graficamente o non lo
     * puoi sapere?»): il registro dice lo stesso piano, e il giorno vero resta; un piano diverso lo sposta con sé.
     */
    @Test
    @DisplayName("riassegnare lo stesso piano è un reset: il giorno vero non si sposta; un piano diverso sì")
    void theSamePlanAgainKeepsTheRealStart() {
        exists(athlete, "atleta@example.test", "PRO");
        users.changePlan(me, athlete, "PRO");
        verify(rows).setPlan(athlete, "PRO", false, NOW, false);

        exists(athlete, "atleta@example.test", "FREE");
        users.changePlan(me, athlete, "PRO");
        verify(rows).setPlan(athlete, "PRO", false, NOW, true);
    }

    /**
     * Il mese vero di un Pro resettato: il piano è cambiato davvero il 10/11 alle 9 di Roma, riassegnato uguale il 20/11. Il
     * mese del piano riparte il 20; quello vero va dal 10/11 al 9/12, e c'è solo finché il reset ci sta dentro.
     */
    @Test
    @DisplayName("il mese vero c'è solo dopo un reset in questo mese: dal giorno in cui il piano è cambiato davvero")
    void theRealMonthIsThereOnlyAfterAResetInIt() {
        Instant changed = Instant.parse("2026-11-10T08:00:00Z");
        Instant reset = Instant.parse("2026-11-20T12:00:00Z");
        java.time.LocalDate today = java.time.LocalDate.ofInstant(NOW, AppOpens.ZONE);
        AdminUsersRepository.Row resetRow = new AdminUsersRepository.Row(athlete, "Nome", "x@example.test", "ACTIVE", "PRO",
                false, null, reset, Instant.parse("2026-09-01T10:00:00Z"), 0, null, null, 0, 3, 3, changed);
        AthletePlans.InForce inForce = new AthletePlans.InForce(PlanInForce.PRO, null, reset);

        AdminUsers.RealMonth real = users.realMonth(resetRow, inForce, today, false);
        assertThat(real).isNotNull();
        assertThat(real.from()).isEqualTo(changed);
        assertThat(real.lastDay()).isEqualTo(java.time.LocalDate.of(2026, 12, 9));

        AdminUsersRepository.Row never = row(athlete, "x@example.test", "PRO", false, null, changed,
                Instant.parse("2026-09-01T10:00:00Z"));
        assertThat(users.realMonth(never, new AthletePlans.InForce(PlanInForce.PRO, null, changed), today, false))
                .as("mai resettato: il mese vero è il mese").isNull();

        AdminUsersRepository.Row oldReset = new AdminUsersRepository.Row(athlete, "Nome", "x@example.test", "ACTIVE",
                "PRO", false, null, Instant.parse("2026-11-05T12:00:00Z"), Instant.parse("2026-09-01T10:00:00Z"), 0, null,
                null, 0, 3, 3, Instant.parse("2026-10-10T08:00:00Z"));
        assertThat(users.realMonth(oldReset, new AthletePlans.InForce(PlanInForce.PRO, null,
                Instant.parse("2026-11-05T12:00:00Z")), today, false))
                .as("il reset del 5/11 è del mese vero di prima (10/10-9/11): adesso conta il mese del piano").isNull();
    }

    /** Il mese vero oltre il tetto si dice: la barra si ferma piena, la cifra diventa rossa. */
    @Test
    @DisplayName("il mese vero oltre il tetto è «over»; dentro no")
    void aRealMonthAboveTheCapIsOver() {
        assertThat(new app.myono.dto.AdminFigures.Period(new java.math.BigDecimal("3.10"), new java.math.BigDecimal("2.81"),
                0, 0, true, 0, null, null).over()).isTrue();
        assertThat(new app.myono.dto.AdminFigures.Period(new java.math.BigDecimal("2.81"), new java.math.BigDecimal("2.81"),
                0, 0, true, 0, null, null).over()).isFalse();
    }

    private static app.myono.dto.AdminFigures.Period period(long tokens, String dollarsMax) {
        return new app.myono.dto.AdminFigures.Period(new java.math.BigDecimal("0.03"),
                dollarsMax == null ? null : new java.math.BigDecimal(dollarsMax), tokens, 0, false, 0, null, null);
    }

    private static AdminUsersRepository.Row seen(UUID id, Instant at) {
        return new AdminUsersRepository.Row(id, "Nome", "x@example.test", "ACTIVE", "FREE", false, null, null,
                Instant.parse("2026-10-01T10:00:00Z"), 0, at, "IPHONE", 0, 4, 4);
    }

    private static AdminUsersRepository.Row row(UUID id, String email, String plan, boolean livesPlan, Instant trialEnds,
            Instant planSince, Instant createdAt) {
        return new AdminUsersRepository.Row(id, "Nome", email, "ACTIVE", plan, livesPlan, trialEnds, planSince, createdAt,
                0, null, null, 0, 3, 3);
    }

    /**
     * Il massimo di oggi nella pagina «Utenti» (28/11, «Soldi spesi oggi / massimo giorno»): la parte di oggi della settimana
     * con il riporto, meno quello che la settimana ha già speso, mai oltre quello che resta del mese. Pro dal 10/11: la
     * settimana dal 24 al 30, venerdì 28 è il quinto giorno, la parte di oggi 0,7025 × 5/7 = 0,5018.
     */
    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("il massimo di oggi: la parte del giorno con il riporto, mai oltre il mese")
    void theMostForToday() {
        AthletePlans.InForce pro = new AthletePlans.InForce(app.myono.model.PlanInForce.PRO, null,
                Instant.parse("2026-11-09T23:00:00Z"));
        java.time.LocalDate friday = java.time.LocalDate.of(2026, 11, 28);
        java.math.BigDecimal share = new java.math.BigDecimal("0.7025");
        java.math.BigDecimal cap = new java.math.BigDecimal("2.81");

        assertThat(AdminUsers.dayMax(pro, friday, share, cap, new java.math.BigDecimal("0.20"), new java.math.BigDecimal("1.00")))
                .as("0,5018 meno i 0,20 della settimana").isEqualByComparingTo("0.3017857143");
        assertThat(AdminUsers.dayMax(pro, friday, share, cap, new java.math.BigDecimal("0.20"), new java.math.BigDecimal("2.70")))
                .as("ma il mese ha solo 0,11").isEqualByComparingTo("0.11");
        assertThat(AdminUsers.dayMax(pro, friday, share, cap, new java.math.BigDecimal("0.60"), new java.math.BigDecimal("1.00")))
                .as("la settimana è già oltre: zero, mai sotto").isEqualByComparingTo("0");
    }

    /**
     * La parte automatica (30/11, Luca con Davide al 34% della settimana e senza commenti: «prima ragiona bene il calcolo»;
     * del giorno dal 01/12): la spesa di oggi nelle corsie che l'app usa da sola, sul massimo del giorno che il guardiano usa
     * davvero ({@link MonthlySpend#unpromptedDayMax}), con la data di oggi. «Senza limiti» non ce l'ha.
     */
    @Test
    @DisplayName("la riga «Automatica»: la spesa automatica di oggi sul massimo del giorno del guardiano")
    void theAutomaticShareIsOnTheRow() {
        UUID pro = UUID.randomUUID();
        Instant proSince = Instant.parse("2026-11-19T08:00:00Z");
        when(rows.page(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(java.util.List.of(
                        row(me, "luca@example.test", "PRO", false, null, null, proSince),
                        row(pro, "pro@example.test", "PRO", false, null, proSince, proSince)));
        when(meter.todayUnpromptedForAthletes(any())).thenReturn(java.util.Map.of(pro, new java.math.BigDecimal("0.004")));

        java.util.List<app.myono.dto.AdminUsersPage.Line> lines = users.page(me, 0, null).members();

        assertThat(lines.get(0).figures().automatic()).as("«Senza limiti» non ha una parte automatica").isNull();
        app.myono.dto.AdminFigures.Automatic automatic = lines.get(1).figures().automatic();
        java.time.LocalDate today = java.time.LocalDate.of(2026, 11, 22);
        AthletePlans.InForce inForce = new AthletePlans.InForce(PlanInForce.PRO, null, proSince);
        RenewalMonth month = RenewalMonth.of(inForce, today);
        java.math.BigDecimal share = java.math.BigDecimal.ONE.divide(java.math.BigDecimal.valueOf(month.weeks().size()), 10,
                java.math.RoundingMode.HALF_UP);
        assertThat(automatic.today().dollars()).isEqualByComparingTo("0.004");
        assertThat(automatic.today().dollarsMax())
                .isEqualByComparingTo(MonthlySpend.unpromptedDayMax(month.weekOf(today), share));
        assertThat(automatic.today().dollarsMax()).as("il 25% di un settimo di 0,25 $").isEqualByComparingTo("0.0089285714");
        assertThat(automatic.today().from()).as("il periodo è oggi").isEqualTo(today);
        assertThat(automatic.today().to()).isEqualTo(today);
    }

    /**
     * La spiegazione in cima alla pagina (30/11, Luca: «Spiega nella sezione sopra come viene calcolato»): il numero del Pro
     * che la frase dice è quello del guardiano, il massimo di un giorno di una settimana di sette.
     */
    @Test
    @DisplayName("«Come funzionano i limiti»: la parte automatica del Pro con i numeri del guardiano")
    void theLimitsSayTheAutomaticShareAsTheGuardCountsIt() {
        app.myono.dto.LimitsSummary limits = users.limits();
        Instant since = Instant.parse("2026-11-19T08:00:00Z");
        java.time.LocalDate firstDay = java.time.LocalDate.of(2026, 11, 19);
        RenewalMonth.Week week = RenewalMonth.of(new AthletePlans.InForce(PlanInForce.PRO, null, since), firstDay)
                .weekOf(firstDay);
        assertThat(week.days()).isEqualTo(7);
        assertThat(limits.proUnpromptedDay()).isEqualByComparingTo(
                MonthlySpend.unpromptedDayMax(week, limits.proWeek()).setScale(4, java.math.RoundingMode.HALF_UP));
        assertThat(limits.freeUnpromptedDay()).isEqualByComparingTo(
                MonthlySpend.unpromptedDayMax(week, limits.freeWeek()).setScale(4, java.math.RoundingMode.HALF_UP));
    }

    /**
     * L'azzeramento del 01/12 sulla pagina come nel guardiano: il mese di una riga conta dalla mezzanotte del 02/12 a Roma
     * ({@link RenewalMonth#LIMITS_COUNT_FROM}), e la settimana non prima del mese, senza spostare il rinnovo; prima della mezzanotte
     * no.
     */
    @Test
    @DisplayName("la pagina conta il mese e la settimana dall'azzeramento del 01/12, come il guardiano")
    void thePageCountsFromTheReset() {
        AthletePlans.InForce pro = new AthletePlans.InForce(PlanInForce.PRO, null, Instant.parse("2026-11-10T09:00:00Z"));
        java.time.LocalDate first = java.time.LocalDate.of(2026, 12, 2);
        Instant after = Instant.parse("2026-12-02T07:30:00Z");
        Instant month = AdminUsers.monthFrom(pro, first, after);
        assertThat(month).isEqualTo(RenewalMonth.LIMITS_COUNT_FROM);
        assertThat(AdminUsers.weekFrom(pro, first, month)).isEqualTo(RenewalMonth.LIMITS_COUNT_FROM);
        assertThat(RenewalMonth.of(pro, first).renewal()).isEqualTo(java.time.LocalDate.of(2026, 12, 10));

        assertThat(AdminUsers.monthFrom(pro, java.time.LocalDate.of(2026, 12, 1), Instant.parse("2026-12-01T22:00:00Z")))
                .as("alle 23 di Roma del 01/12 il mese conta ancora dal suo inizio").isEqualTo(Instant.parse("2026-11-10T09:00:00Z"));
    }

    /**
     * Un piano con il tetto in dollari a zero (la configurazione dice «Zero spegne il tetto di quel piano»): niente parte della
     * settimana, quindi niente riga «Automatica», e la pagina si apre. Il guardiano, senza tetto, la parte automatica non la
     * ferma (revisione del 30/11: il massimo si calcolava su una parte nulla, e la pagina intera era un errore).
     */
    @Test
    @DisplayName("un piano con il tetto a zero non ha la riga «Automatica», e la pagina si apre")
    void aPlanWithoutACapHasNoAutomaticLine() {
        PlanCaps noProCap = new PlanCaps(month("0.20"), month("0"), month("1.50"), TestCaps.daily(10, 10, 10, 0));
        AdminUsers page = new AdminUsers(rows, admins, plans, noProCap, meter, new IdGenerator(),
                Clock.fixed(NOW, AppOpens.ZONE), new AdminUsers.Erasure(gdpr, sessions, limits));
        UUID pro = UUID.randomUUID();
        Instant since = Instant.parse("2026-11-19T08:00:00Z");
        when(rows.page(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(java.util.List.of(row(pro, "pro@example.test", "PRO", false, null, since, since)));

        java.util.List<app.myono.dto.AdminUsersPage.Line> lines = page.page(me, 0, null).members();

        assertThat(lines.get(0).figures().automatic()).isNull();
    }
}
