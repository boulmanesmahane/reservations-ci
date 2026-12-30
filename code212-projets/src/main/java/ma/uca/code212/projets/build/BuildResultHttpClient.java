package ma.uca.code212.projets.build;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Objects;
import ma.uca.code212.projets.domain.BuildResult;

/** Consommateur HTTP de l'API simulée de résultats de build. */
public final class BuildResultHttpClient {
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final ObjectMapper JSON = new ObjectMapper()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    private final URI baseUri;
    private final HttpClient httpClient;

    public BuildResultHttpClient(URI baseUri) {
        this.baseUri = Objects.requireNonNull(baseUri);
        this.httpClient = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    public BuildResult fetch(long buildNumber) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(baseUri.resolve("/builds/" + buildNumber))
            .header("Accept", "application/json")
            .timeout(TIMEOUT)
            .GET()
            .build();
        var response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("L'API de build a répondu HTTP " + response.statusCode());
        }
        var result = readResult(response.body());
        if (result.buildNumber() != buildNumber) {
            throw new IOException("Le numéro de build reçu diffère du numéro demandé");
        }
        return result;
    }

    private static BuildResult readResult(String body) throws IOException {
        try {
            var json = JSON.readTree(body);
            if (json == null || !json.isObject()) {
                throw new IOException("La réponse doit être un objet JSON");
            }
            var commit = json.path("commit");
            var buildNumber = json.path("buildNumber");
            var passed = json.path("passed");
            if (!commit.isTextual()) {
                throw new IOException("Le champ commit doit être une chaîne JSON");
            }
            if (!buildNumber.isIntegralNumber() || !buildNumber.canConvertToLong()) {
                throw new IOException("Le champ buildNumber doit être un entier JSON représentable par un long");
            }
            if (!passed.isBoolean()) {
                throw new IOException("Le champ passed doit être un booléen JSON");
            }
            return new BuildResult(commit.textValue(), buildNumber.longValue(), passed.booleanValue());
        } catch (JsonProcessingException | IllegalArgumentException failure) {
            throw new IOException("Réponse de l'API de build invalide : " + failure.getMessage(), failure);
        }
    }
}
