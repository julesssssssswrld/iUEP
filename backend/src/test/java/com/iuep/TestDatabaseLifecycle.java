package com.iuep;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * Creates the *_test database before the first test and drops the test databases after the last one.
 * JUnit finds this class through META-INF/services.
 */
public class TestDatabaseLifecycle implements LauncherSessionListener {

    // Both always end in _test, so the application's own database can never be dropped.
    private static final String DATABASE = env("DB_NAME", "iuep") + "_test";
    static final String UPGRADE_DATABASE = env("DB_NAME", "iuep") + "_upgrade_test";

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        recreate(DATABASE);
    }

    @Override
    public void launcherSessionClosed(LauncherSession session) {
        execute("DROP DATABASE IF EXISTS `" + DATABASE + "`",
                "DROP DATABASE IF EXISTS `" + UPGRADE_DATABASE + "`");
    }

    /** Dropping first clears anything left by a run that was killed. */
    static void recreate(String database) {
        execute("DROP DATABASE IF EXISTS `" + database + "`",
                "CREATE DATABASE `" + database + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_bin");
    }

    static String serverUrl() {
        return "jdbc:mariadb://" + env("DB_HOST", "127.0.0.1") + ":" + env("DB_PORT", "3306") + "/";
    }

    private static void execute(String... statements) {
        try (Connection connection = DriverManager.getConnection(serverUrl(), env("DB_USER", "iuep"), env("DB_PASSWORD", ""));
             Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot prepare the test databases " + DATABASE + " and " + UPGRADE_DATABASE
                    + ". Is the database server running and set up (scripts/db.ps1 setup)?", e);
        }
    }

    static String env(String name, String fallback) {
        return Objects.requireNonNullElse(System.getenv(name), fallback);
    }
}
