package com.chycode.spec;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * The approval of one spec. The spec text itself is a file in the project; approval is tied to a
 * hash of that text, so any later edit (by the user or the agent) makes the spec a draft again.
 */
@Entity
@Table(name = "spec_approvals")
public class Spec {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private String projectId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SpecKind kind;

    @Column(name = "content_hash", nullable = false)
    private String contentHash;

    @Column(name = "approved_at", nullable = false)
    private Instant approvedAt;

    protected Spec() {
    }

    public Spec(String projectId, SpecKind kind, String contentHash) {
        this.projectId = projectId;
        this.kind = kind;
        approve(contentHash);
    }

    public void approve(String hash) {
        this.contentHash = hash;
        this.approvedAt = Instant.now();
    }

    public String getProjectId() {
        return projectId;
    }

    public SpecKind getKind() {
        return kind;
    }

    public String getContentHash() {
        return contentHash;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }
}
