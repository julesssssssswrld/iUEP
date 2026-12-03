package com.iuep;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * Creates the *_test database before the first test and drops it after the last one.
 * JUnit finds this class through META-INF/services.
 */
public class TestDatabaseLifecycle implements LauncherSessionListener {

    // Always ends in _test, so the application's own database can never be dropped.
    private static final String DATABASE = env("DB_NAME", "iuep") + "_test";

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        // Dropping first clears anything left by a run that was killed.
        execute("DROP DATABASE IF EXISTS `" + DATABASE + "`",
                "CREATE DATABASE `" + DATABASE + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_bin");
    }

    @Override
    public void launcherSessionClosed(LauncherSession session) {
        execute("DROP DATABASE IF EXISTS `" + DATABASE + "`");
    }

    private static void execute(String... statements) {
        String server = "jdbc:mariadb://" + env("DB_HOST", "127.0.0.1") + ":" + env("DB_PORT", "3306") + "/";
        try (Connection connection = DriverManager.getConnection(server, env("DB_USER", "iuep"), env("DB_PASSWORD", ""));
             Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot prepare the test database " + DATABASE
                    + ". Is the database server running and set up (scripts/db.ps1 setup)?", e);
        }
    }

    private static String env(String name, String fallback) {
        return Objects.requireNonNullElse(System.getenv(name), fallback);
    }
}
