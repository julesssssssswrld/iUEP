package com.iuep;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.ConnectionFactory;
import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;
import java.util.concurrent.TimeoutException;

/**
 * Creates the *_test database before the first test and drops the test databases after the last one,
 * and removes the test queues at both ends so no run sees another's messages.
 * JUnit finds this class through META-INF/services.
 */
public class TestDatabaseLifecycle implements LauncherSessionListener {

    // Both always end in _test, so the application's own database can never be dropped.
    private static final String DATABASE = env("DB_NAME", "iuep") + "_test";
    static final String UPGRADE_DATABASE = env("DB_NAME", "iuep") + "_upgrade_test";

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        recreate(DATABASE);
        deleteTestQueues();
    }

    @Override
    public void launcherSessionClosed(LauncherSession session) {
        execute("DROP DATABASE IF EXISTS `" + DATABASE + "`",
                "DROP DATABASE IF EXISTS `" + UPGRADE_DATABASE + "`");
        deleteTestQueues();
    }

    private static void deleteTestQueues() {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(env("RABBITMQ_HOST", "127.0.0.1"));
        factory.setPort(Integer.parseInt(env("RABBITMQ_PORT", "5672")));
        factory.setUsername(env("RABBITMQ_USER", "iuep"));
        factory.setPassword(env("RABBITMQ_PASSWORD", "iuep-dev"));
        try (com.rabbitmq.client.Connection connection = factory.newConnection();
             Channel channel = connection.createChannel()) {
            channel.queueDelete("test.iuep.email");
            channel.queueDelete("test.iuep.email.dead");
            channel.exchangeDelete("test.iuep.events");
            channel.exchangeDelete("test.iuep.events.dead");
        } catch (IOException | TimeoutException e) {
            throw new IllegalStateException(
                    "Cannot reach RabbitMQ. Start Docker Desktop and run: docker compose up -d", e);
        }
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
