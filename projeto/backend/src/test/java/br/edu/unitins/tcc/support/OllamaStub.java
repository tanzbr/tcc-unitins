package br.edu.unitins.tcc.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import io.vertx.core.json.JsonObject;

/**
 * Servidor HTTP local que imita o {@code /api/chat} do Ollama nos testes. A porta vem de
 * {@code tcc.ollama.base-url}; perfis de teste que reiniciam o Quarkus usam outra porta.
 */
public final class OllamaStub {

    private static HttpServer server;
    private static final List<String> REQUESTS = new ArrayList<>();
    private static String content = "";
    private static int status = 200;
    private static int tagsStatus = 200;
    private static List<String> models = List.of();

    private OllamaStub() {
    }

    public static synchronized void start() {
        if (server != null) {
            return;
        }
        int port = java.net.URI.create(org.eclipse.microprofile.config.ConfigProvider.getConfig()
                .getValue("tcc.ollama.base-url", String.class)).getPort();
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        } catch (IOException exception) {
            throw new IllegalStateException("Não foi possível iniciar o stub do Ollama na porta " + port, exception);
        }
        server.createContext("/api/chat", OllamaStub::chat);
        server.createContext("/api/tags", OllamaStub::tags);
        server.start();
    }

    public static synchronized void reset(String responseContent) {
        start();
        REQUESTS.clear();
        content = responseContent;
        status = 200;
        tagsStatus = 200;
        models = List.of("mistral:7b-instruct-v0.3-q4_K_M", "nomic-embed-text:v1.5");
    }

    /** Modelos anunciados em /api/tags. */
    public static synchronized void models(String... names) {
        models = List.of(names);
    }

    public static synchronized void failTags(int httpStatus) {
        tagsStatus = httpStatus;
    }

    private static void tags(HttpExchange exchange) throws IOException {
        String response;
        int code;
        synchronized (OllamaStub.class) {
            exchange.getRequestBody().readAllBytes();
            code = tagsStatus;
            io.vertx.core.json.JsonArray array = new io.vertx.core.json.JsonArray();
            models.forEach(name -> array.add(new JsonObject().put("name", name).put("model", name)));
            response = code == 200 ? new JsonObject().put("models", array).encode() : "{}";
        }
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    public static synchronized void fail(int httpStatus) {
        status = httpStatus;
    }

    public static synchronized List<String> requests() {
        return List.copyOf(REQUESTS);
    }

    private static void chat(HttpExchange exchange) throws IOException {
        String response;
        int code;
        synchronized (OllamaStub.class) {
            try (InputStream body = exchange.getRequestBody()) {
                REQUESTS.add(new String(body.readAllBytes(), StandardCharsets.UTF_8));
            }
            code = status;
            response = code == 200
                    ? new JsonObject()
                            .put("model", "mistral:7b-instruct-v0.3-q4_K_M")
                            .put("message", new JsonObject().put("role", "assistant").put("content", content))
                            .put("done", true)
                            .encode()
                    : "{\"error\":\"indisponível\"}";
        }
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
