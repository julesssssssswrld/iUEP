package com.iuep;

import com.iuep.cache.ApiCache;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The public lists are answered from Redis until they change or expire. */
@SpringBootTest
@AutoConfigureMockMvc
class ApiCacheTests {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired StringRedisTemplate redis;
    @Autowired ApiCache cache;

    @BeforeEach
    void emptyCache() {
        cache.clear("iuep:posts:");
        cache.clear("iuep:courses:");
    }

    private String body(String url) throws Exception {
        return mvc.perform(get(url).header("X-Forwarded-For", "cache-client"))
                .andExpect(status().isOk()).andExpect(content().contentType("application/json"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void postsAreServedFromRedisUntilCleared() throws Exception {
        db.update("INSERT INTO fb_posts (fb_post_id, department, post_text, post_date) "
                + "VALUES ('cache-1', 'cs', 'Señor 🎓 one', '2026-12-01 08:00:00')");
        String first = body("/api/posts?dept=cs");
        assertThat(first).contains("Señor 🎓 one", "\"post_date\":\"2026-12-01T08:00:00Z\"");

        db.update("UPDATE fb_posts SET post_text = 'Señor 🎓 two' WHERE fb_post_id = 'cache-1'");
        assertThat(body("/api/posts?dept=cs")).isEqualTo(first);

        cache.clear("iuep:posts:");
        assertThat(body("/api/posts?dept=cs")).contains("Señor 🎓 two");
    }

    @Test
    void coursesAreCached() throws Exception {
        body("/api/courses");
        body("/api/courses/bsit");

        assertThat(redis.hasKey("iuep:courses:all")).isTrue();
        assertThat(redis.hasKey("iuep:courses:BSIT")).isTrue();
        assertThat(redis.getExpire("iuep:courses:BSIT")).isBetween(1L, 600L);
    }

    @Test
    void unknownKeysAreNotStored() throws Exception {
        assertThat(body("/api/posts?dept=nope")).isEqualTo("[]");
        mvc.perform(get("/api/courses/NOPE").header("X-Forwarded-For", "cache-client"))
                .andExpect(status().isNotFound());

        assertThat(redis.hasKey("iuep:posts:nope")).isFalse();
        assertThat(redis.hasKey("iuep:courses:NOPE")).isFalse();
    }
}
