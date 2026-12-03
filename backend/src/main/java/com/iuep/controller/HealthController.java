package com.iuep.controller;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

/**
 * Health check endpoint used by start.bat and Render. It reports OK only once startup
 * (seeding and verification) has finished and the database answers.
 */
@RestController
public class HealthController {

    private final DataSource dataSource;
    private volatile boolean ready;

    public HealthController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void markReady() {
        ready = true;
    }

    @GetMapping("/api/health")
    public ResponseEntity<Map<String, String>> health() {
        if (!ready) return unavailable("starting");
        try (Connection connection = dataSource.getConnection()) {
            if (!connection.isValid(2)) return unavailable("database unavailable");
        } catch (SQLException e) {
            return unavailable("database unavailable");
        }
        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    private static ResponseEntity<Map<String, String>> unavailable(String status) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("status", status));
    }
}
