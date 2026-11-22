package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AccountStatus;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;

/**
 * <b>Admin è un ruolo solo, e lo dice soltanto {@code ADMIN_ACCOUNTS}</b> (Luca, 22/11: <i>«il codice deve leggere
 * subito admin account. Se manca quella variabile, semplicemente nessun account è admin, stop»</i>). Prima erano due
 * liste, {@code AI_UNLIMITED_ACCOUNTS} e {@code AI_CONTEXT_ACCOUNTS}: nessun ripiego su di loro.
 */
class AdminAccountsTest {

    private static final UUID LUCA = UUID.randomUUID();
    private static final UUID ATHLETE = UUID.randomUUID();

    private final UserAccountRepository accounts = mock(UserAccountRepository.class);

    private AdminAccounts listing(String configured) {
        when(accounts.findById(LUCA)).thenReturn(Optional.of(active(LUCA, "luca@example.com")));
        when(accounts.findById(ATHLETE)).thenReturn(Optional.of(active(ATHLETE, "atleta@example.com")));
        return new AdminAccounts(accounts, configured);
    }

    private static UserAccount active(UUID id, String email) {
        UserAccount account = new UserAccount(id, email, "hash", "Atleta", Instant.now());
        account.setAccountStatus(AccountStatus.ACTIVE);
        return account;
    }

    @Test
    @DisplayName("per email, senza maiuscole né spazi, e solo chi c'è")
    void onlyTheListed() {
        AdminAccounts admins = listing(" Luca@Example.com , ,");

        assertThat(admins.isAdmin(LUCA)).isTrue();
        assertThat(admins.isAdmin(ATHLETE)).isFalse();
        assertThat(admins.isAdmin(UUID.randomUUID())).as("un account che non c'è").isFalse();
        assertThat(admins.isAdmin(null)).isFalse();
    }

    @Test
    @DisplayName("la variabile manca o è vuota: nessuno è admin, e non si legge nemmeno un account")
    void missingIsNobody() {
        for (String configured : new String[] {null, "", " , "}) {
            AdminAccounts admins = new AdminAccounts(accounts, configured);
            assertThat(admins.isAdmin(LUCA)).as(String.valueOf(configured)).isFalse();
        }
        assertThat(AdminAccounts.none().isAdmin(LUCA)).isFalse();
        verifyNoInteractions(accounts);
    }

    @Test
    @DisplayName("un'email in elenco su un account in attesa o sospeso non è admin: chiunque può registrarla")
    void onlyAnActiveAccount() {
        for (AccountStatus status : new AccountStatus[] {AccountStatus.PENDING, AccountStatus.SUSPENDED}) {
            UserAccount waiting = new UserAccount(LUCA, "luca@example.com", "hash", "Luca", Instant.now());
            waiting.setAccountStatus(status);
            when(accounts.findById(LUCA)).thenReturn(Optional.of(waiting));

            assertThat(new AdminAccounts(accounts, "luca@example.com").isAdmin(LUCA)).as(status.name()).isFalse();
        }
    }

    @Test
    @DisplayName("la risposta si tiene: una lettura dell'account, non una per chiamata")
    void readOnce() {
        AdminAccounts admins = listing("luca@example.com");

        admins.isAdmin(LUCA);
        admins.isAdmin(LUCA);
        admins.isAdmin(LUCA);
        verify(accounts, times(1)).findById(any());
    }

    @Test
    @DisplayName("la proprietà legge ADMIN_ACCOUNTS, e le due variabili di prima non le legge più nessuno")
    void theOldVariablesAreGone() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/application.properties")))
                .contains("app.admin-accounts=${ADMIN_ACCOUNTS:}");
        // Ogni file che può leggere una variabile: le proprietà di ogni profilo e il codice. Un'@Value su una delle due
        // di prima, o una proprietà che la legge, rimetterebbe il ripiego che Luca ha escluso.
        List<Path> readers;
        try (Stream<Path> files = Stream.concat(Files.walk(Path.of("src/main/java")),
                Files.walk(Path.of("src/main/resources")).filter(p -> p.getFileName().toString().endsWith(".properties")))) {
            readers = files.filter(Files::isRegularFile).toList();
        }
        for (Path reader : readers) {
            String text = Files.readString(reader);
            assertThat(text).as(reader.toString())
                    .doesNotContain("${AI_UNLIMITED_ACCOUNTS")
                    .doesNotContain("${AI_CONTEXT_ACCOUNTS")
                    .doesNotContain("app.ai.unlimited-accounts")
                    .doesNotContain("app.ai.context-accounts");
        }
    }

    /**
     * Un admin sospeso con un comando SQL perde i poteri entro dieci minuti (revisione del 22/11): la cache scadeva dodici
     * ore dopo l'ultimo uso, e un admin che lavora non ne usciva mai. Ora dieci minuti dalla lettura, anche letto di
     * continuo.
     */
    @Test
    @DisplayName("un admin sospeso a mano perde i poteri entro dieci minuti, anche se la risposta si legge di continuo")
    void aSuspendedAdminLosesThePowersWithinTenMinutes() {
        java.util.concurrent.atomic.AtomicLong nanos = new java.util.concurrent.atomic.AtomicLong();
        UserAccount luca = active(LUCA, "luca@example.com");
        when(accounts.findById(LUCA)).thenReturn(Optional.of(luca));
        AdminAccounts admins = new AdminAccounts(accounts, "luca@example.com", nanos::get);
        assertThat(admins.isAdmin(LUCA)).isTrue();

        luca.setAccountStatus(AccountStatus.SUSPENDED);
        for (int minute = 1; minute < 10; minute++) {
            nanos.addAndGet(java.time.Duration.ofMinutes(1).toNanos());
            assertThat(admins.isAdmin(LUCA)).as("ancora in memoria al minuto %d", minute).isTrue();
        }
        nanos.addAndGet(java.time.Duration.ofMinutes(1).plusSeconds(1).toNanos());
        assertThat(admins.isAdmin(LUCA)).as("dieci minuti dalla lettura, non dall'ultimo uso").isFalse();
    }

    @Test
    @DisplayName("l'email di un admin si riconosce in minuscole, qualunque sia lo stato dell'account")
    void anAdminEmailIsListed() {
        AdminAccounts admins = new AdminAccounts(accounts, "Luca@Example.com");
        assertThat(admins.listed("LUCA@example.COM")).isTrue();
        assertThat(admins.listed("atleta@example.com")).isFalse();
        assertThat(admins.listed(null)).isFalse();
    }
}
