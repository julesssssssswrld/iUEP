package com.iuep.controller;

import com.iuep.security.AccessGuard;
import com.iuep.service.IdApplicationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/id-application")
public class IdApplicationController {

    private final IdApplicationService service;
    private final AccessGuard accessGuard;

    public IdApplicationController(IdApplicationService service, AccessGuard accessGuard) {
        this.service = service;
        this.accessGuard = accessGuard;
    }

    @GetMapping("/{stuId}")
    public ResponseEntity<?> getLatest(@PathVariable String stuId) {
        accessGuard.requireSelfOrStaff(stuId);
        var result = service.getLatest(stuId);
        // Return null as JSON null (not empty body) so frontend res.json() works
        return ResponseEntity.ok(result != null ? result : "null");
    }

    @GetMapping("/{stuId}/digital-id")
    public ResponseEntity<?> getDigitalId(@PathVariable String stuId) {
        accessGuard.requireSelfOrStaff(stuId);
        var result = service.getDigitalId(stuId);
        return ResponseEntity.ok(result != null ? result : "null");
    }

    @PostMapping
    public ResponseEntity<?> submit(@RequestBody Map<String, String> body) {
        accessGuard.requireSelf(body.get("studentId"));
        var result = service.submit(
                body.get("studentId"),
                body.get("photoBase64"),
                body.get("corBase64"),
                body.get("libraryId"));
        return ResponseEntity.status(201).body(result);
    }

    /** Report ID as lost/damaged — marks current application and allows re-application */
    @PostMapping("/{stuId}/report-lost")
    public ResponseEntity<?> reportLost(@PathVariable String stuId, @RequestBody Map<String, String> body) {
        accessGuard.requireSelfOrStaff(stuId);
        return ResponseEntity.ok(service.reportLost(stuId, body.get("reason")));
    }
}
