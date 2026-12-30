package ma.uca.code212.projets.domain;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static ma.uca.code212.projets.domain.SubmissionStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class SubmissionTest {
    private static final String SHA = "a123456789012345678901234567890123456789";
    private static final String OTHER_SHA = "b123456789012345678901234567890123456789";
    private static final String DIGEST = "sha256:" + "a".repeat(64);
    private static final Instant CREATED = Instant.parse("2026-12-30T09:00:00Z");
    private static final Instant BUILT = CREATED.plusSeconds(10);
    private static final Instant DEPLOYED = BUILT.plusSeconds(10);
    private static final Instant FINISHED = DEPLOYED.plusSeconds(10);

    private final Project project = new Project(UUID.randomUUID(), "Code 212");
    private final UUID id = UUID.randomUUID();
    private final Submission submission = new Submission(id, project.id(), 1, SHA, CREATED);

    @Test
    void createsSubmissionInVerifying() {
        assertEquals("Code 212", project.name());
        assertEquals(id, submission.id());
        assertEquals(project.id(), submission.projectId());
        assertEquals(1, submission.revision());
        assertEquals(SHA, submission.commitSha());
        assertEquals(CREATED, submission.createdAt());
        assertEquals(CREATED, submission.updatedAt());
        assertEquals(VERIFYING, submission.status());
        assertNull(submission.buildNumber());
        assertNull(submission.digest());
        assertFalse(submission.isEligibleForProductLabel());
    }

    @Test
    void rejectsInvalidProjectAndMissingSubmissionFields() {
        assertThrows(NullPointerException.class, () -> new Project(null, "Code 212"));
        assertThrows(IllegalArgumentException.class, () -> new Project(project.id(), " "));
        assertThrows(NullPointerException.class, () -> new Submission(null, project.id(), 1, SHA, CREATED));
        assertThrows(NullPointerException.class, () -> new Submission(id, null, 1, SHA, CREATED));
        assertThrows(NullPointerException.class, () -> new Submission(id, project.id(), 1, SHA, null));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void rejectsNonPositiveRevisionAndBuildNumber(int value) {
        assertThrows(IllegalArgumentException.class, () -> new Submission(id, project.id(), value, SHA, CREATED));
        assertThrows(IllegalArgumentException.class, () -> new BuildResult(SHA, value, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a123456", "z123456789012345678901234567890123456789"})
    void rejectsInvalidCommitSha(String sha) {
        assertThrows(IllegalArgumentException.class, () -> new Submission(id, project.id(), 1, sha, CREATED));
        assertThrows(IllegalArgumentException.class, () -> new BuildResult(sha, 1, true));
    }

    @Test
    void v1FailedBuildRequiresAFix() {
        submission.applyBuildResult(new BuildResult(SHA, 12, false), BUILT);
        assertEquals(TO_FIX, submission.status());
        assertEquals(12L, submission.buildNumber());
        assertEquals(BUILT, submission.updatedAt());
        assertFalse(submission.isEligibleForProductLabel());
        assertThrows(IllegalStateException.class, () -> submission.startDeployment(DIGEST, DEPLOYED));
    }

    @Test
    void v2SuccessfulBuildAndDeploymentMakeSubmissionReady() {
        submission.applyBuildResult(new BuildResult(SHA, 12, true), BUILT);
        assertEquals(VERIFIED, submission.status());
        assertFalse(submission.isEligibleForProductLabel());

        submission.startDeployment(DIGEST, DEPLOYED);
        assertEquals(DEPLOYING, submission.status());
        assertEquals(DIGEST, submission.digest());
        assertEquals(DEPLOYED, submission.updatedAt());
        assertFalse(submission.isEligibleForProductLabel());

        submission.finishDeployment(true, FINISHED);
        assertEquals(READY, submission.status());
        assertEquals(DIGEST, submission.digest());
        assertEquals(FINISHED, submission.updatedAt());
        assertEquals(CREATED, submission.createdAt());
        assertTrue(submission.isEligibleForProductLabel());
    }

    @Test
    void v3FailedDeploymentKeepsArtifactAndDisallowsLabel() {
        submission.applyBuildResult(new BuildResult(SHA, 12, true), BUILT);
        submission.startDeployment(DIGEST, DEPLOYED);
        submission.finishDeployment(false, FINISHED);

        assertEquals(DEPLOY_FAILED, submission.status());
        assertEquals(DIGEST, submission.digest());
        assertEquals(FINISHED, submission.updatedAt());
        assertFalse(submission.isEligibleForProductLabel());
        assertThrows(IllegalStateException.class, () -> submission.startDeployment(DIGEST, FINISHED));
    }

    @Test
    void rejectsBuildForAnotherCommitWithoutChangingSubmission() {
        assertThrows(IllegalArgumentException.class,
            () -> submission.applyBuildResult(new BuildResult(OTHER_SHA, 12, true), BUILT));
        assertEquals(SHA, submission.commitSha());
        assertEquals(VERIFYING, submission.status());
        assertEquals(CREATED, submission.updatedAt());
        assertNull(submission.buildNumber());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void repeatingTheSameResultLeavesUpdatedAtUnchanged(boolean passed) {
        submission.applyBuildResult(new BuildResult(SHA, 12, passed), BUILT);
        submission.applyBuildResult(new BuildResult("A" + SHA.substring(1), 12, passed), DEPLOYED);

        assertEquals(passed ? VERIFIED : TO_FIX, submission.status());
        assertEquals(BUILT, submission.updatedAt());
        assertEquals(12L, submission.buildNumber());
    }

    @Test
    void repeatedBuildResultDoesNotRewindDeployment() {
        var result = new BuildResult(SHA, 12, true);
        submission.applyBuildResult(result, BUILT);
        submission.startDeployment(DIGEST, DEPLOYED);
        submission.finishDeployment(true, FINISHED);
        submission.applyBuildResult(result, FINISHED.plusSeconds(10));

        assertEquals(READY, submission.status());
        assertEquals(FINISHED, submission.updatedAt());
        assertEquals(DIGEST, submission.digest());
    }

    @Test
    void rejectsChangedOutcomeOrBuildNumberForAcceptedCommit() {
        submission.applyBuildResult(new BuildResult(SHA, 12, true), BUILT);
        assertThrows(IllegalStateException.class,
            () -> submission.applyBuildResult(new BuildResult(SHA, 12, false), DEPLOYED));
        assertThrows(IllegalStateException.class,
            () -> submission.applyBuildResult(new BuildResult(SHA, 13, true), DEPLOYED));

        assertEquals(VERIFIED, submission.status());
        assertEquals(12L, submission.buildNumber());
        assertEquals(BUILT, submission.updatedAt());
    }

    @Test
    void rejectsOutOfOrderDeploymentAndDigestReplacement() {
        assertThrows(IllegalStateException.class, () -> submission.startDeployment(DIGEST, BUILT));
        assertThrows(IllegalStateException.class, () -> submission.finishDeployment(true, BUILT));
        submission.applyBuildResult(new BuildResult(SHA, 12, true), BUILT);
        assertThrows(IllegalStateException.class, () -> submission.finishDeployment(true, DEPLOYED));
        assertThrows(IllegalArgumentException.class, () -> submission.startDeployment(" ", DEPLOYED));
        assertEquals(VERIFIED, submission.status());
        assertNull(submission.digest());

        submission.startDeployment(DIGEST, DEPLOYED);
        assertThrows(IllegalStateException.class, () -> submission.startDeployment("other", FINISHED));
        assertEquals(DIGEST, submission.digest());
        assertEquals(DEPLOYED, submission.updatedAt());
    }

    @Test
    void rejectsAnEarlierTimestampWithoutChangingState() {
        var result = new BuildResult(SHA, 12, true);
        assertThrows(IllegalArgumentException.class,
            () -> submission.applyBuildResult(result, CREATED.minusSeconds(1)));
        assertEquals(VERIFYING, submission.status());
        assertNull(submission.buildNumber());
        assertEquals(CREATED, submission.updatedAt());
    }
}
