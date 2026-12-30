package ma.uca.code212.projets.domain;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static ma.uca.code212.projets.domain.SubmissionStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class SubmissionRestoreTest {
    private static final String SHA = "a".repeat(40);
    private static final long BUILD = 3_000_000_000L;
    private static final Instant CREATED = Instant.parse("2026-12-30T09:00:00Z");
    private static final Instant UPDATED = CREATED.plusSeconds(10);

    @ParameterizedTest
    @EnumSource(SubmissionStatus.class)
    void restoresEachValidStatusWithoutLosingState(SubmissionStatus status) {
        var id = UUID.randomUUID();
        var projectId = UUID.randomUUID();
        Long build = status == VERIFYING ? null : BUILD;
        String digest = switch (status) {
            case DEPLOYING, READY, DEPLOY_FAILED -> "sha256:artifact";
            default -> null;
        };
        Instant updated = status == VERIFYING ? CREATED : UPDATED;
        var submission = Submission.restore(id, projectId, 2, SHA, status, build, digest, CREATED, updated);

        assertEquals(id, submission.id());
        assertEquals(projectId, submission.projectId());
        assertEquals(2, submission.revision());
        assertEquals(SHA, submission.commitSha());
        assertEquals(status, submission.status());
        assertEquals(build, submission.buildNumber());
        assertEquals(digest, submission.digest());
        assertEquals(CREATED, submission.createdAt());
        assertEquals(updated, submission.updatedAt());
        if (build != null) {
            submission.applyBuildResult(new BuildResult(SHA, build, status != TO_FIX), updated.plusSeconds(1));
            assertEquals(updated, submission.updatedAt());
        }
    }

    @Test
    void rejectsInvalidSnapshots() {
        var id = UUID.randomUUID();
        var projectId = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,
            () -> Submission.restore(id, projectId, 1, SHA, VERIFYING, null, null, CREATED, UPDATED));
        assertThrows(IllegalArgumentException.class,
            () -> Submission.restore(id, projectId, 1, SHA, VERIFIED, null, null, CREATED, UPDATED));
        assertThrows(IllegalArgumentException.class,
            () -> Submission.restore(id, projectId, 1, SHA, READY, BUILD, null, CREATED, UPDATED));
        assertThrows(IllegalArgumentException.class,
            () -> Submission.restore(id, projectId, 1, SHA, READY, BUILD, " ", CREATED, UPDATED));
    }
}
