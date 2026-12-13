package com.iuep.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Keeps the JSON of frequently read public lists in Redis. Redis is only a shortcut: if it is
 * unreachable, the data is read from its source and the request still succeeds.
 */
@Component
public class ApiCache {

    public static final String POSTS = "iuep:posts:";
    public static final String COURSES = "iuep:courses:";

    private static final Duration TTL = Duration.ofMinutes(10);
    private static final Logger log = LoggerFactory.getLogger(ApiCache.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;

    public ApiCache(StringRedisTemplate redis, ObjectMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
    }

    /** The cached JSON for {@code key}, or the JSON of what {@code load} returns, which is then cached. */
    public String json(String key, Supplier<?> load) {
        try {
            String cached = redis.opsForValue().get(key);
            if (cached != null) return cached;
        } catch (DataAccessException e) {
            log.warn("[Cache] Redis is unavailable, reading from the database: {}", e.getMessage());
            return write(load.get());
        }

        String fresh = write(load.get());
        try {
            redis.opsForValue().set(key, fresh, TTL);
        } catch (DataAccessException e) {
            log.warn("[Cache] Could not store {}: {}", key, e.getMessage());
        }
        return fresh;
    }

    /** Removes every entry whose key starts with {@code prefix}. */
    public void clear(String prefix) {
        try {
            Set<String> keys = redis.keys(prefix + "*");
            if (keys != null && !keys.isEmpty()) redis.delete(keys);
        } catch (DataAccessException e) {
            log.warn("[Cache] Could not clear {}: {}", prefix, e.getMessage());
        }
    }

    /** Entries from before a restart may no longer match the database. */
    @EventListener(ApplicationReadyEvent.class)
    public void clearAll() {
        clear(POSTS);
        clear(COURSES);
    }

    public static ResponseEntity<byte[]> response(String json) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(json.getBytes(StandardCharsets.UTF_8));
    }

    private String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }
}
