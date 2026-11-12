package app.myono.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.function.IntFunction;

import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Un fornitore finto, in locale, che parla come OpenAI: per le prove che guardano la richiesta vera che esce dall'SDK.
 *
 * <p>Con Spring AI 2 (18/10) il modello si chiama dall'SDK di OpenAI su OkHttp, non più da un {@code RestClient}, e un
 * server finto di Spring non lo vede: serve un server HTTP vero. Ogni percorso ha la sua risposta per numero di
 * richiesta, e ogni corpo ricevuto resta da leggere.
 */
public final class FakeProvider implements AutoCloseable {

    /** Una risposta: lo stato, il corpo, e quanto aspettare prima di darla (un fornitore appeso). */
    public record Reply(int status, String body, Duration delay) {

        public static Reply ok(String body) {
            return new Reply(200, body, Duration.ZERO);
        }
    }

    /** Una risposta di Chat Completions con un testo e l'uso. */
    public static String completion(String text) {
        return """
                {"id":"chatcmpl-1","object":"chat.completion","created":1759600000,"model":"gpt-6-luna-2026-09-22",
                 "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"%s"}}],
                 "usage":{"prompt_tokens":12,"completion_tokens":1,"total_tokens":13}}""".formatted(text);
    }

    private static final ObjectMapper JSON = app.myono.TestJson.mapper();

    private final HttpServer server;
    private final Map<String, List<JsonNode>> asked = new ConcurrentHashMap<>();
    private final Map<String, IntFunction<Reply>> replies = new ConcurrentHashMap<>();

    public FakeProvider() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        server.setExecutor(Executors.newCachedThreadPool());
        for (String path : List.of("/v1/chat/completions", "/v1/responses")) {
            asked.put(path, new CopyOnWriteArrayList<>());
            server.createContext(path, exchange -> {
                List<JsonNode> bodies = asked.get(path);
                bodies.add(JSON.readTree(exchange.getRequestBody()));
                IntFunction<Reply> answer = replies.getOrDefault(path, round -> Reply.ok(completion("ok")));
                Reply reply = answer.apply(bodies.size());
                try {
                    Thread.sleep(reply.delay().toMillis());
                    byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(reply.status(), bytes.length);
                    exchange.getResponseBody().write(bytes);
                } catch (InterruptedException | IOException gone) {
                    // Chi ha chiesto non aspetta più: è quello che la prova voleva vedere.
                } finally {
                    exchange.close();
                }
            });
        }
        server.start();
    }

    /** L'indirizzo da dare al modello, come {@code spring.ai.openai.base-url}. */
    public String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    /** Le risposte di Chat Completions, per numero di richiesta (da 1). */
    public FakeProvider completions(IntFunction<Reply> reply) {
        replies.put("/v1/chat/completions", reply);
        return this;
    }

    /** Le risposte della Responses API, per numero di richiesta (da 1). */
    public FakeProvider responses(IntFunction<Reply> reply) {
        replies.put("/v1/responses", reply);
        return this;
    }

    /** I corpi arrivati a Chat Completions, in ordine. */
    public List<JsonNode> completionsAsked() {
        return asked.get("/v1/chat/completions");
    }

    /** I corpi arrivati alla Responses API, in ordine. */
    public List<JsonNode> responsesAsked() {
        return asked.get("/v1/responses");
    }

    /**
     * Un {@code OpenAiChatModel} vero che parla a questo server, con i default di {@code application.properties}
     * (temperatura 0,3, 700 token), l'SDK senza ritentativi suoi e i limiti di {@link AiConfig} sopra.
     */
    public OpenAiChatModel model(String modelName, OpenAiHttpClientBuilderCustomizer limits) {
        return OpenAiChatModel.builder()
                .options(OpenAiChatOptions.builder().baseUrl(base()).apiKey("test-key").maxRetries(0)
                        .model(modelName).temperature(0.3).maxTokens(700).build())
                .httpClientBuilderCustomizer(limits)
                .build();
    }

    @Override
    public void close() {
        server.stop(0);
        ((java.util.concurrent.ExecutorService) server.getExecutor()).shutdownNow();
    }
}
