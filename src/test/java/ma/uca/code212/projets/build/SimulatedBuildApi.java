package ma.uca.code212.projets.build;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import ma.uca.code212.projets.domain.BuildResult;

/** Fournisseur HTTP de test autonome pour l'API de build simulée. */
final class SimulatedBuildApi implements AutoCloseable {
    private static final String BUILDS_PATH = "/builds/";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Map<Long, BuildResult> builds = new ConcurrentHashMap<>();
    private final HttpServer server;

    SimulatedBuildApi() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(BUILDS_PATH, this::handleBuild);
        server.start();
    }

    int port() {
        return server.getAddress().getPort();
    }

    void addBuild(BuildResult result) {
        builds.put(result.buildNumber(), result);
    }

    private void handleBuild(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!exchange.getRequestMethod().equals("GET")) {
                exchange.getResponseHeaders().set("Allow", "GET");
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            var rawNumber = exchange.getRequestURI().getPath().substring(BUILDS_PATH.length());
            BuildResult result;
            try {
                result = builds.get(Long.parseLong(rawNumber));
            } catch (NumberFormatException notABuildNumber) {
                result = null;
            }
            if (result == null) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            byte[] body = JSON.writeValueAsBytes(Map.of(
                "commit", result.commitSha(),
                "buildNumber", result.buildNumber(),
                "passed", result.passed()));
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
