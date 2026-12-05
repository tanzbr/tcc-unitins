package br.edu.unitins.tcc.integrations.ollama;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import br.edu.unitins.tcc.recomendacao.GenerationSettings;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatMessage;
import br.edu.unitins.tcc.integrations.ollama.OllamaDtos.ChatRequest;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.TimeoutException;

@QuarkusTest
class OllamaAbsoluteDeadlineTest {

    private static final Duration CALL_DEADLINE = Duration.ofMillis(200);
    private static final Duration CHUNK_INTERVAL = Duration.ofMillis(20);
    private static final String SECRET_MARKER = "secret-body-marker";

    /** O deadline do chat é o limite congelado do modelo: vira LLM_TIMEOUT, não indisponibilidade. */
    @Test
    void chatAbortsActiveResponseAtAbsoluteDeadline() throws Exception {
        String body = """
                {"model":"fixture-chat","message":{"role":"assistant","content":"%s"},
                 "secret":"%s"}
                """.formatted("x".repeat(1_000), SECRET_MARKER);

        assertAbsoluteDeadline("/api/chat", body, LlmTimeoutException.class,
                "O modelo não respondeu dentro do limite configurado", (client, configuration) -> client.chat(
                new ChatRequest(List.of(new ChatMessage("user", "alerta"))),
                configuration, java.util.UUID.randomUUID()));
    }

    @Test
    void embeddingAbortsActiveResponseAtAbsoluteDeadline() throws Exception {
        String vector = String.join(",", java.util.Collections.nCopies(768, "0.25"));
        String body = "{\"embeddings\":[[" + vector + "]],\"secret\":\"" + SECRET_MARKER + "\"}";

        assertAbsoluteDeadline("/api/embed", body, LlmUnavailableException.class,
                "O Ollama não respondeu dentro do limite configurado", (client, configuration) -> client.embed(
                        "fixture-embedding", "alerta", configuration, java.util.UUID.randomUUID()));
    }

    private static void assertAbsoluteDeadline(
            String path,
            String responseBody,
            Class<? extends RuntimeException> expected,
            String message,
            ClientCall call) throws Exception {
        try (StreamingServer server = new StreamingServer(path, responseBody)) {
            OllamaConfig config = config(server.baseUri());
            OllamaCallBudget budget = new OllamaCallBudget();
            OllamaClient client = new OllamaClient(new OllamaClientProducer(config, budget), budget);
            GenerationSettings configuration = new GenerationSettings("fixture-chat", "fixture-embedding", "fixture", "/prompts/fixture.txt", "{{ALERT}} {{HISTORICAL_CASES}} {{ALLOWED_CATALOG}}", 5, 0.0, 42L, CALL_DEADLINE, "fixture");

            long started = System.nanoTime();
            RuntimeException failure = assertThrows(expected, () -> call.invoke(client, configuration));
            Duration elapsed = Duration.ofNanos(System.nanoTime() - started);

            assertEquals(message, failure.getMessage());
            assertInstanceOf(TimeoutException.class, failure.getCause());
            assertFalse(failureChain(failure).contains(SECRET_MARKER));
            assertTrue(elapsed.compareTo(CALL_DEADLINE.minusMillis(50)) >= 0,
                    () -> "A chamada falhou antes do deadline absoluto: " + elapsed);
            assertTrue(elapsed.compareTo(Duration.ofMillis(800)) < 0,
                    () -> "A chamada excedeu o deadline absoluto: " + elapsed);
            assertTrue(server.awaitClientDisconnect(Duration.ofSeconds(1)),
                    "O cancelamento do deadline não encerrou a resposta upstream");
            assertFalse(server.completedResponse(),
                    "O servidor concluiu o corpo depois de o cliente reportar timeout");
            assertTrue(server.writtenChunks() >= 2,
                    "A resposta precisa produzir atividade antes do deadline");
        }
    }

    private static String failureChain(Throwable failure) {
        StringBuilder messages = new StringBuilder();
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current.getMessage() != null) {
                messages.append(current.getMessage());
            }
        }
        return messages.toString();
    }

    private static OllamaConfig config(URI baseUri) {
        return new OllamaConfig() {
            @Override
            public URI baseUrl() {
                return baseUri;
            }

        };
    }

    @FunctionalInterface
    private interface ClientCall {
        void invoke(OllamaClient client, GenerationSettings configuration);
    }

    private static final class StreamingServer implements AutoCloseable {
        private static final int CHUNK_COUNT = 50;

        private final HttpServer server;
        private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
        private final CountDownLatch clientDisconnected = new CountDownLatch(1);
        private final AtomicBoolean completedResponse = new AtomicBoolean();
        private final AtomicInteger writtenChunks = new AtomicInteger();

        private StreamingServer(String path, String responseBody) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(workers);
            server.createContext(path, exchange -> stream(exchange, responseBody));
            server.start();
        }

        private URI baseUri() {
            return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        }

        private void stream(HttpExchange exchange, String responseBody) {
            try {
                exchange.getRequestBody().readAllBytes();
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, 0);
                try (OutputStream output = exchange.getResponseBody()) {
                    for (byte[] chunk : chunks(responseBody)) {
                        output.write(chunk);
                        output.flush();
                        writtenChunks.incrementAndGet();
                        Thread.sleep(CHUNK_INTERVAL);
                    }
                    completedResponse.set(true);
                }
            } catch (IOException exception) {
                clientDisconnected.countDown();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        }

        private static List<byte[]> chunks(String body) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            int chunkSize = Math.max(1, (bytes.length + CHUNK_COUNT - 1) / CHUNK_COUNT);
            List<byte[]> chunks = new ArrayList<>();
            for (int offset = 0; offset < bytes.length; offset += chunkSize) {
                int length = Math.min(chunkSize, bytes.length - offset);
                chunks.add(java.util.Arrays.copyOfRange(bytes, offset, offset + length));
            }
            return chunks;
        }

        private boolean awaitClientDisconnect(Duration timeout) throws InterruptedException {
            return clientDisconnected.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }

        private boolean completedResponse() {
            return completedResponse.get();
        }

        private int writtenChunks() {
            return writtenChunks.get();
        }

        @Override
        public void close() throws InterruptedException {
            server.stop(0);
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(2, TimeUnit.SECONDS),
                    "O servidor HTTP de teste não encerrou");
        }
    }
}
