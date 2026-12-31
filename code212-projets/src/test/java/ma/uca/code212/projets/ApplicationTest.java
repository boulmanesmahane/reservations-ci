package ma.uca.code212.projets;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ApplicationTest {
    @Test
    void defaultsToIpv4Loopback() throws Exception {
        var server = Application.start(0);
        try {
            assertEquals("127.0.0.1", server.getAddress().getAddress().getHostAddress());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void canListenOnAllInterfacesForDocker() throws Exception {
        var server = Application.start(0, "0.0.0.0");
        try {
            org.junit.jupiter.api.Assertions.assertTrue(server.getAddress().getAddress().isAnyLocalAddress());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void healthOnlyAcceptsGetOnExactPath() throws Exception {
        var server = Application.start(0);
        try {
            var client = HttpClient.newHttpClient();
            var url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/health");
            var request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(5));
            var body = HttpResponse.BodyHandlers.ofString();
            var response = client.send(request.GET().build(), body);
            assertEquals(200, response.statusCode());
            assertEquals("ok\n", response.body());
            assertEquals(405, client.send(request.DELETE().build(), body).statusCode());
            assertEquals(404, client.send(request.uri(url.resolve("/health/x")).GET().build(), body).statusCode());
        } finally {
            server.stop(0);
        }
    }
}
