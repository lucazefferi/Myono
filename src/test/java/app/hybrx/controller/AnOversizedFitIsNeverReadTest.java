package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.UploadResult;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.DailyEnergyService;
import app.hybrx.service.DashboardCommentService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.HealthStepsService;
import app.hybrx.service.ImportJobService;
import app.hybrx.service.UploadService;
import app.hybrx.util.RateLimiter;

/**
 * Un file {@code .FIT} troppo grande si rifiuta dalla dimensione dichiarata, senza copiarlo.
 *
 * <p><b>Scan S-014.</b> Il controller copiava nell'heap ogni parte con {@code getBytes()} e poi il
 * validatore guardava la dimensione: venti parti fino a 25 MB in una richiesta, e dieci richieste
 * così finivano l'heap. La parte qui dichiara 20 MB e si rifiuta di essere letta: se il controller la
 * copia prima di guardarla, la prova fallisce con un'eccezione e non con una risposta sbagliata.
 */
class AnOversizedFitIsNeverReadTest {

    @Test
    @DisplayName("un .FIT oltre il tetto riceve il suo rifiuto, e non viene letto")
    void anOversizedFileIsRefusedUnread() {
        UploadService uploads = mock(UploadService.class);
        UploadResult refused = UploadResult.rejected("enorme.fit",
                app.hybrx.service.FitFileValidator.Rejection.TOO_LARGE);
        when(uploads.tooLarge("enorme.fit")).thenReturn(refused);
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(UUID.randomUUID(), "a@b.c", "A", Role.USER));
        RateLimiter limiter = mock(RateLimiter.class);
        when(limiter.tryConsumeFor(any(), anyString(), anyLong(), any())).thenReturn(true);
        ImportController controller = new ImportController(uploads, mock(ImportJobService.class),
                mock(DashboardService.class), users, limiter, mock(CurrentAthlete.class),
                mock(DailyEnergyService.class), mock(HealthStepsService.class),
                mock(DashboardCommentService.class), 10);

        MultipartFile huge = new MockMultipartFile("files", "enorme.fit", "application/octet-stream",
                new byte[1]) {
            @Override
            public long getSize() {
                return 20L * 1024 * 1024;
            }

            @Override
            public byte[] getBytes() {
                throw new AssertionError("the file was read before its size was checked");
            }
        };
        var redirect = new RedirectAttributesModelMap();

        controller.upload(List.of(huge), redirect);

        assertThat(redirect.getFlashAttributes().get("results")).isEqualTo(List.of(refused));
    }
}
