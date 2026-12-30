package ma.uca.code212.projets.build;

import au.com.dius.pact.consumer.MockServer;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.RequestResponsePact;
import au.com.dius.pact.core.model.annotations.Pact;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import ma.uca.code212.projets.domain.BuildResult;
import ma.uca.code212.projets.domain.Submission;
import org.junit.jupiter.api.Test;

import static ma.uca.code212.projets.domain.SubmissionStatus.*;
import static org.junit.jupiter.api.Assertions.*;

@PactConsumerTest
@PactTestFor(providerName = "simulated-build-api", pactVersion = PactSpecVersion.V3)
class BuildResultPactTest {
    private static final String CONSUMER = "code212-projets";
    private static final String PASSED_SHA = "a".repeat(40);
    private static final String FAILED_SHA = "b".repeat(40);
    private static final long PASSED_BUILD = 3_000_000_001L;
    private static final long FAILED_BUILD = 3_000_000_002L;
    private static final Instant CREATED_AT = Instant.parse("2026-12-30T08:00:00Z");
    private static final Instant CHECKED_AT = CREATED_AT.plusSeconds(1);

    @Pact(consumer = CONSUMER)
    public RequestResponsePact passedBuild(PactDslWithProvider builder) {
        return buildInteraction(builder, "a successful build exists", "get a successful build",
            PASSED_BUILD, PASSED_SHA, true);
    }

    @Pact(consumer = CONSUMER)
    public RequestResponsePact failedBuild(PactDslWithProvider builder) {
        return buildInteraction(builder, "a failed build exists", "get a failed build",
            FAILED_BUILD, FAILED_SHA, false);
    }

    @Test
    @PactTestFor(pactMethod = "passedBuild", pactVersion = PactSpecVersion.V3)
    void fetchesSuccessfulBuildAndAppliesExistingCommitRule(MockServer server) throws Exception {
        var result = new BuildResultHttpClient(URI.create(server.getUrl())).fetch(PASSED_BUILD);
        assertEquals(new BuildResult(PASSED_SHA, PASSED_BUILD, true), result);

        var matching = submissionFor(PASSED_SHA);
        matching.applyBuildResult(result, CHECKED_AT);
        assertEquals(VERIFIED, matching.status());
        assertEquals(PASSED_BUILD, matching.buildNumber());

        var mismatching = submissionFor(FAILED_SHA);
        assertThrows(IllegalArgumentException.class, () -> mismatching.applyBuildResult(result, CHECKED_AT));
        assertEquals(FAILED_SHA, mismatching.commitSha());
        assertEquals(VERIFYING, mismatching.status());
        assertEquals(CREATED_AT, mismatching.updatedAt());
        assertNull(mismatching.buildNumber());
        assertNull(mismatching.digest());
    }

    @Test
    @PactTestFor(pactMethod = "failedBuild", pactVersion = PactSpecVersion.V3)
    void fetchesFailedBuildAndAppliesItToMatchingSubmission(MockServer server) throws Exception {
        var result = new BuildResultHttpClient(URI.create(server.getUrl())).fetch(FAILED_BUILD);
        assertEquals(new BuildResult(FAILED_SHA, FAILED_BUILD, false), result);

        var submission = submissionFor(FAILED_SHA);
        submission.applyBuildResult(result, CHECKED_AT);
        assertEquals(TO_FIX, submission.status());
        assertEquals(FAILED_BUILD, submission.buildNumber());
    }

    private static RequestResponsePact buildInteraction(PactDslWithProvider builder, String state, String description,
                                                       long buildNumber, String sha, boolean passed) {
        return builder.given(state)
            .uponReceiving(description)
            .path("/builds/" + buildNumber)
            .method("GET")
            .headers(Map.of("Accept", "application/json"))
            .willRespondWith()
            .status(200)
            .headers(Map.of("Content-Type", "application/json"))
            .body(new PactDslJsonBody()
                .stringMatcher("commit", "[0-9a-fA-F]{40}", sha)
                .numberValue("buildNumber", buildNumber)
                .booleanValue("passed", passed))
            .toPact();
    }

    private static Submission submissionFor(String sha) {
        return new Submission(UUID.randomUUID(), UUID.randomUUID(), 1, sha, CREATED_AT);
    }
}
