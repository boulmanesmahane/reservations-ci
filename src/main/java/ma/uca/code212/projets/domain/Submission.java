package ma.uca.code212.projets.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class Submission {
    private final UUID id;
    private final UUID projectId;
    private final int revision;
    private final String commitSha;
    private final Instant createdAt;
    private SubmissionStatus status = SubmissionStatus.VERIFYING;
    private BuildResult buildResult;
    private String digest;
    private Instant updatedAt;

    public Submission(UUID id, UUID projectId, int revision, String commitSha, Instant createdAt) {
        this.id = Objects.requireNonNull(id, "L'identifiant de la soumission est obligatoire");
        this.projectId = Objects.requireNonNull(projectId, "L'identifiant du projet est obligatoire");
        if (revision <= 0) {
            throw new IllegalArgumentException("La révision doit être strictement positive");
        }
        this.revision = revision;
        this.commitSha = BuildResult.normalizeCommitSha(commitSha);
        this.createdAt = Objects.requireNonNull(createdAt, "La date de création est obligatoire");
        this.updatedAt = createdAt;
    }

    public void applyBuildResult(BuildResult result, Instant occurredAt) {
        Objects.requireNonNull(result, "Le résultat de build est obligatoire");
        if (!commitSha.equals(result.commitSha())) {
            throw new IllegalArgumentException("Le résultat concerne un autre commit");
        }
        if (result.equals(buildResult)) {
            return;
        }
        requireStatus(SubmissionStatus.VERIFYING);
        checkTimestamp(occurredAt);
        buildResult = result;
        status = result.passed() ? SubmissionStatus.VERIFIED : SubmissionStatus.TO_FIX;
        updatedAt = occurredAt;
    }

    public static Submission restore(UUID id, UUID projectId, int revision, String commitSha,
                                     SubmissionStatus status, Long buildNumber, String digest,
                                     Instant createdAt, Instant updatedAt) {
        var submission = new Submission(id, projectId, revision, commitSha, createdAt);
        Objects.requireNonNull(status, "Le statut est obligatoire");
        submission.checkTimestamp(updatedAt);
        boolean deployingOrDeployed = status == SubmissionStatus.DEPLOYING
            || status == SubmissionStatus.READY || status == SubmissionStatus.DEPLOY_FAILED;
        if ((status == SubmissionStatus.VERIFYING) != (buildNumber == null)
                || deployingOrDeployed != (digest != null)) {
            throw new IllegalArgumentException("Le build ou le digest est incompatible avec le statut");
        }
        if (status == SubmissionStatus.VERIFYING) {
            if (!createdAt.equals(updatedAt)) {
                throw new IllegalArgumentException("Une soumission en vérification doit conserver sa date initiale");
            }
            return submission;
        }
        // L'instantané conserve uniquement la date de la dernière transition.
        submission.applyBuildResult(new BuildResult(commitSha, buildNumber, status != SubmissionStatus.TO_FIX), updatedAt);
        if (deployingOrDeployed) {
            submission.startDeployment(digest, updatedAt);
            if (status != SubmissionStatus.DEPLOYING) {
                submission.finishDeployment(status == SubmissionStatus.READY, updatedAt);
            }
        }
        return submission;
    }

    public void startDeployment(String artifactDigest, Instant occurredAt) {
        requireStatus(SubmissionStatus.VERIFIED);
        if (artifactDigest == null || artifactDigest.isBlank()) {
            throw new IllegalArgumentException("Le digest de l'artefact est obligatoire");
        }
        checkTimestamp(occurredAt);
        digest = artifactDigest;
        status = SubmissionStatus.DEPLOYING;
        updatedAt = occurredAt;
    }

    public void finishDeployment(boolean succeeded, Instant occurredAt) {
        requireStatus(SubmissionStatus.DEPLOYING);
        checkTimestamp(occurredAt);
        status = succeeded ? SubmissionStatus.READY : SubmissionStatus.DEPLOY_FAILED;
        updatedAt = occurredAt;
    }

    public boolean isEligibleForProductLabel() {
        return status == SubmissionStatus.READY;
    }

    private void requireStatus(SubmissionStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("Opération impossible depuis le statut " + status);
        }
    }

    private void checkTimestamp(Instant occurredAt) {
        Objects.requireNonNull(occurredAt, "La date de l'opération est obligatoire");
        if (occurredAt.isBefore(updatedAt)) {
            throw new IllegalArgumentException("La date de l'opération précède la dernière mise à jour");
        }
    }

    public UUID id() { return id; }
    public UUID projectId() { return projectId; }
    public int revision() { return revision; }
    public String commitSha() { return commitSha; }
    public SubmissionStatus status() { return status; }
    public Long buildNumber() { return buildResult == null ? null : buildResult.buildNumber(); }
    public String digest() { return digest; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
}
