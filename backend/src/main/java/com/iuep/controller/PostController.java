package com.iuep.controller;

import com.iuep.cache.ApiCache;
import com.iuep.service.ScraperService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
public class PostController {

    private final ScraperService scraperService;

    private final ApiCache cache;

    public PostController(ScraperService scraperService, ApiCache cache) {
        this.scraperService = scraperService;
        this.cache = cache;
    }

    @GetMapping("/api/posts")
    public ResponseEntity<?> getPosts(@RequestParam(required = false) String dept) {
        String department = dept == null || "all".equals(dept) ? null : dept;
        // Fire-and-forget background scrape check, also when the answer comes from the cache
        scraperService.scrapeIfStale(department);

        // Only real departments get a cache entry, so made-up names cannot fill Redis
        if (department != null && !scraperService.getDepartmentKeys().contains(department)) {
            return ResponseEntity.ok(scraperService.getPosts(department));
        }
        String key = ApiCache.POSTS + (department == null ? "all" : department);
        return ApiCache.response(cache.json(key, () -> scraperService.getPosts(department)));
    }

    @GetMapping("/api/posts/status")
    public ResponseEntity<?> scrapeStatus() {
        return ResponseEntity.ok(Map.of(
            "scraperEnabled", scraperService.isScraperEnabled(),
            "paused", scraperService.isPaused(),
            "running", scraperService.isRunning(),
            "departments", scraperService.getDepartmentKeys(),
            "recentLogs", scraperService.getScrapeStatus()
        ));
    }

    @PostMapping("/api/admin/scrape")
    public ResponseEntity<?> forceScrape(@RequestBody(required = false) Map<String, String> body) {
        String dept = body != null ? body.get("department") : null;
        return ResponseEntity.ok(scraperService.forceScrape(dept));
    }
}
