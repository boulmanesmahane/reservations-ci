package ma.uca.code212.projets.persistence;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import ma.uca.code212.projets.domain.BuildResult;
import ma.uca.code212.projets.domain.Submission;
import ma.uca.code212.projets.domain.SubmissionRepository;
import ma.uca.code212.projets.domain.SubmissionStatus;

public final class JdbcSubmissionRepository implements SubmissionRepository {
    private static final String SELECT = """
        SELECT id, project_id, revision, commit_sha, status, build_number, digest, created_at, updated_at
        FROM submissions
        """;
    private static final String INSERT = """
        INSERT INTO submissions (id, project_id, revision, commit_sha, created_at,
                                 status, build_number, digest, updated_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT (id) DO NOTHING
        """;
    private static final String UPDATE = """
        UPDATE submissions SET status = ?, build_number = ?, digest = ?, updated_at = ? WHERE id = ?
        """;

    private final DataSource dataSource;

    public JdbcSubmissionRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource);
    }

    @Override
    public void save(Submission submission) {
        Objects.requireNonNull(submission);
        try (var connection = dataSource.getConnection()) {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);
            try {
                if (!insert(connection, submission)) {
                    updateExisting(connection, submission);
                }
                connection.commit();
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Enregistrement de la soumission " + submission.id(), failure);
        }
    }

    private boolean insert(Connection connection, Submission submission) throws SQLException {
        try (var statement = connection.prepareStatement(INSERT)) {
            statement.setObject(1, submission.id());
            statement.setObject(2, submission.projectId());
            statement.setInt(3, submission.revision());
            statement.setString(4, submission.commitSha());
            statement.setObject(5, databaseTime(submission.createdAt()));
            bindState(statement, 6, submission);
            return statement.executeUpdate() == 1;
        }
    }

    private void updateExisting(Connection connection, Submission requested) throws SQLException {
        try (var statement = connection.prepareStatement(SELECT + "WHERE id = ? FOR UPDATE")) {
            statement.setObject(1, requested.id());
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalStateException("La soumission a disparu pendant l'enregistrement");
                }
                var current = readSubmission(rows);
                checkIdentity(current, requested);
                if (sameState(current, requested)) {
                    return;
                }
                applyTransition(current, requested);
            }
        }

        try (var statement = connection.prepareStatement(UPDATE)) {
            bindState(statement, 1, requested);
            statement.setObject(5, requested.id());
            if (statement.executeUpdate() != 1) {
                throw new IllegalStateException("La soumission verrouillée n'a pas été mise à jour");
            }
        }
    }

    private static void checkIdentity(Submission current, Submission requested) {
        if (!current.projectId().equals(requested.projectId()) || current.revision() != requested.revision()
                || !current.commitSha().equals(requested.commitSha())
                || !current.createdAt().equals(databaseTime(requested.createdAt()).toInstant())) {
            throw new IllegalArgumentException("Les champs immuables de la soumission ont changé");
        }
    }

    private static void applyTransition(Submission current, Submission requested) {
        Instant time = databaseTime(requested.updatedAt()).toInstant();
        switch (requested.status()) {
            case TO_FIX, VERIFIED -> current.applyBuildResult(
                new BuildResult(current.commitSha(), requested.buildNumber(), requested.status() == SubmissionStatus.VERIFIED), time);
            case DEPLOYING -> current.startDeployment(requested.digest(), time);
            case READY, DEPLOY_FAILED -> current.finishDeployment(requested.status() == SubmissionStatus.READY, time);
            case VERIFYING -> throw new IllegalStateException("La soumission ne peut pas revenir en vérification");
        }
        if (!sameState(current, requested) || !current.updatedAt().equals(time)) {
            throw new IllegalStateException("La mise à jour modifie un build ou un digest déjà enregistré");
        }
    }

    private static boolean sameState(Submission first, Submission second) {
        return first.status() == second.status()
            && Objects.equals(first.buildNumber(), second.buildNumber())
            && Objects.equals(first.digest(), second.digest());
    }

    @Override
    public Optional<Submission> findById(UUID id) {
        return find(SELECT + "WHERE id = ?", id, null).stream().findFirst();
    }

    @Override
    public Optional<Submission> findByProjectIdAndRevision(UUID projectId, int revision) {
        return find(SELECT + "WHERE project_id = ? AND revision = ?", projectId, revision).stream().findFirst();
    }

    @Override
    public List<Submission> findByProjectId(UUID projectId) {
        return find(SELECT + "WHERE project_id = ? ORDER BY revision", projectId, null);
    }

    @Override
    public List<Submission> findByProjectIdAndSha(UUID projectId, String sha) {
        return find(SELECT + "WHERE project_id = ? AND commit_sha = ? ORDER BY revision",
            projectId, BuildResult.normalizeCommitSha(sha));
    }

    private List<Submission> find(String sql, UUID id, Object filter) {
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id);
            if (filter != null) {
                statement.setObject(2, filter);
            }
            try (var rows = statement.executeQuery()) {
                var submissions = new ArrayList<Submission>();
                while (rows.next()) {
                    submissions.add(readSubmission(rows));
                }
                return List.copyOf(submissions);
            }
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Recherche des soumissions", failure);
        }
    }

    private static Submission readSubmission(ResultSet row) throws SQLException {
        return Submission.restore(row.getObject("id", UUID.class), row.getObject("project_id", UUID.class),
            row.getInt("revision"), row.getString("commit_sha"), SubmissionStatus.valueOf(row.getString("status")),
            row.getObject("build_number", Long.class), row.getString("digest"),
            row.getObject("created_at", OffsetDateTime.class).toInstant(),
            row.getObject("updated_at", OffsetDateTime.class).toInstant());
    }

    private static void bindState(java.sql.PreparedStatement statement, int start, Submission submission) throws SQLException {
        statement.setString(start, submission.status().name());
        statement.setObject(start + 1, submission.buildNumber(), Types.BIGINT);
        statement.setString(start + 2, submission.digest());
        statement.setObject(start + 3, databaseTime(submission.updatedAt()));
    }

    private static OffsetDateTime databaseTime(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
    }
}
