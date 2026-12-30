package ma.uca.code212;

import org.flywaydb.core.Flyway;

public final class DatabaseMigration {

    public static void migrate(
            String url,
            String username,
            String password) {

        Flyway.configure()
                .dataSource(url, username, password)
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }
}