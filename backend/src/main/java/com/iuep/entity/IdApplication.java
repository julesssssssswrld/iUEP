package com.iuep.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.function.Function;

@Entity
@Table(name = "id_applications")
public class IdApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false)
    private String studentId;

    @Column(nullable = false)
    private String status = "uploaded";

    /** For a loss report, the claimed card it is about. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "claim_id")
    private IdApplication claim;

    @Column(name = "photo_path")
    private String photoPath;

    @Column(name = "cor_path")
    private String corPath;

    @Column(name = "library_id")
    private String libraryId;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "lost_reason", columnDefinition = "TEXT")
    private String lostReason;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "updated_by")
    private String updatedBy;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (submittedAt == null) submittedAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getStudentId() { return studentId; }
    public void setStudentId(String studentId) { this.studentId = studentId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public IdApplication getClaim() { return claim; }
    public void setClaim(IdApplication claim) { this.claim = claim; }

    /** Photo on the card this row is about: its own, or else the claimed card's. */
    public String cardPhotoPath() { return fromCard(IdApplication::getPhotoPath); }

    public String cardCorPath() { return fromCard(IdApplication::getCorPath); }

    public String cardLibraryId() { return fromCard(IdApplication::getLibraryId); }

    private String fromCard(Function<IdApplication, String> field) {
        String own = field.apply(this);
        return own != null || claim == null ? own : claim.fromCard(field);
    }

    public String getPhotoPath() { return photoPath; }
    public void setPhotoPath(String photoPath) { this.photoPath = photoPath; }

    public String getCorPath() { return corPath; }
    public void setCorPath(String corPath) { this.corPath = corPath; }

    public String getLibraryId() { return libraryId; }
    public void setLibraryId(String libraryId) { this.libraryId = libraryId; }

    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }

    public String getLostReason() { return lostReason; }
    public void setLostReason(String lostReason) { this.lostReason = lostReason; }

    public LocalDateTime getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(LocalDateTime submittedAt) { this.submittedAt = submittedAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
}
