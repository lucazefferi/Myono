package app.myono.config;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import okhttp3.Interceptor;
import okhttp3.Response;

/**
 * I tempi d'attesa e i ritentativi di ogni richiesta al modello che passa dall'SDK di OpenAI (Spring AI 2, 18/10).
 *
 * <p><b>Perché qui.</b> Con Spring AI 1 il modello si chiamava da un {@code RestClient} che costruivamo noi: cinque secondi
 * per il collegamento, sessanta per la lettura ({@link AiConfig#CONNECT_TIMEOUT}, verifica di settembre A-4), e un
 * ritentativo per richiesta che non ripartiva su un'attesa scaduta (scan S-134: un fornitore bloccato teneva un posto e
 * l'atleta 121 secondi invece di 60). Spring AI 2 parla con l'SDK su OkHttp, che prende una durata sola - il collegamento
 * resta al minuto - e ritenta anche un'attesa scaduta. Quindi l'SDK non ritenta ({@code spring.ai.openai.max-retries=0}),
 * e questo interceptor, che Spring AI mette su ogni chiamata ({@code OpenAiHttpClientBuilderCustomizer}), rimette le due
 * regole com'erano: i tempi su ogni richiesta, e un altro tentativo solo per quello che un secondo tentativo può
 * risolvere - un 5xx, una connessione rifiutata o caduta, un collegamento scaduto. Mai il credito del fornitore finito
 * ({@link ProviderCredit}, 14/11), che si dice una volta nel registro.
 *
 * <p><b>La richiesta, non il turno.</b> Si ritenta la singola richiesta HTTP, come faceva Spring AI 1: ritentare la
 * chiamata intera rifarebbe anche gli strumenti già eseguiti in un turno, e una proposta si salverebbe due volte.
 */
final class ModelCallLimits implements Interceptor {

    private final Duration connect;
    private final Duration read;
    private final int attempts;
    private final Duration firstWait;
    private final double multiplier;
    private final Duration longestWait;
    private final ProviderCredit credit;

    ModelCallLimits(Duration connect, Duration read, int attempts, Duration firstWait, double multiplier,
            Duration longestWait, ProviderCredit credit) {
        this.connect = connect;
        this.read = read;
        this.attempts = Math.max(1, attempts);
        this.firstWait = firstWait;
        this.multiplier = multiplier;
        this.longestWait = longestWait;
        this.credit = credit;
    }

    @Override
    public Response intercept(Chain chain) throws IOException {
        Chain limited = chain.withConnectTimeout((int) connect.toMillis(), TimeUnit.MILLISECONDS)
                .withReadTimeout((int) read.toMillis(), TimeUnit.MILLISECONDS);
        Duration wait = firstWait;
        for (int attempt = 1; ; attempt++) {
            try {
                Response response = limited.proceed(chain.request());
                if (creditExhausted(response)) {
                    // Il credito finito non torna con un secondo tentativo (14/11, ProviderCredit): si dice, e si risponde.
                    credit.noticed("the SDK", response.code());
                    return response;
                }
                if (response.code() < 500 || attempt >= attempts) {
                    return response;
                }
                response.close();
            } catch (IOException failure) {
                if (attempt >= attempts || !AiConfig.worthAnotherTry(failure)) {
                    throw failure;
                }
            }
            pause(wait);
            wait = Duration.ofMillis(Math.min(longestWait.toMillis(), (long) (wait.toMillis() * multiplier)));
        }
    }

    /** Una risposta d'errore che dice il credito finito: il corpo si sbircia, e resta intero per l'SDK che lo legge. */
    private static boolean creditExhausted(Response response) throws IOException {
        return response.code() >= 400 && ProviderCredit.exhausted(response.code(), response.peekBody(4096).string());
    }

    private static void pause(Duration wait) throws InterruptedIOException {
        try {
            Thread.sleep(wait.toMillis());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("interrupted while waiting to ask the model again");
        }
    }
}
