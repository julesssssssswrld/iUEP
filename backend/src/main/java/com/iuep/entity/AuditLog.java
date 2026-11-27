package com.iuep.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Append-only record of who changed what (student, grade and faculty-account changes). */
@Entity
@Table(name = "audit_log")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Principal of the actor (admin/faculty id or student ID), or "system". */
    @Column(nullable = false)
    private String actor;

    /** Role of the actor: ADMIN, FACULTY, STUDENT or SYSTEM. */
    @Column(nullable = false)
    private String role;

    @Column(nullable = false)
    private String action;

    private String target;

    @Column(columnDefinition = "TEXT")
    private String details;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getActor() { return actor; }
    public void setActor(String actor) { this.actor = actor; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
