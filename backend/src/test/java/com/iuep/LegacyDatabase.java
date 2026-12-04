package com.iuep;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/** A database as left behind by a version of the application that had no migrations. */
final class LegacyDatabase {

    static final String NAME = TestDatabaseLifecycle.UPGRADE_DATABASE;

    private LegacyDatabase() {
    }

    static String url() {
        return TestDatabaseLifecycle.serverUrl() + NAME;
    }

    /** Recreates the database with the old schema and the rows from the given script. */
    static JdbcTemplate create(String dataScript) {
        TestDatabaseLifecycle.recreate(NAME);
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url(),
                TestDatabaseLifecycle.env("DB_USER", "iuep"), TestDatabaseLifecycle.env("DB_PASSWORD", ""));
        new ResourceDatabasePopulator(new ClassPathResource("legacy/schema.sql"), new ClassPathResource(dataScript))
                .execute(dataSource);
        return new JdbcTemplate(dataSource);
    }
}
