package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.dto.RegistrationForm;
import app.myono.model.AccountAge;
import app.myono.repository.UserAccountRepository;
import app.myono.security.PasswordPolicy;

/**
 * I sedici anni si contano con un oggi solo: quello del servizio, nel fuso di {@code app.time-zone} (taglio 10,
 * D14 con la critica del server E7, 27/09).
 *
 * <p><b>Prima</b> {@code AccountAge} usava {@code LocalDate.now()}, il fuso del contenitore - UTC su Railway: chi
 * compie sedici anni oggi e si registra fra mezzanotte e l'una (le due d'estate) ora di Roma era rifiutato. E il
 * piano voleva usare il fuso dell'atleta nella configurazione e nel profilo, cioè quello che il browser dichiara
 * con {@code POST /timezone}: una regola di legge che dipende da un dato scritto dal browser, e due oggi per la
 * stessa persona nello stesso giorno.
 */
class SixteenIsCountedInRomeTest {

    /** La vigilia del compleanno alle 23:30 UTC: a Roma è già il giorno dopo. */
    private static final Instant EVE_IN_UTC = Instant.parse("2026-05-13T23:30:00Z");
    private static final LocalDate BORN = LocalDate.of(2010, 5, 14);

    @Test
    @DisplayName("la regola ha l'oggi passato, e una casa sola")
    void theRuleTakesToday() {
        assertThat(AccountAge.oldEnough(BORN, LocalDate.of(2026, 5, 14))).isTrue();
        assertThat(AccountAge.oldEnough(BORN, LocalDate.of(2026, 5, 13))).isFalse();
        assertThat(AccountAge.oldEnough(BORN, LocalDate.of(2040, 1, 1)))
                .as("l'oggi è quello passato, non quello dell'orologio della macchina").isTrue();
        assertThat(AccountAge.oldEnough(null, LocalDate.of(2026, 5, 14))).isFalse();
    }

    @Test
    @DisplayName("l'oggi del servizio è quello di Roma, anche alle 23:30 UTC")
    void theServiceTodayIsRomes() {
        AthleteClock clock = AthleteClockForTests.rome();
        assertThat(clock.serviceTodayAt(EVE_IN_UTC)).isEqualTo(LocalDate.of(2026, 5, 14));
    }

    @Test
    @DisplayName("alla registrazione: compie sedici anni oggi a Roma, entra")
    void theRegistrationCountsInRome() {
        AthleteClock clock = spy(AthleteClockForTests.rome());
        LocalDate romeDay = clock.serviceTodayAt(EVE_IN_UTC);
        org.mockito.Mockito.doReturn(romeDay).when(clock).serviceToday();
        RegistrationService registration = new RegistrationService(mock(UserService.class),
                mock(PasswordEncoder.class), new PasswordPolicy(), clock, 1_000);

        RegistrationForm form = new RegistrationForm();
        form.setEmail("giulia@example.com");
        form.setConfirmEmail("giulia@example.com");
        form.setPassword("una frase lunga che nessuno indovina");
        form.setConfirmPassword("una frase lunga che nessuno indovina");
        form.setBirthDate(BORN);

        assertThat(registration.refusal(form)).isNull();
        form.setConfirmEmail(" Giulia@Example.com ");
        assertThat(registration.refusal(form)).as("la stessa email, scritta con altre maiuscole").isNull();
        form.setConfirmEmail("giulla@example.com");
        assertThat(registration.refusal(form)).as("due email diverse, senza script").isEqualTo("registration.failed.email-mismatch");
        assertThat(registration.latestBirthDate())
                .as("il max del campo: la data più recente che il server accetta")
                .isEqualTo(BORN);
    }

    /**
     * La strada che scrivono la configurazione e il profilo: una data sotto i sedici anni non si scrive, e niente
     * altro con lei - la chiave torna prima di leggere l'account (critica del server, E6).
     */
    @Test
    @DisplayName("updateProfile con quindici anni: la chiave del rifiuto, e l'account nemmeno letto")
    void theWriteRefusesBeforeWriting() {
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        UserService users = UserServiceForTests.with(accounts, AthleteClockForTests.rome());
        app.myono.dto.ProfileForm form = new app.myono.dto.ProfileForm();
        form.setBirthDate(AthleteClockForTests.rome().serviceToday().minusYears(15));

        assertThat(users.updateProfile(java.util.UUID.randomUUID(), form, java.util.List.of("birthDate", "weightKg")))
                .isEqualTo("validation.birthDate.tooYoung");
        org.mockito.Mockito.verifyNoInteractions(accounts);
    }

    /**
     * Nella configurazione e nel profilo, e con un fuso dell'atleta messo lontano: il conto non cambia, perché
     * non lo legge ({@code UserService.ageRefusal}).
     */
    @Test
    @DisplayName("nella configurazione e nel profilo: il fuso dell'atleta non conta")
    void theAthletesZoneDoesNotCount() {
        AthleteClock clock = spy(AthleteClockForTests.rome());
        LocalDate romeDay = clock.serviceTodayAt(EVE_IN_UTC);
        org.mockito.Mockito.doReturn(romeDay).when(clock).serviceToday();
        org.mockito.Mockito.doReturn(LocalDate.of(2026, 5, 13)).when(clock).today(any(java.util.UUID.class));
        UserService users = UserServiceForTests.with(mock(UserAccountRepository.class), clock);

        assertThat(users.ageRefusal(BORN)).isNull();
        assertThat(users.ageRefusal(BORN.plusDays(1))).isEqualTo("validation.birthDate.tooYoung");
    }
}
