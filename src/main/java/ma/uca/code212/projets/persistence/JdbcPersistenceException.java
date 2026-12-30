package ma.uca.code212.projets.persistence;

import java.sql.SQLException;

public final class JdbcPersistenceException extends RuntimeException {
    public JdbcPersistenceException(String operation, SQLException cause) {
        super(operation + " (SQLSTATE " + cause.getSQLState() + ")", cause);
    }

    public String sqlState() {
        return ((SQLException) getCause()).getSQLState();
    }
}
