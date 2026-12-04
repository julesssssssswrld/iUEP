package com.iuep.entity;

import jakarta.persistence.*;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "fb_posts")
public class FbPost {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonProperty("fb_post_id")
    @Column(name = "fb_post_id", unique = true, nullable = false)
    private String fbPostId;

    @Column(nullable = false)
    private String department;

    /** Follows from the department code, so it is filled in on the way out rather than stored. */
    @JsonProperty("dept_label")
    @Transient
    private String deptLabel;

    @JsonProperty("page_name")
    @Column(name = "page_name", columnDefinition = "TEXT")
    private String pageName;

    @JsonProperty("post_text")
    @Column(name = "post_text", columnDefinition = "MEDIUMTEXT")
    private String postText;

    @JsonProperty("post_url")
    @Column(name = "post_url", columnDefinition = "TEXT")
    private String postUrl;

    @JsonProperty("image_url")
    @Column(name = "image_url", columnDefinition = "TEXT")
    private String imageUrl;

    /** In UTC. */
    @JsonProperty("post_date")
    @Column(name = "post_date")
    private LocalDateTime postDate;

    private Integer likes = 0;

    private Integer comments = 0;

    private Integer shares = 0;

    @JsonProperty("scraped_at")
    @Column(name = "scraped_at")
    private LocalDateTime scrapedAt;

    @PrePersist
    protected void onCreate() {
        if (scrapedAt == null) scrapedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getFbPostId() { return fbPostId; }
    public void setFbPostId(String fbPostId) { this.fbPostId = fbPostId; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getDeptLabel() { return deptLabel; }
    public void setDeptLabel(String deptLabel) { this.deptLabel = deptLabel; }
    public String getPageName() { return pageName; }
    public void setPageName(String pageName) { this.pageName = pageName; }
    public String getPostText() { return postText; }
    public void setPostText(String postText) { this.postText = postText; }
    public String getPostUrl() { return postUrl; }
    public void setPostUrl(String postUrl) { this.postUrl = postUrl; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public Instant getPostDate() { return postDate == null ? null : postDate.toInstant(ZoneOffset.UTC); }
    public void setPostDate(Instant postDate) {
        this.postDate = postDate == null ? null : LocalDateTime.ofInstant(postDate, ZoneOffset.UTC);
    }
    public Integer getLikes() { return likes; }
    public void setLikes(Integer likes) { this.likes = likes; }
    public Integer getComments() { return comments; }
    public void setComments(Integer comments) { this.comments = comments; }
    public Integer getShares() { return shares; }
    public void setShares(Integer shares) { this.shares = shares; }
    public LocalDateTime getScrapedAt() { return scrapedAt; }
    public void setScrapedAt(LocalDateTime scrapedAt) { this.scrapedAt = scrapedAt; }
}
