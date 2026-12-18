package com.aureliatravel.backend.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** NS-19: the backend's ML client sends the shared key (and nothing when none is configured). */
class MlServiceAuthTest {

    private HttpServer server;
    private final AtomicReference<String> receivedKey = new AtomicReference<>();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/health", exchange -> {
            receivedKey.set(exchange.getRequestHeaders().getFirst(RestClientConfig.ML_API_KEY_HEADER));
            byte[] body = "{\"status\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private RestClient client(String key) {
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        return new RestClientConfig().mlRestClient(RestClient.builder(), url, 2000, key);
    }

    @Test
    void sharedKeyIsSentOnEveryRequest() {
        client("  s3cret-key  ").get().uri("/health").retrieve().toBodilessEntity();
        assertEquals("s3cret-key", receivedKey.get());
    }

    @Test
    void noHeaderWhenNoKeyIsConfigured() {
        client("").get().uri("/health").retrieve().toBodilessEntity();
        assertNull(receivedKey.get());
    }
}
