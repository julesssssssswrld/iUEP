package com.iuep.controller;

import com.iuep.security.AccessGuard;
import com.iuep.service.GradeService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/grades")
public class GradeController {

    private final GradeService gradeService;
    private final AccessGuard accessGuard;

    public GradeController(GradeService gradeService, AccessGuard accessGuard) {
        this.gradeService = gradeService;
        this.accessGuard = accessGuard;
    }

    @GetMapping("/{stuId}")
    public ResponseEntity<?> getGrades(
            @PathVariable String stuId,
            @RequestParam(required = false) Integer yearLevel,
            @RequestParam(required = false) String semester) {
        accessGuard.requireSelfOrStaff(stuId);
        return ResponseEntity.ok(gradeService.getGrades(stuId, yearLevel, semester));
    }
}
