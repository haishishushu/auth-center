package io.github.haishishushu.authcenter.client.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

import io.github.haishishushu.authcenter.client.config.AuthCenterClientProperties;

class AuthCenterAuthorizationClientTest {

    private HttpServer server;
    private ExecutorService executor;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Test
    void returnsUnavailableWhenAuthCenterExceedsReadTimeout() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newSingleThreadExecutor();
        server.setExecutor(executor);
        server.createContext("/auth/introspect", exchange -> {
            try {
                Thread.sleep(1_000);
                byte[] response = "{\"data\":{\"active\":true}}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();

        AuthCenterClientProperties properties = new AuthCenterClientProperties();
        properties.setServerUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setApiKey("test-key");
        properties.setConnectTimeout(Duration.ofMillis(200));
        properties.setReadTimeout(Duration.ofMillis(100));
        AuthCenterAuthorizationClient client = new AuthCenterAuthorizationClient(properties, RestClient.builder());

        long startedAt = System.nanoTime();
        AuthorizationOutcome outcome = client.authenticate("access-token");
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);

        assertThat(outcome).isEqualTo(AuthorizationOutcome.UNAVAILABLE);
        assertThat(elapsed).isLessThan(Duration.ofMillis(800));
    }
}
