package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.QueryTimeoutException;

import app.myono.model.UsedFeature;
import app.myono.repository.AppUsageRepository;

/**
 * I contatori della pagina «App» si contano in memoria e si scrivono una volta al giro, tutti insieme (V246,
 * {@link FeatureUses}): mille rifiuti di un limite non sono mille scritture. E un giro che non riesce a scrivere li tiene
 * per il giro dopo.
 */
class FeatureUsesTest {

    private final AppUsageRepository usage = mock(AppUsageRepository.class);
    private final app.myono.security.AdminAccounts admins = mock(app.myono.security.AdminAccounts.class);
    private final FeatureUses uses = new FeatureUses(usage, admins,
            Clock.fixed(Instant.parse("2026-11-22T10:00:00Z"), AppOpens.ZONE));
    private static final java.util.UUID ATHLETE = java.util.UUID.randomUUID();

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("mille usi sono una riga, scritta al giro, e il giro dopo non scrive niente")
    void manyUsesAreOneWrite() {
        for (int i = 0; i < 1000; i++) {
            uses.count(ATHLETE, UsedFeature.LIMIT_FREE_QUESTIONS);
        }
        uses.count(ATHLETE, UsedFeature.REPLAN_OPENED);
        uses.count(ATHLETE, null);
        verify(usage, never()).addUses(anyList(), anyList(), anyList());

        uses.flush();
        ArgumentCaptor<List<String>> features = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<List<Integer>> counts = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<List<LocalDate>> days = ArgumentCaptor.forClass(List.class);
        verify(usage).addUses(days.capture(), features.capture(), counts.capture());
        assertThat(days.getValue()).containsOnly(LocalDate.of(2026, 11, 22));
        int questions = features.getValue().indexOf("LIMIT_FREE_QUESTIONS");
        assertThat(counts.getValue().get(questions)).isEqualTo(1000);
        assertThat(counts.getValue().get(features.getValue().indexOf("REPLAN_OPENED"))).isEqualTo(1);

        uses.flush();
        verify(usage).addUses(anyList(), anyList(), anyList());
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("un giro che non scrive tiene i conti per il giro dopo")
    void aFailedRoundKeepsTheCounts() {
        uses.count(ATHLETE, UsedFeature.OPEN_WEB);
        uses.count(ATHLETE, UsedFeature.OPEN_WEB);
        doThrow(new QueryTimeoutException("lento")).when(usage).addUses(anyList(), anyList(), anyList());
        uses.flush();

        org.mockito.Mockito.reset(usage);
        uses.flush();
        ArgumentCaptor<List<Integer>> counts = ArgumentCaptor.forClass(List.class);
        verify(usage).addUses(anyList(), anyList(), counts.capture());
        assertThat(counts.getValue()).containsExactly(2);
    }

    /**
     * Gli admin non si contano (25/11, Luca: «Vogliamo vedere cosa fanno gli utenti non i founder e creatori»): un
     * contatore anonimo, una volta scritto, non sa più di chi era, quindi la scelta si fa qui.
     */
    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("l'uso di un admin non si conta, quello di un atleta sì")
    void theAdminsAreNotCounted() {
        java.util.UUID founder = java.util.UUID.randomUUID();
        org.mockito.Mockito.when(admins.isAdmin(founder)).thenReturn(true);
        uses.count(founder, UsedFeature.OPEN_IPHONE);
        uses.count(ATHLETE, UsedFeature.OPEN_IPHONE);
        uses.flush();
        ArgumentCaptor<List<Integer>> counts = ArgumentCaptor.forClass(List.class);
        verify(usage).addUses(anyList(), anyList(), counts.capture());
        assertThat(counts.getValue()).containsExactly(1);
    }
}
