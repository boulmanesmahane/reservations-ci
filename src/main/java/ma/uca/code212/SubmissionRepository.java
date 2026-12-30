package ma.uca.code212;

import java.sql.*;
import java.util.Optional;

public final class SubmissionRepository {

    private final String url;
    private final String username;
    private final String password;

    public SubmissionRepository(
            String url,
            String username,
            String password) {

        this.url = url;
        this.username = username;
        this.password = password;
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(
                url, username, password);
    }

    // Créer une nouvelle soumission
    public Submission submit(
            String project,
            String revision,
            String sha) throws SQLException {

        String sql = """
                INSERT INTO submissions
                (project, revision, sha, status)
                VALUES (?, ?, ?, 'VERIFYING')
                RETURNING *
                """;

        try (Connection connection = connect();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, project);
            statement.setString(2, revision);
            statement.setString(3, sha);

            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return mapSubmission(rs);
            }
        }
    }

    // Rechercher une soumission
    public Optional<Submission> find(
            String project,
            String revision) throws SQLException {

        String sql = """
                SELECT * FROM submissions
                WHERE project = ? AND revision = ?
                """;

        try (Connection connection = connect();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, project);
            statement.setString(2, revision);

            try (ResultSet rs = statement.executeQuery()) {

                if (rs.next()) {
                    return Optional.of(mapSubmission(rs));
                }

                return Optional.empty();
            }
        }
    }

    // Enregistrer le résultat du build
    public Submission applyBuildResult(
            String project,
            String revision,
            BuildResult result) throws SQLException {

        String sql = """
                UPDATE submissions
                SET status = ?, build_number = ?
                WHERE project = ?
                  AND revision = ?
                  AND sha = ?
                  AND status = 'VERIFYING'
                RETURNING *
                """;

        SubmissionStatus newStatus = result.passed()
                ? SubmissionStatus.VERIFIED
                : SubmissionStatus.TO_FIX;

        try (Connection connection = connect();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, newStatus.name());
            statement.setLong(2, result.buildNumber());
            statement.setString(3, project);
            statement.setString(4, revision);
            statement.setString(5, result.commit());

            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return mapSubmission(rs);
                }
            }
        }

        Submission current = find(project, revision)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Soumission introuvable"));

        if (!current.sha().equals(result.commit())) {
            throw new IllegalArgumentException(
                    "SHA du build différent de celui de la soumission");
        }

        // Accepter la répétition du même résultat
        if (current.status() == newStatus
                && current.buildNumber() != null
                && current.buildNumber() == result.buildNumber()) {

            return current;
        }

        throw new IllegalStateException(
                "Résultat incompatible avec la soumission");
    }
    public void saveDigest(
            String project,
            String revision,
            String digest) throws SQLException {

        String sql = """
            UPDATE submissions
            SET digest = ?
            WHERE project = ?
              AND revision = ?
              AND status = 'VERIFIED'
            """;

        try (Connection connection = connect();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setString(1, digest);
            statement.setString(2, project);
            statement.setString(3, revision);

            if (statement.executeUpdate() == 0) {
                throw new IllegalStateException(
                        "Soumission introuvable ou non vérifiée");
            }
        }
    }
    // Transformer une ligne SQL en objet Java
    private Submission mapSubmission(ResultSet rs)
            throws SQLException {

        return new Submission(
                rs.getLong("id"),
                rs.getString("project"),
                rs.getString("revision"),
                rs.getString("sha"),
                SubmissionStatus.valueOf(
                        rs.getString("status")),
                rs.getObject("build_number", Long.class),
                rs.getString("digest")
        );
    }
}