package com.iuep.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The site keeps working if Redis stops. */
class ApiCacheFallbackTests {

    @Test
    void redisDownServesFromTheDatabase() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));
        when(redis.keys(anyString())).thenThrow(new RedisConnectionFailureException("down"));
        ApiCache cache = new ApiCache(redis, new ObjectMapper());

        assertThat(cache.json("k", () -> List.of(1))).isEqualTo("[1]");
        cache.clear("k");
    }
}
