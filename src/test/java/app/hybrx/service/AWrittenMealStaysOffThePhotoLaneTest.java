package app.hybrx.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.dto.UploadedImage;

/**
 * Un pasto scritto è una domanda, non una foto.
 *
 * <p><b>Scan S-092.</b> La stima di un pasto chiedeva la corsia delle foto sempre, anche senza
 * immagini: cinque pasti scritti esaurivano le cinque foto del giorno, il sesto era rifiutato con
 * «hai esaurito le foto di oggi, puoi registrare il pasto scrivendolo» - proprio lo scritto - e per il
 * resto della finestra la chat non accettava più foto. Qui il budget rifiuta alla prenotazione, così la
 * prova si ferma prima del modello e guarda solo quale corsia è stata chiesta.
 */
class AWrittenMealStaysOffThePhotoLaneTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final MealEstimateService meals = service();

    private MealEstimateService service() {
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(mock(ChatClient.class, RETURNS_DEEP_STUBS)));
        AiBudgetGuard.Reservation busy = new AiBudgetGuard.Reservation(AiBudgetGuard.Refusal.SYSTEM_BUSY, null);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), anyString())).thenReturn(busy);
        when(budget.reservePhoto(any(), anyString())).thenReturn(busy);
        return new MealEstimateService(coach, budget, mock(AiMetrics.class), app.hybrx.TestJson.mapper(),
                mock(AthleteLanguage.class), new CoachTopicPolicy(), SecondChecks.noRewrite());
    }

    private static UploadedImage aPhoto() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB), "jpeg", out);
        return new UploadedImage("image/jpeg", out.toByteArray());
    }

    @Test
    @DisplayName("un pasto scritto conta fra le domande, e la corsia delle foto non la tocca")
    void aWrittenMealIsAQuestion() {
        meals.estimate(ATHLETE, "pasta al pomodoro, 100 g", List.of());

        verify(budget).checkAllowance(ATHLETE);
        verify(budget).reserve(eq(ATHLETE), anyString());
        verify(budget, never()).photoAllowance(any());
        verify(budget, never()).reservePhoto(any(), anyString());
    }

    @Test
    @DisplayName("un pasto fotografato resta nella corsia delle foto")
    void aPhotographedMealIsAPhoto() throws IOException {
        meals.estimate(ATHLETE, "", List.of(aPhoto()));

        verify(budget).photoAllowance(ATHLETE);
        verify(budget).reservePhoto(eq(ATHLETE), anyString());
        verify(budget, never()).reserve(any(), anyString());
    }
}
