package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;

import app.myono.dto.RegistrationForm;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.util.IdGenerator;

/**
 * Il BCrypt non si calcola con una connessione del database in mano (14/11).
 *
 * <p>Dal 14/11 un calcolo può aspettare fino a due secondi il suo posto ({@code BoundedPasswordEncoder}). Dentro a un
 * metodo {@code @Transactional} quell'attesa teneva una delle dieci connessioni del pool: dieci registrazioni o cambi di
 * password in fila bastavano a fermare tutta l'applicazione sul database. Il cambio della password si prova in ordine -
 * i due calcoli, poi la transazione - e la registrazione non apre una transazione sua attorno al calcolo.
 */
class TheHashIsOutsideTheTransactionTest {

    @Test
    @DisplayName("il cambio della password: prima i due calcoli, poi la transazione che scrive")
    void thePasswordChangeHashesBeforeItsTransaction() {
        UUID athlete = UUID.randomUUID();
        UserAccountRepository users = mock(UserAccountRepository.class);
        UserAccount account = mock(UserAccount.class);
        when(account.getPasswordHash()).thenReturn("{bcrypt}vecchia");
        when(account.getEmail()).thenReturn("atleta@example.com");
        when(users.findById(athlete)).thenReturn(Optional.of(account));
        when(users.replacePasswordHash(athlete, "{bcrypt}vecchia", "{bcrypt}nuova")).thenReturn(1);
        PasswordEncoder passwords = mock(PasswordEncoder.class);
        when(passwords.matches("vecchia", "{bcrypt}vecchia")).thenReturn(true);
        when(passwords.encode("nuova")).thenReturn("{bcrypt}nuova");
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        PersistentTokenRepository devices = mock(PersistentTokenRepository.class);

        UserService service = new UserService(users, mock(UserDisciplineRepository.class), mock(UserGoalRepository.class),
                new WeightGuardrail(), passwords, mock(IdGenerator.class), devices, mock(DashboardService.class),
                mock(WeightLogService.class), mock(AthleteClock.class), transactions);

        assertThat(service.changePassword(athlete, "vecchia", "nuova")).isTrue();

        InOrder order = inOrder(passwords, transactions, users, devices);
        order.verify(passwords).matches("vecchia", "{bcrypt}vecchia");
        order.verify(passwords).encode("nuova");
        order.verify(transactions).getTransaction(any());
        order.verify(users).replacePasswordHash(athlete, "{bcrypt}vecchia", "{bcrypt}nuova");
        order.verify(devices).removeUserTokens("atleta@example.com");
        order.verify(transactions).commit(any());
        assertThat(service.getClass().isAnnotationPresent(Transactional.class)).isFalse();
    }

    /**
     * Una password cambiata da un'altra richiesta fra il controllo e la scrittura non si sovrascrive: la scrittura
     * condizionata non cambia righe, e non si tolgono i dispositivi. Che il database la rifiuti davvero con due richieste
     * insieme lo prova {@code APasswordIsWrittenOverTheCheckedOneIT}.
     */
    @Test
    @DisplayName("se la password è cambiata nel frattempo, non si scrive niente")
    void aPasswordChangedMeanwhileIsNotOverwritten() {
        UUID athlete = UUID.randomUUID();
        UserAccountRepository users = mock(UserAccountRepository.class);
        UserAccount before = mock(UserAccount.class);
        when(before.getPasswordHash()).thenReturn("{bcrypt}vecchia");
        when(users.findById(athlete)).thenReturn(Optional.of(before));
        when(users.replacePasswordHash(any(), any(), any())).thenReturn(0);
        PersistentTokenRepository devices = mock(PersistentTokenRepository.class);
        PasswordEncoder passwords = mock(PasswordEncoder.class);
        when(passwords.matches(any(), any())).thenReturn(true);
        when(passwords.encode(any())).thenReturn("{bcrypt}nuova");
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        UserService service = new UserService(users, mock(UserDisciplineRepository.class), mock(UserGoalRepository.class),
                new WeightGuardrail(), passwords, mock(IdGenerator.class), devices,
                mock(DashboardService.class), mock(WeightLogService.class), mock(AthleteClock.class), transactions);

        assertThat(service.changePassword(athlete, "vecchia", "nuova")).isFalse();
        verify(devices, never()).removeUserTokens(any());
    }

    @Test
    @DisplayName("la registrazione non apre una transazione attorno al calcolo")
    void theRegistrationHasNoTransactionAroundTheHash() throws Exception {
        assertThat(RegistrationService.class.getMethod("register", RegistrationForm.class)
                .isAnnotationPresent(Transactional.class)).isFalse();
        assertThat(RegistrationService.class.isAnnotationPresent(Transactional.class)).isFalse();
        assertThat(UserService.class.getMethod("changePassword", UUID.class, String.class, String.class)
                .isAnnotationPresent(Transactional.class)).isFalse();
    }
}
