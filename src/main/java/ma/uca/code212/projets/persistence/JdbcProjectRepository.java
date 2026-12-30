package ma.uca.code212.projets.persistence;

import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import ma.uca.code212.projets.domain.Project;

public final class JdbcProjectRepository {
    private final DataSource dataSource;

    public JdbcProjectRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource);
    }

    public void save(Project project) {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("INSERT INTO projects (id, name) VALUES (?, ?)")) {
            statement.setObject(1, project.id());
            statement.setString(2, project.name());
            statement.executeUpdate();
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Enregistrement du projet", failure);
        }
    }

    public Optional<Project> findById(UUID id) {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("SELECT id, name FROM projects WHERE id = ?")) {
            statement.setObject(1, id);
            try (var rows = statement.executeQuery()) {
                return rows.next()
                    ? Optional.of(new Project(rows.getObject("id", UUID.class), rows.getString("name")))
                    : Optional.empty();
            }
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Recherche du projet", failure);
        }
    }
}
