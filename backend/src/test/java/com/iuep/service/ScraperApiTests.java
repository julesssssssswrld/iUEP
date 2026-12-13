package com.iuep.service;

import com.iuep.cache.ApiCache;
import com.iuep.entity.FbPost;
import com.iuep.repository.FbPostRepository;
import com.iuep.repository.ScrapeLogRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** The scraper against a mock of the Apify API, so no run is ever billed. */
class ScraperApiTests {

    private static final String RUN_URL =
            "http://apify.test/v2/acts/apify~facebook-posts-scraper/run-sync-get-dataset-items";

    private final FbPostRepository posts = mock(FbPostRepository.class);
    private final ApiCache cache = mock(ApiCache.class);
    private final ScraperService scraper = new ScraperService(posts, mock(ScrapeLogRepository.class), cache);
    private final MockRestServiceServer apify = MockRestServiceServer.createServer(
            (RestTemplate) ReflectionTestUtils.getField(scraper, "restTemplate"));

    ScraperApiTests() {
        ReflectionTestUtils.setField(scraper, "apifyToken", "test-token");
        ReflectionTestUtils.setField(scraper, "actorId", "apify~facebook-posts-scraper");
        ReflectionTestUtils.setField(scraper, "baseUrl", "http://apify.test");
    }

    @Test
    void savesThePostsApifyReturns() {
        apify.expect(requestTo(org.hamcrest.Matchers.startsWith(RUN_URL)))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andRespond(withSuccess("""
                        [{"postId":"1","text":"Hello","pageName":"CS","time":1767225600}]
                        """, MediaType.APPLICATION_JSON));

        Map<String, Object> result = scraper.forceScrape("cs");

        apify.verify();
        assertThat(result).containsEntry("success", true).containsEntry("postsScraped", 1);
        ArgumentCaptor<FbPost> saved = ArgumentCaptor.forClass(FbPost.class);
        verify(posts).save(saved.capture());
        verify(cache, atLeastOnce()).clear("iuep:posts:");
        FbPost post = saved.getValue();
        assertThat(post.getFbPostId()).isEqualTo("1");
        assertThat(post.getPostText()).isEqualTo("Hello");
        assertThat(post.getPageName()).isEqualTo("CS");
        assertThat(post.getPostDate()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(post.getDepartment()).isEqualTo("cs");
    }

    @Test
    void anAccountErrorPausesScraping() {
        assertPausesOn(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aRateLimitPausesScraping() {
        assertPausesOn(HttpStatus.TOO_MANY_REQUESTS);
    }

    private void assertPausesOn(HttpStatus answer) {
        apify.expect(requestTo(org.hamcrest.Matchers.startsWith(RUN_URL))).andRespond(withStatus(answer));

        Map<String, Object> result = scraper.forceScrape("cs");

        apify.verify();
        assertThat(result).containsEntry("success", false).containsEntry("paused", true);
        assertThat(scraper.isPaused()).isTrue();
        verify(posts, never()).save(any());
    }
}
