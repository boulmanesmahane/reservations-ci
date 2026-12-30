package ma.uca.code212.projets.persistence;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import ma.uca.code212.projets.domain.BuildResult;
import ma.uca.code212.projets.domain.Project;
import ma.uca.code212.projets.domain.Submission;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static ma.uca.code212.projets.domain.SubmissionStatus.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcSubmissionRepositoryIT {
    private static final String SHA_V1 = "a".repeat(40);
    private static final String SHA_V2 = "b".repeat(40);
    private static final String DIGEST = "sha256:" + "c".repeat(64);
    private static final long BUILD = 3_000_000_001L;
    private static final Instant CREATED_AT = Instant.parse("2026-12-30T08:00:00.123456Z");
    private static final Instant BUILT_AT = CREATED_AT.plusSeconds(1);
    private static final Instant DEPLOYING_AT = BUILT_AT.plusSeconds(1);
    private static final Instant READY_AT = DEPLOYING_AT.plusSeconds(1);

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    private static PGSimpleDataSource dataSource;
    private JdbcSubmissionRepository repository;
    private Project project;

    @BeforeAll
    static void migrateDatabase() {
        dataSource = new PGSimpleDataSource();
        dataSource.setURL(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
    }

    @BeforeEach
    void createProject() {
        project = new Project(UUID.randomUUID(), "Projet d’intégration JDBC");
        new JdbcProjectRepository(dataSource).save(project);
        repository = new JdbcSubmissionRepository(dataSource);
    }

    @Test
    void appliesFlywayV1OnPostgres16() throws SQLException {
        try (var connection = dataSource.getConnection();
             var query = connection.prepareStatement("""
                 SELECT script, success FROM flyway_schema_history WHERE version = ?
                 """)) {
            assertEquals(16, connection.getMetaData().getDatabaseMajorVersion());
            query.setString(1, "1");
            try (var rows = query.executeQuery()) {
                assertTrue(rows.next());
                assertEquals("V1__create_projects_and_submissions.sql", rows.getString("script"));
                assertTrue(rows.getBoolean("success"));
                assertFalse(rows.next());
            }
        }
        assertEquals(project, new JdbcProjectRepository(dataSource).findById(project.id()).orElseThrow());
        assertTrue(repository.findByProjectId(project.id()).isEmpty());
    }

    @Test
    void persistsAndReadsShaStatusBigintBuildAndDigest() {
        var submission = new Submission(UUID.randomUUID(), project.id(), 1, SHA_V1, CREATED_AT);
        submission.applyBuildResult(new BuildResult(SHA_V1, BUILD, true), BUILT_AT);
        submission.startDeployment(DIGEST, DEPLOYING_AT);
        repository.save(submission);

        var stored = reload(submission);
        assertEquals(project.id(), stored.projectId());
        assertEquals(SHA_V1, stored.commitSha());
        assertEquals(DEPLOYING, stored.status());
        assertEquals(BUILD, stored.buildNumber());
        assertEquals(DIGEST, stored.digest());
        assertEquals(CREATED_AT, stored.createdAt());
        assertEquals(DEPLOYING_AT, stored.updatedAt());
    }

    @Test
    void retainsV1AndV2IndependentlyInRevisionOrder() {
        var v2 = verifyingSubmission(2, SHA_V2);
        var v1 = verifyingSubmission(1, SHA_V1);
        acceptBuild(v1, false);
        acceptBuild(v2, true);

        var storedV1 = repository.findByProjectIdAndRevision(project.id(), 1).orElseThrow();
        var revisions = repository.findByProjectId(project.id());
        assertEquals(v1.id(), storedV1.id());
        assertEquals(SHA_V1, storedV1.commitSha());
        assertEquals(TO_FIX, storedV1.status());
        assertEquals(List.of(v1.id(), v2.id()), revisions.stream().map(Submission::id).toList());
        assertEquals(VERIFIED, revisions.get(1).status());
        assertEquals(SHA_V2, revisions.get(1).commitSha());
    }

    @Test
    void rejectsDuplicateRevisionWithoutReplacingOriginal() {
        var original = verifyingSubmission(1, SHA_V1);
        var duplicate = new Submission(UUID.randomUUID(), project.id(), 1, SHA_V2, CREATED_AT);

        var failure = assertThrows(JdbcPersistenceException.class, () -> repository.save(duplicate));

        assertEquals("23505", failure.sqlState());
        assertTrue(repository.findById(duplicate.id()).isEmpty());
        assertEquals(original.id(), repository.findByProjectIdAndRevision(project.id(), 1).orElseThrow().id());
    }

    @Test
    void rejectsBuildForAnotherShaWithoutChangingStoredState() {
        var submission = reload(verifyingSubmission(1, SHA_V1));

        assertThrows(IllegalArgumentException.class,
            () -> submission.applyBuildResult(new BuildResult(SHA_V2, BUILD, true), BUILT_AT));
        repository.save(submission);

        var stored = reload(submission);
        assertEquals(VERIFYING, stored.status());
        assertEquals(SHA_V1, stored.commitSha());
        assertEquals(CREATED_AT, stored.updatedAt());
        assertNull(stored.buildNumber());
        assertNull(stored.digest());
    }

    @Test
    void repeatedBuildPreservesUpdatedAtEvenFromAStaleSnapshot() {
        var submission = verifyingSubmission(1, SHA_V1);
        var stale = reload(submission);
        var result = new BuildResult(SHA_V1, BUILD, true);
        acceptBuild(submission, true);

        stale.applyBuildResult(result, BUILT_AT.plusSeconds(5));
        repository.save(stale);
        var replay = reload(submission);
        replay.applyBuildResult(result, BUILT_AT.plusSeconds(10));
        repository.save(replay);

        var stored = reload(submission);
        assertEquals(VERIFIED, stored.status());
        assertEquals(BUILD, stored.buildNumber());
        assertEquals(BUILT_AT, stored.updatedAt());
        assertEquals(1, repository.findByProjectId(project.id()).size());
    }

    @Test
    void findsAllRevisionsForShaOnlyWithinRequestedProject() {
        var first = verifyingSubmission(1, SHA_V1);
        verifyingSubmission(2, SHA_V2);
        var third = verifyingSubmission(3, SHA_V1);
        var other = new Project(UUID.randomUUID(), "Autre projet");
        new JdbcProjectRepository(dataSource).save(other);
        repository.save(new Submission(UUID.randomUUID(), other.id(), 1, SHA_V1, CREATED_AT));

        assertEquals(List.of(first.id(), third.id()),
            repository.findByProjectIdAndSha(project.id(), SHA_V1.toUpperCase()).stream()
                .map(Submission::id).toList());
        assertTrue(repository.findByProjectIdAndSha(other.id(), SHA_V2).isEmpty());
    }

    @Test
    void reloadsFailedDeploymentAndDigestFromNewRepository() {
        var v3 = verifyingSubmission(3, "d".repeat(40));
        acceptBuild(v3, true);
        v3.startDeployment(DIGEST, DEPLOYING_AT);
        repository.save(v3);
        v3.finishDeployment(false, READY_AT);
        repository.save(v3);

        var fresh = new JdbcSubmissionRepository(dataSource);
        var stored = fresh.findById(v3.id()).orElseThrow();
        assertEquals(DEPLOY_FAILED, stored.status());
        assertEquals(DIGEST, stored.digest());
        assertEquals(BUILD, stored.buildNumber());
        assertFalse(stored.isEligibleForProductLabel());
    }

    @Test
    void rejectsContradictoryResultFromAStaleSnapshot() {
        var submission = verifyingSubmission(1, SHA_V1);
        var stale = reload(submission);
        acceptBuild(submission, true);
        stale.applyBuildResult(new BuildResult(SHA_V1, BUILD, false), BUILT_AT.plusSeconds(1));

        assertThrows(IllegalStateException.class, () -> repository.save(stale));

        var stored = reload(submission);
        assertEquals(VERIFIED, stored.status());
        assertEquals(BUILD, stored.buildNumber());
        assertEquals(BUILT_AT, stored.updatedAt());
    }

    @Test
    void retainsDigestWhenDeploymentFinishes() {
        var submission = verifyingSubmission(1, SHA_V1);
        acceptBuild(submission, true);
        submission.startDeployment(DIGEST, DEPLOYING_AT);
        repository.save(submission);

        var deploying = reload(submission);
        deploying.finishDeployment(true, READY_AT);
        repository.save(deploying);

        var stored = reload(submission);
        assertEquals(READY, stored.status());
        assertEquals(DIGEST, stored.digest());
        assertEquals(BUILD, stored.buildNumber());
        assertEquals(READY_AT, stored.updatedAt());
        assertTrue(stored.isEligibleForProductLabel());
    }

    @Test
    void concurrentContradictoryWritesKeepExactlyOneResult() throws Exception {
        var submission = verifyingSubmission(1, SHA_V1);
        var passed = reload(submission);
        var failed = reload(submission);
        passed.applyBuildResult(new BuildResult(SHA_V1, BUILD, true), BUILT_AT);
        failed.applyBuildResult(new BuildResult(SHA_V1, BUILD + 1, false), BUILT_AT.plusSeconds(1));

        var start = new CyclicBarrier(2);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var passingWrite = workers.submit(() -> saveConcurrently(passed, start));
            var failingWrite = workers.submit(() -> saveConcurrently(failed, start));
            boolean passingWriteWon = passingWrite.get(15, TimeUnit.SECONDS);
            boolean failingWriteWon = failingWrite.get(15, TimeUnit.SECONDS);
            assertNotEquals(passingWriteWon, failingWriteWon);

            var winner = passingWriteWon ? passed : failed;
            var stored = reload(submission);
            assertEquals(winner.status(), stored.status());
            assertEquals(winner.buildNumber(), stored.buildNumber());
            assertEquals(winner.updatedAt(), stored.updatedAt());
        } finally {
            workers.shutdownNow();
        }
    }

    private boolean saveConcurrently(Submission submission, CyclicBarrier start) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        try {
            repository.save(submission);
            return true;
        } catch (IllegalStateException conflict) {
            return false;
        }
    }

    private Submission verifyingSubmission(int revision, String sha) {
        var submission = new Submission(UUID.randomUUID(), project.id(), revision, sha, CREATED_AT);
        repository.save(submission);
        return submission;
    }

    private void acceptBuild(Submission submission, boolean passed) {
        submission.applyBuildResult(new BuildResult(submission.commitSha(), BUILD, passed), BUILT_AT);
        repository.save(submission);
    }

    private Submission reload(Submission submission) {
        return repository.findById(submission.id()).orElseThrow();
    }
}
