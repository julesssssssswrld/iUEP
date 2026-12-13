package com.iuep.service;

import com.iuep.cache.ApiCache;
import com.iuep.entity.FbPost;
import com.iuep.repository.FbPostRepository;
import com.iuep.repository.ScrapeLogRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Post dates decide whether a scrape is incremental. No server or database needed. */
class ScraperDateTests {

    private final FbPostRepository posts = mock(FbPostRepository.class);
    private final ScraperService scraper = new ScraperService(posts, mock(ScrapeLogRepository.class),
            mock(ApiCache.class));

    private void stored(String... dates) {
        List<FbPost> rows = Stream.of(dates).map(date -> {
            FbPost post = new FbPost();
            post.setPostDate(date == null ? null : Instant.parse(date));
            return post;
        }).toList();
        when(posts.findByDepartmentOrderByPostDateDesc("cs")).thenReturn(rows);
    }

    @Test
    void theNewestStoredPostSetsTheBaseline() {
        stored("2026-06-10T03:40:08.000Z", "2026-12-03T00:00:06.000Z", null);
        assertThat(scraper.latestPostDate("cs")).isEqualTo("2026-12-03T00:00:06Z");
    }

    @Test
    void anIsoDateIsReadAsUtcWithOrWithoutAZone() {
        Instant oneAm = Instant.parse("2026-12-03T01:00:00Z");
        assertThat(scraper.extractPostDate(Map.of("date", "2026-12-03T01:00:00.000Z"))).isEqualTo(oneAm);
        assertThat(scraper.extractPostDate(Map.of("date", "2026-12-03T01:00:00"))).isEqualTo(oneAm);
        assertThat(scraper.extractPostDate(Map.of("date", "2026-12-03T09:00:00+08:00"))).isEqualTo(oneAm);
    }

    @Test
    void anUnreadableDateIsLeftOut() {
        assertThat(scraper.extractPostDate(Map.of("date", "yesterday"))).isNull();
    }

    @Test
    void thereIsNoBaselineWithoutAUsableDate() {
        stored((String) null);
        assertThat(scraper.latestPostDate("cs")).isNull();
    }

    @Test
    void unixTimesAreStoredAsUtcTimestamps() {
        Instant newYear = Instant.parse("2026-01-01T00:00:00Z");
        assertThat(scraper.extractPostDate(Map.of("time", 1_767_225_600))).isEqualTo(newYear);
        assertThat(scraper.extractPostDate(Map.of("time", "1767225600000"))).isEqualTo(newYear);
    }
}
