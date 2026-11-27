package com.iuep.service;

import com.iuep.entity.AuditLog;
import com.iuep.repository.AuditLogRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/** Writes audit trail rows, attributing them to the currently authenticated principal. */
@Service
public class AuditService {

    private static final int MAX_DETAILS = 2000;

    private final AuditLogRepository repo;

    public AuditService(AuditLogRepository repo) {
        this.repo = repo;
    }

    public void record(String action, String target, String details) {
        AuditLog log = new AuditLog();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null) {
            log.setActor(auth.getName());
            log.setRole(auth.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .filter(a -> a.startsWith("ROLE_"))
                    .map(a -> a.substring(5))
                    .findFirst().orElse("UNKNOWN"));
        } else {
            log.setActor("system");
            log.setRole("SYSTEM");
        }
        log.setAction(action);
        log.setTarget(target);
        if (details != null && details.length() > MAX_DETAILS) {
            details = details.substring(0, MAX_DETAILS);
        }
        log.setDetails(details);
        repo.save(log);
    }
}
