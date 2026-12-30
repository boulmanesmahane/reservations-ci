package ma.uca.code212.projets.persistence;

import javax.sql.DataSource;
import org.postgresql.ds.PGSimpleDataSource;

public final class PostgresDataSource {
    private PostgresDataSource() {}

    public static DataSource fromEnvironment() {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(requiredEnvironmentVariable("JDBC_DATABASE_URL"));
        dataSource.setUser(requiredEnvironmentVariable("POSTGRES_USER"));
        dataSource.setPassword(requiredEnvironmentVariable("POSTGRES_PASSWORD"));
        return dataSource;
    }

    private static String requiredEnvironmentVariable(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Variable d'environnement obligatoire : " + name);
        }
        return value;
    }
}
