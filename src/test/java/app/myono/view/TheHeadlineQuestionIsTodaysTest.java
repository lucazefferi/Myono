package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.BoxAdvice;
import app.myono.model.DashboardBox;
import app.myono.service.AthleteClock;
import app.myono.dto.AthleteNow;
import app.myono.service.DashboardCommentService;

/**
 * La casella sotto il consiglio in testa manda in chat la domanda con cui il consiglio finiva, e solo quella di oggi (01/12,
 * revisione): prima del check-up la Home mostra l'invito al posto del consiglio, e la casella sotto mandava in chat la domanda
 * del consiglio di ieri, che l'atleta non vede.
 */
class TheHeadlineQuestionIsTodaysTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    private CoachPages.Chat chatWith(LocalDate adviceDay) {
        DashboardCommentService comments = mock(DashboardCommentService.class);
        when(comments.stored(CoachPages.ATHLETE)).thenReturn(Map.of(DashboardBox.LOAD,
                new BoxAdvice("<p>Oggi facile.</p><p>Come hai dormito?</p>", Instant.parse("2026-12-01T18:00:00Z"),
                        adviceDay, false, 1, "facts")));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(CoachPages.ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(7, 30)));
        return new CoachPages.Chat(comments, clock).answering(app.myono.dto.ChatReply.answered(java.util.UUID.randomUUID()));
    }

    @Test
    @DisplayName("la domanda del consiglio in testa di ieri non arriva in chat; quella di oggi sì")
    void onlyTodaysHeadlineAsks() {
        CoachPages.Chat yesterday = chatWith(TODAY.minusDays(1));
        yesterday.send(false, null, "message", "Bene", "box", "LOAD");
        verify(yesterday.chat).ask(any(), any(), eq("Bene"), any(), isNull(), anyBoolean(), any());

        CoachPages.Chat today = chatWith(TODAY);
        today.send(false, null, "message", "Bene", "box", "LOAD");
        verify(today.chat).ask(any(), any(), eq("Bene"), any(), eq("Come hai dormito?"), anyBoolean(), any());
    }
}
