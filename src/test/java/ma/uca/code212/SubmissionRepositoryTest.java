package ma.uca.code212;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class SubmissionRepositoryTest {

    @Container
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("code212")
                    .withUsername("test")
                    .withPassword("test")
                    .withStartupTimeout(Duration.ofMinutes(5));
    private SubmissionRepository repository;

    @BeforeEach
    void setUp() throws SQLException {

        DatabaseMigration.migrate(
                postgres.getJdbcUrl(),
                postgres.getUsername(),
                postgres.getPassword()
        );

        repository = new SubmissionRepository(
                postgres.getJdbcUrl(),
                postgres.getUsername(),
                postgres.getPassword()
        );

        // Nettoyer les données avant chaque test
        try (var connection = DriverManager.getConnection(
                postgres.getJdbcUrl(),
                postgres.getUsername(),
                postgres.getPassword());
             var statement = connection.createStatement()) {

            statement.executeUpdate(
                    "TRUNCATE TABLE submissions RESTART IDENTITY");
        }
    }

    @Test
    void soumissionEstPersistee() throws SQLException {

        var submission = repository.submit(
                "reservations-ci", "V1", "abc123");

        var saved = repository.find(
                "reservations-ci", "V1").orElseThrow();

        assertEquals(submission, saved);
        assertEquals("abc123", saved.sha());
        assertEquals(SubmissionStatus.VERIFYING, saved.status());
        assertNull(saved.buildNumber());
    }

    @Test
    void versionsV1EtV2RestentSeparees() throws SQLException {

        repository.submit(
                "reservations-ci", "V1", "abc123");

        repository.submit(
                "reservations-ci", "V2", "def456");

        repository.applyBuildResult(
                "reservations-ci", "V1",
                new BuildResult("abc123", 10, false));

        repository.applyBuildResult(
                "reservations-ci", "V2",
                new BuildResult("def456", 11, true));

        var v1 = repository.find(
                "reservations-ci", "V1").orElseThrow();

        var v2 = repository.find(
                "reservations-ci", "V2").orElseThrow();

        assertNotEquals(v1.id(), v2.id());

        assertEquals(SubmissionStatus.TO_FIX, v1.status());
        assertEquals(SubmissionStatus.VERIFIED, v2.status());

        assertEquals(10L, v1.buildNumber().longValue());
        assertEquals(11L, v2.buildNumber().longValue());

        assertEquals("abc123", v1.sha());
        assertEquals("def456", v2.sha());
    }

    @Test
    void refuseUnShaDifferent() throws SQLException {

        repository.submit(
                "reservations-ci", "V1", "abc123");

        assertThrows(IllegalArgumentException.class, () ->
                repository.applyBuildResult(
                        "reservations-ci", "V1",
                        new BuildResult("xyz789", 10, true)));

        var saved = repository.find(
                "reservations-ci", "V1").orElseThrow();

        assertEquals(SubmissionStatus.VERIFYING, saved.status());
        assertNull(saved.buildNumber());
    }

    @Test
    void repetitionDuMemeResultatEstIdempotente()
            throws SQLException {

        repository.submit(
                "reservations-ci", "V1", "abc123");

        var result = new BuildResult("abc123", 10, true);

        var first = repository.applyBuildResult(
                "reservations-ci", "V1", result);

        var second = repository.applyBuildResult(
                "reservations-ci", "V1", result);

        assertEquals(first, second);
        assertEquals(SubmissionStatus.VERIFIED, second.status());
    }

    @Test
    void refuseUneRevisionDupliquee() throws SQLException {

        repository.submit(
                "reservations-ci", "V1", "abc123");

        var exception = assertThrows(SQLException.class, () ->
                repository.submit(
                        "reservations-ci", "V1", "def456"));

        assertEquals("23505", exception.getSQLState());
    }

    @Test
    void digestEstPersiste() throws SQLException {

        repository.submit(
                "reservations-ci", "V2", "def456");

        repository.applyBuildResult(
                "reservations-ci", "V2",
                new BuildResult("def456", 11, true));

        String digest = "sha256:" + "a".repeat(64);

        repository.saveDigest(
                "reservations-ci", "V2", digest);

        var saved = repository.find(
                "reservations-ci", "V2").orElseThrow();

        assertEquals(digest, saved.digest());
    }
}