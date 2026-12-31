package ma.uca.code212.projets;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import ma.uca.code212.projets.domain.BuildResult;
import ma.uca.code212.projets.domain.Project;
import ma.uca.code212.projets.domain.Submission;

public final class Application {
    private Application() {}

    public static void main(String[] args) throws IOException {
        if (args.length == 1 && "--demo".equals(args[0])) {
            demo();
            return;
        }
        int port = args.length == 0 ? 8081 : Integer.parseInt(args[0]);
        var server = args.length < 2 ? start(port) : start(port, args[1]);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(0)));
        System.out.println("GET /health sur " + server.getAddress());
    }

    static HttpServer start(int port) throws IOException {
        return start(port, "127.0.0.1");
    }

    static HttpServer start(int port, String address) throws IOException {
        var server = HttpServer.create(new InetSocketAddress(address, port), 0);
        server.createContext("/health", request -> {
            try (request) {
                if (!"/health".equals(request.getRequestURI().getPath())) {
                    request.sendResponseHeaders(404, -1);
                } else if (!"GET".equals(request.getRequestMethod())) {
                    request.getResponseHeaders().set("Allow", "GET");
                    request.sendResponseHeaders(405, -1);
                } else {
                    byte[] body = "ok\n".getBytes(StandardCharsets.UTF_8);
                    request.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
                    request.sendResponseHeaders(200, body.length);
                    request.getResponseBody().write(body);
                }
            }
        });
        server.start();
        return server;
    }

    // Données fictives, sans accès au réseau ni à une base persistante.
    private static void demo() {
        var project = new Project(UUID.randomUUID(), "Code 212");
        for (int version = 1; version <= 3; version++) {
            String sha = Integer.toString(version).repeat(40);
            var time = Instant.parse("2026-01-01T00:00:00Z").plusSeconds(10L * version);
            var submission = new Submission(UUID.randomUUID(), project.id(), version, sha, time);
            String states = submission.status().name();
            submission.applyBuildResult(new BuildResult(sha, version, version != 1), time.plusSeconds(1));
            states += " -> " + submission.status();
            if (version > 1) {
                submission.startDeployment("sha256:" + Integer.toString(version).repeat(64), time.plusSeconds(2));
                states += " -> " + submission.status();
                submission.finishDeployment(version == 2, time.plusSeconds(3));
                states += " -> " + submission.status();
            }
            System.out.printf("V%d %s | SHA=%s build=%d digest=%s eligible=%s%n", version, states,
                sha, submission.buildNumber(), submission.digest(), submission.isEligibleForProductLabel());
        }
    }
}
