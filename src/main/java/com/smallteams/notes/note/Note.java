package com.smallteams.notes.note;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notes")
public class Note {

    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private NoteVisibility visibility = NoteVisibility.PRIVATE;

    @Column(name = "team_id")
    private UUID teamId;

    @Enumerated(EnumType.STRING)
    @Column(name = "team_permission", length = 16)
    private SharePermission teamPermission;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Note() {
    }

    public Note(UUID ownerId, String title, String content) {
        this.id = UUID.randomUUID();
        this.ownerId = ownerId;
        this.title = title;
        this.content = content;
        this.visibility = NoteVisibility.PRIVATE;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        this.updatedAt = now;
    }

    @PreUpdate
    void preUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public NoteVisibility getVisibility() {
        return visibility;
    }

    public UUID getTeamId() {
        return teamId;
    }

    public SharePermission getTeamPermission() {
        return teamPermission;
    }

    public void setPrivate() {
        this.visibility = NoteVisibility.PRIVATE;
        this.teamId = null;
        this.teamPermission = null;
    }

    public void shareWithTeam(UUID teamId, SharePermission permission) {
        this.visibility = NoteVisibility.TEAM;
        this.teamId = teamId;
        this.teamPermission = permission != null ? permission : SharePermission.READ;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
