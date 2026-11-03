package app.hybrx.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DailyCheckInForm;
import app.hybrx.repository.DailyCheckInRepository;

/**
 * Il check-up rilegge «Tue considerazioni» solo quando le parole sono cambiate (taglio 7, D9 b, 26/09).
 *
 * <p><b>Prima.</b> Ogni salvataggio con le considerazioni chiamava {@code selfReports.readAndRemember}, una
 * chiamata al modello nella corsia delle note, <b>anche con le stesse parole</b>: correggere il sonno da 3
 * a 4 rileggeva e ripagava la stessa frase, e un doppio tocco la pagava due volte.
 *
 * <p><b>Ora.</b> L'upsert scrive i numeri e lascia le parole com'erano; le parole le scrive un
 * {@code UPDATE ... WHERE feedback IS DISTINCT FROM :f}, sotto il lucchetto della riga che l'upsert ha
 * preso (critica del server, E3: leggere la riga prima dell'upsert non regge a due richieste che si
 * sovrappongono), e si legge solo se quella riga è cambiata. Qui il servizio su un repository finto; la
 * corsa vera è {@code TheSameWordsAreReadOnceIT}, su PostgreSQL.
 */
class TheCheckUpReadsOnlyNewWordsTest {

    private final UUID athlete = UUID.randomUUID();
    private final LocalDate day = LocalDate.of(2026, 9, 26);
    private final DailyCheckInRepository repository = mock(DailyCheckInRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final SelfReportNotes notes = mock(SelfReportNotes.class);
    private final DailyCheckInService service = new DailyCheckInService(repository, clock, notes);

    @Test
    @DisplayName("le stesse parole salvate due volte: una lettura")
    void theSameWordsAreReadOnce() {
        when(clock.wakingDay(athlete)).thenReturn(day);
        when(repository.upsert(eq(athlete), eq(day), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt()))
                .thenReturn(1);
        when(repository.writeFeedback(athlete, day, "Il ginocchio destro fa male da due settimane"))
                .thenReturn(1, 0);

        service.saveToday(athlete, form(3, "Il ginocchio destro fa male da due settimane"));
        service.saveToday(athlete, form(4, "Il ginocchio destro fa male da due settimane"));

        verify(notes, times(1)).readAndRemember(athlete, "Il ginocchio destro fa male da due settimane", "check-up");
    }

    @Test
    @DisplayName("parole cambiate: si leggono le nuove")
    void newWordsAreRead() {
        when(clock.wakingDay(athlete)).thenReturn(day);
        when(repository.upsert(eq(athlete), eq(day), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt()))
                .thenReturn(1);
        when(repository.writeFeedback(eq(athlete), eq(day), any())).thenReturn(1);

        service.saveToday(athlete, form(3, "Il ginocchio destro fa male da due settimane"));
        service.saveToday(athlete, form(3, "Il ginocchio destro va meglio, e la caviglia fa male"));

        verify(notes, times(2)).readAndRemember(eq(athlete), any(), eq("check-up"));
    }

    /**
     * Dal 03/11 le parole non sono un campo del modulo: arrivano da «Come stai oggi?» quando aspettavano il check-up, e un
     * salvataggio senza parole lascia quelle di oggi dove sono. Prima le toglieva - giusto quando la casella svuotata
     * era nel foglio, sbagliato senza la casella: cambiare il sonno avrebbe cancellato quello che l'atleta aveva scritto.
     */
    @Test
    @DisplayName("senza parole non si legge niente, e le parole di oggi restano")
    void noWordsAreNotRead() {
        when(clock.wakingDay(athlete)).thenReturn(day);
        when(repository.upsert(eq(athlete), eq(day), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt()))
                .thenReturn(1);

        service.saveToday(athlete, form(3, "   "));
        service.saveToday(athlete, form(3, null));

        verify(repository, never()).writeFeedback(any(), any(), any());
        verify(notes, never()).readAndRemember(any(), any(), any());
    }

    private static DailyCheckInForm form(int sleep, String feedback) {
        DailyCheckInForm form = new DailyCheckInForm();
        form.setSleepQuality(sleep);
        form.setFatigueLevel(2);
        form.setSorenessLevel(1);
        form.setStressLevel(2);
        form.setMotivationLevel(4);
        form.setFeedback(feedback);
        return form;
    }
}
