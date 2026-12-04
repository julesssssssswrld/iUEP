package com.iuep.service;

import com.iuep.entity.FbPost;
import com.iuep.repository.FbPostRepository;
import com.iuep.repository.ScrapeLogRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Post dates decide whether a scrape is incremental. No server or database needed. */
class ScraperDateTests {

    private final FbPostRepository posts = mock(FbPostRepository.class);
    private final ScraperService scraper = new ScraperService(posts, mock(ScrapeLogRepository.class));

    private void stored(String... dates) {
        List<FbPost> rows = Stream.of(dates).map(date -> {
            FbPost post = new FbPost();
            post.setPostDate(date);
            return post;
        }).toList();
        when(posts.findByDepartmentOrderByPostDateDesc("cs")).thenReturn(rows);
    }

    @Test
    void theNewestStoredPostSetsTheBaseline() {
        stored("2026-06-10T03:40:08.000Z", "2026-12-03T00:00:06.000Z", null, "yesterday");
        assertThat(scraper.latestPostDate("cs")).isEqualTo("2026-12-03T00:00:06Z");
    }

    @Test
    void aDateWithoutAZoneIsReadAsUtc() {
        stored("2026-12-03T00:00:06.000Z", "2026-12-03T01:00:00");
        assertThat(scraper.latestPostDate("cs")).isEqualTo("2026-12-03T01:00:00Z");
    }

    @Test
    void thereIsNoBaselineWithoutAUsableDate() {
        stored("yesterday");
        assertThat(scraper.latestPostDate("cs")).isNull();
    }

    @Test
    void unixTimesAreStoredAsUtcTimestamps() {
        assertThat(scraper.extractPostDate(Map.of("time", 1_767_225_600))).isEqualTo("2026-01-01T00:00:00Z");
        assertThat(scraper.extractPostDate(Map.of("time", "1767225600000"))).isEqualTo("2026-01-01T00:00:00Z");
    }
}
