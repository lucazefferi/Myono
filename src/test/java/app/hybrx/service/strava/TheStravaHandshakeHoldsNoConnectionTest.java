package app.hybrx.service.strava;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.repository.ActivityLapRepository;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.StravaConnectionRepository;
import app.hybrx.repository.StravaEventQueue;
import app.hybrx.service.ActivityService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.TrainingLoadCalculator;
import app.hybrx.service.UserService;
import app.hybrx.util.IdGenerator;

/**
 * Lo scambio del codice con Strava avviene senza una transazione aperta (scan S-245).
 *
 * <p>{@code connect} era {@code @Transactional}: il ritorno dal consenso di Strava apriva la transazione - e con
 * lei prendeva una connessione del pool, all'inizio - poi faceva lo scambio del codice via HTTP (fino a 3 s di
 * connessione e 10 di lettura), poi scriveva una riga. Con Strava lento ogni atleta che si collega teneva uno dei
 * dieci posti per ~13 s, e dieci insieme fermavano ogni altra pagina. È la forma di S-038, rimasta qui: quello che
 * sta fuori dal database si fa fuori dalla transazione, e la scrittura (un {@code INSERT … ON CONFLICT}, una
 * istruzione sola) si porta la sua.
 *
 * <p>La transazione è quella vera di Spring: il servizio passa da un proxy con l'intercettore delle annotazioni e
 * un gestore delle transazioni che non tocca niente, così {@code @Transactional} sul metodo apre davvero una
 * transazione, e il client finto guarda se ce n'è una mentre «chiama Strava».
 */
class TheStravaHandshakeHoldsNoConnectionTest {

    /** Opens and closes transactions with nothing behind them: enough for Spring to say one is active. */
    static final class NothingBehind extends AbstractPlatformTransactionManager {
        final List<String> begun = new ArrayList<>();

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            begun.add(definition.getName());
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }

    @Test
    @DisplayName("la chiamata a Strava parte senza transazione, e la riga si scrive lo stesso")
    void theHandshakeRunsOutsideATransaction() {
        StravaConnectionRepository connections = mock(StravaConnectionRepository.class);
        StravaClient client = mock(StravaClient.class);
        List<Boolean> transactionDuringTheCall = new ArrayList<>();
        when(client.exchange("code")).thenAnswer(call -> {
            transactionDuringTheCall.add(TransactionSynchronizationManager.isActualTransactionActive());
            return new StravaClient.Tokens("access", "refresh", Instant.now().plusSeconds(3600), 777L);
        });
        TokenCipher cipher = mock(TokenCipher.class);
        when(cipher.encrypt(anyString())).thenAnswer(call -> "sealed:" + call.getArgument(0));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenReturn(UUID.randomUUID());
        StravaSyncService target = new StravaSyncService(connections, mock(StravaEventQueue.class),
                mock(ActivityRepository.class), mock(ActivityService.class), client, cipher, ids, Runnable::run,
                mock(TrainingLoadCalculator.class), mock(UserService.class), mock(ApplicationEventPublisher.class),
                mock(DashboardService.class), mock(TransactionTemplate.class), mock(StravaCharts.class),
                mock(ActivityLapRepository.class));
        NothingBehind transactions = new NothingBehind();
        StravaSyncService service = transactional(target, transactions);
        UUID athlete = UUID.randomUUID();

        service.connect(athlete, "code");

        assertThat(transactionDuringTheCall).containsExactly(false);
        verify(connections).save(any(), eq(athlete), anyLong(), eq("sealed:access"), eq("sealed:refresh"), any());
    }

    /** The guard sees a transaction where there is one: the same proxy around a method that opens one. */
    @Test
    @DisplayName("il banco vede la transazione dove c'è")
    void theBenchSeesATransaction() {
        NothingBehind transactions = new NothingBehind();
        Opens opens = transactional(new Opens(), transactions);

        assertThat(opens.inside()).isTrue();
        assertThat(transactions.begun).hasSize(1);
    }

    static class Opens {
        @org.springframework.transaction.annotation.Transactional
        public boolean inside() {
            return TransactionSynchronizationManager.isActualTransactionActive();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T transactional(T target, NothingBehind transactions) {
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (T) proxy.getProxy();
    }
}
