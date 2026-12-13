package com.iuep.controller;

import com.iuep.exception.GlobalExceptionHandler.ApiException;
import com.iuep.security.AccessGuard;
import com.iuep.service.FacultyAccountService;
import com.iuep.service.FacultyService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Faculty (professor) dashboard API. Restricted to ROLE_FACULTY in SecurityConfig. */
@RestController
@RequestMapping("/api/faculty")
public class FacultyController {

    private final FacultyService facultyService;
    private final FacultyAccountService accountService;
    private final AccessGuard accessGuard;

    public FacultyController(FacultyService facultyService, FacultyAccountService accountService,
                             AccessGuard accessGuard) {
        this.facultyService = facultyService;
        this.accountService = accountService;
        this.accessGuard = accessGuard;
    }

    // ── Own account ──

    @GetMapping("/me")
    public ResponseEntity<?> me() {
        return ResponseEntity.ok(accountService.getFaculty(accessGuard.currentFacultyId()));
    }

    @PatchMapping("/me/password")
    public ResponseEntity<?> changePassword(@RequestBody Map<String, String> body) {
        return ResponseEntity.ok(accountService.changeOwnPassword(
                accessGuard.currentFacultyId(), body.get("currentPassword"), body.get("newPassword")));
    }

    // ── Students ──

    @GetMapping("/students")
    public ResponseEntity<?> listStudents(@RequestParam(required = false) String course,
                                          @RequestParam(required = false) String year,
                                          @RequestParam(required = false) String section) {
        return ResponseEntity.ok(facultyService.listStudents(course, year, section));
    }

    @GetMapping("/students/{stuId}")
    public ResponseEntity<?> getStudent(@PathVariable String stuId) {
        return ResponseEntity.ok(facultyService.getStudent(stuId));
    }

    @PostMapping("/students")
    public ResponseEntity<?> createStudent(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(201).body(facultyService.createStudent(body));
    }

    @PutMapping("/students/{stuId}")
    public ResponseEntity<?> updateStudent(@PathVariable String stuId, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(facultyService.updateStudent(stuId, body));
    }

    @DeleteMapping("/students/{stuId}")
    public ResponseEntity<?> deleteStudent(@PathVariable String stuId) {
        return ResponseEntity.ok(facultyService.deleteStudent(stuId));
    }

    @PostMapping("/students/import")
    public ResponseEntity<?> importStudents(@RequestBody Map<String, Object> body) {
        Object rows = body.get("rows");
        if (!(rows instanceof List<?> list)) {
            throw ApiException.badRequest("Expected a \"rows\" array.");
        }
        List<Map<String, Object>> typed = new java.util.ArrayList<>();
        for (Object r : list) {
            if (r instanceof Map<?, ?> m) {
                Map<String, Object> row = new java.util.HashMap<>();
                m.forEach((k, v) -> row.put(String.valueOf(k), v));
                typed.add(row);
            } else {
                typed.add(null);
            }
        }
        return ResponseEntity.ok(facultyService.importStudents(typed));
    }

    // ── Grades ──

    @GetMapping("/students/{stuId}/grades")
    public ResponseEntity<?> listGrades(@PathVariable String stuId) {
        return ResponseEntity.ok(facultyService.listGrades(stuId));
    }

    @PostMapping("/students/{stuId}/grades")
    public ResponseEntity<?> addGrade(@PathVariable String stuId, @RequestBody Map<String, Object> body) {
        return ResponseEntity.status(201).body(facultyService.addGrade(stuId, body));
    }

    @GetMapping("/students/{stuId}/curriculum")
    public ResponseEntity<?> curriculum(@PathVariable String stuId, @RequestParam int yearLevel,
                                        @RequestParam String semester) {
        return ResponseEntity.ok(facultyService.listCurriculum(stuId, yearLevel, semester));
    }

    @PutMapping("/students/{stuId}/grades/term")
    public ResponseEntity<?> saveTermGrades(@PathVariable String stuId, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(facultyService.saveTermGrades(stuId, body));
    }

    @PutMapping("/grades/{id}")
    public ResponseEntity<?> updateGrade(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(facultyService.updateGrade(id, body));
    }

    @DeleteMapping("/grades/{id}")
    public ResponseEntity<?> deleteGrade(@PathVariable Long id) {
        return ResponseEntity.ok(facultyService.deleteGrade(id));
    }

    @GetMapping("/subjects")
    public ResponseEntity<?> subjects() {
        return ResponseEntity.ok(facultyService.listSubjects());
    }
}
