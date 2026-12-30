package ma.uca.code212.projets.persistence;

import org.flywaydb.core.Flyway;

public final class DatabaseMigration {
    private DatabaseMigration() {}

    public static void main(String[] args) {
        var result = Flyway.configure()
            .dataSource(PostgresDataSource.fromEnvironment())
            .locations("classpath:db/migration")
            .load()
            .migrate();
        System.out.printf("Migrations appliquées : %d%n", result.migrationsExecuted);
    }
}
