package ma.uca.code212.projets.build;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.*;

class BuildResultHttpClientTest {
    private static final String SHA = "a".repeat(40);
    private HttpServer server;
    private BuildResultHttpClient client;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        client = new BuildResultHttpClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()));
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidResponses")
    void rejectsInvalidResponse(String description, String body, String expectedMessage) {
        respond(200, body);

        var failure = assertThrows(IOException.class, () -> client.fetch(42));

        assertTrue(failure.getMessage().contains(expectedMessage), failure.getMessage());
    }

    @Test
    void rejectsAnHttpErrorEvenWithAValidBody() {
        respond(404, json('"' + SHA + '"', "42", "true"));

        var failure = assertThrows(IOException.class, () -> client.fetch(42));

        assertTrue(failure.getMessage().contains("HTTP 404"));
    }

    private void respond(int status, String body) {
        server.createContext("/builds/42", exchange -> {
            try (exchange) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
    }

    private static Stream<Arguments> invalidResponses() {
        String sha = '"' + SHA + '"';
        return Stream.of(
            Arguments.of("commit absent", "{\"buildNumber\":42,\"passed\":true}", "commit"),
            Arguments.of("buildNumber absent", "{\"commit\":" + sha + ",\"passed\":true}", "buildNumber"),
            Arguments.of("passed absent", "{\"commit\":" + sha + ",\"buildNumber\":42}", "passed"),
            Arguments.of("commit nul", json("null", "42", "true"), "commit"),
            Arguments.of("SHA tronqué", json("\"abcdef\"", "42", "true"), "40 caractères hexadécimaux"),
            Arguments.of("numéro chaîne", json(sha, "\"42\"", "true"), "buildNumber"),
            Arguments.of("numéro décimal", json(sha, "42.0", "true"), "buildNumber"),
            Arguments.of("numéro hors long", json(sha, "9223372036854775808", "true"), "buildNumber"),
            Arguments.of("numéro non positif", json(sha, "0", "true"), "strictement positif"),
            Arguments.of("numéro différent", json(sha, "43", "true"), "diffère du numéro demandé"),
            Arguments.of("passed chaîne", json(sha, "42", "\"false\""), "passed"),
            Arguments.of("passed nul", json(sha, "42", "null"), "passed"),
            Arguments.of("JSON mal formé", "{", "Réponse de l'API de build invalide"),
            Arguments.of("racine non objet", "[]", "objet JSON")
        );
    }

    private static String json(String commit, String buildNumber, String passed) {
        return "{\"commit\":%s,\"buildNumber\":%s,\"passed\":%s}".formatted(commit, buildNumber, passed);
    }
}
