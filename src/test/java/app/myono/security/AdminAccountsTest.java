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
        assertThat(admins.configured()).isEqualTo(1);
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
}
