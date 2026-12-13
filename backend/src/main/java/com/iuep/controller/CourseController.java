package com.iuep.controller;

import com.iuep.cache.ApiCache;
import com.iuep.exception.GlobalExceptionHandler.ApiException;
import com.iuep.repository.CourseRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/courses")
public class CourseController {

    private final CourseRepository courseRepo;

    private final ApiCache cache;

    public CourseController(CourseRepository courseRepo, ApiCache cache) {
        this.courseRepo = courseRepo;
        this.cache = cache;
    }

    @GetMapping
    public ResponseEntity<?> getAll() {
        return ApiCache.response(cache.json(ApiCache.COURSES + "all", courseRepo::findAllByOrderByCollegeAscCourseCodeAsc));
    }

    @GetMapping("/{code}")
    public ResponseEntity<?> getByCode(@PathVariable String code) {
        String courseCode = code.toUpperCase();
        return ApiCache.response(cache.json(ApiCache.COURSES + courseCode, () -> courseRepo.findById(courseCode)
                .orElseThrow(() -> ApiException.notFound("Course not found"))));
    }
}
