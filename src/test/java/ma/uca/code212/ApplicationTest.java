package ma.uca.code212;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class ApplicationTest {
    private static final HttpClient CLIENT = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5)).build();
    private HttpServer serveur;

    @BeforeEach
    void lancer() throws IOException {
        serveur = Application.demarrer(0);
    }

    @AfterEach
    void arreter() {
        if (serveur != null) {
            serveur.stop(0);
        }
    }

    private HttpResponse<String> appeler(String methode, String chemin)
            throws IOException, InterruptedException {
        var uri = URI.create("http://127.0.0.1:" + serveur.getAddress().getPort() + chemin);
        var requete = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5))
            .method(methode, HttpRequest.BodyPublishers.noBody()).build();
        return CLIENT.send(requete, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private void verifier(HttpResponse<String> reponse, int statut, String contenu) {
        assertEquals(statut, reponse.statusCode());
        assertEquals("text/plain; charset=UTF-8",
            reponse.headers().firstValue("Content-Type").orElseThrow());
        assertEquals(contenu, reponse.body());
    }

    @Test
    void healthConfirmeLaDisponibilite() throws Exception {
        verifier(appeler("GET", "/health"), 200, "ok\n");
    }

    @Test
    void catalogueTrieParCode() throws Exception {
        verifier(appeler("GET", "/materiels"), 200,
            "3D-01 Imprimante 3D\nCAM-01 Caméra\nVR-01 Casque VR\n");
    }

    @Test
    void listeLaReservationDeDemonstration() throws Exception {
        verifier(appeler("GET", "/reservations"), 200,
            "Reservation[id=1, materiel=CAM-01, demandeur=Equipe demo, "
            + "debut=2026-12-15T09:00, fin=2026-12-15T10:00]\n");
    }

    @Test
    void sousCheminRefuseParApplication() throws Exception {
        verifier(appeler("GET", "/health/detail"), 404, "Route inconnue\n");
    }

    @Test
    void routeSansContexteRefuseeParServeur() throws Exception {
        assertEquals(404, appeler("GET", "/inconnue").statusCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/health", "/materiels", "/reservations"})
    void postRefuseAvecMethodeAutorisee(String chemin) throws Exception {
        var reponse = appeler("POST", chemin);
        verifier(reponse, 405, "Méthode non autorisée\n");
        assertEquals("GET", reponse.headers().firstValue("Allow").orElseThrow());
    }
}
