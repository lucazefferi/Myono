package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import app.myono.dto.GymDraft;
import app.myono.repository.PlannedSessionRepository;

/**
 * The yes to a proposal saves its gym cards and puts them on the calendar in one transaction (28/12): what an exercise loads is
 * read after a commit, and a commit between the two let that reading move a card to another day than the one shown.
 */
class TheYesWritesTheCardsInOneGoTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    /** A plan that says nothing of its gym days: Myono's cards go where the week has room. */
    private static final PlanBookService.Request REQUEST = mock(PlanBookService.Request.class);

    private final PlanBookService book = mock(PlanBookService.class);
    private final GymBuilder gym = mock(GymBuilder.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final GymDraft drafted = mock(GymDraft.class);
    private final PlanProposals proposals = new PlanProposals(book, mock(PlanCalendar.class), transactions,
            mock(EntityManager.class), mock(PlannedSessionRepository.class));

    @BeforeEach
    void wire() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        proposals.saveGymCardsWith(gym);
    }

    @Test
    @DisplayName("le schede si salvano e vanno in calendario prima di un solo commit")
    void savedAndPlacedBeforeTheOnlyCommit() {
        List<UUID> saved = List.of(UUID.randomUUID(), UUID.randomUUID());
        PlanCalendar.Written written = new PlanCalendar.Written(16, 0, 0);
        when(gym.saveForAPlan(ATHLETE, drafted)).thenReturn(saved);
        when(book.attachMyonoCards(ATHLETE, PLAN, saved, List.of())).thenReturn(Optional.of(written));

        assertThat(proposals.writeCards(ATHLETE, PLAN, REQUEST, drafted)).contains(written);

        InOrder one = inOrder(transactions, gym, book);
        one.verify(transactions).getTransaction(any());
        one.verify(gym).saveForAPlan(ATHLETE, drafted);
        one.verify(book).attachMyonoCards(ATHLETE, PLAN, saved, List.of());
        one.verify(transactions).commit(any());
        verify(transactions, never()).rollback(any());
    }

    @Test
    @DisplayName("se nessuna scheda si salva il calendario non si riscrive")
    void nothingSavedNothingPlaced() {
        when(gym.saveForAPlan(ATHLETE, drafted)).thenReturn(List.of());

        assertThat(proposals.writeCards(ATHLETE, PLAN, REQUEST, drafted)).isEmpty();
        verify(book, never()).attachMyonoCards(any(), any(), any(), any());
    }
}
