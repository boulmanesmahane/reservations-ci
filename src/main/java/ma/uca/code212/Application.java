package ma.uca.code212;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

public final class Application {
    private Application() {}

    public static void main(String[] args) throws IOException {
        int port = args.length == 0 ? 8080 : Integer.parseInt(args[0]);
        String adresse = args.length < 2 ? "127.0.0.1" : args[1];
        var service = new ServiceReservations();
        var debut = LocalDateTime.of(2026, 12, 15, 9, 0);
        service.reserver("CAM-01", "Equipe demo", debut, debut.plusHours(1));

        var serveur = HttpServer.create(new InetSocketAddress(adresse, port), 0);
        String mode = System.getenv("CODE212_DEMO05");
        if (mode != null) {
            if (!"normal".equals(mode) && !"slow".equals(mode)) {
                throw new IllegalArgumentException("CODE212_DEMO05: normal ou slow");
            }
            serveur.setExecutor(Executors.newFixedThreadPool(4));
        }
        serveur.createContext("/health", exchange -> repondre(exchange, "/health", "ok - version 2\n"));
        serveur.createContext("/materiels", exchange -> {
            if ("slow".equals(mode) && "GET".equals(exchange.getRequestMethod())
                    && "/materiels".equals(exchange.getRequestURI().getPath())) {
                try {
                    Thread.sleep(800);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    exchange.close();
                    return;
                }
            }
            var catalogue = service.catalogue().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey())
                .map(entree -> entree.getKey() + " " + entree.getValue())
                .collect(Collectors.joining("\n", "", "\n"));
            repondre(exchange, "/materiels", catalogue);
        });
        serveur.createContext("/reservations", exchange -> {
            var liste = service.lister().stream()
                .map(Reservation::toString)
                .collect(Collectors.joining("\n", "", "\n"));
            repondre(exchange, "/reservations", liste);
        });
        serveur.start();
        System.out.println("Code 212 : écoute sur " + serveur.getAddress());
    }

    private static void repondre(HttpExchange exchange, String route, String contenu)
        throws IOException {
        try (exchange) {
            int statut = 200;
            if (!route.equals(exchange.getRequestURI().getPath())) {
                statut = 404;
                contenu = "Route inconnue\n";
            } else if (!"GET".equals(exchange.getRequestMethod())) {
                statut = 405;
                exchange.getResponseHeaders().set("Allow", "GET");
                contenu = "Méthode non autorisée\n";
            }
            byte[] donnees = contenu.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(statut, donnees.length);
            exchange.getResponseBody().write(donnees);
        }
    }
}
