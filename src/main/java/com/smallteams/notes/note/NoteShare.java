package com.smallteams.notes.note;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "note_shares")
public class NoteShare {

    @Id
    private UUID id;

    @Column(name = "note_id", nullable = false, updatable = false)
    private UUID noteId;

    @Column(name = "shared_with_user_id", nullable = false, updatable = false)
    private UUID sharedWithUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SharePermission permission;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected NoteShare() {
    }

    public NoteShare(UUID noteId, UUID sharedWithUserId, SharePermission permission) {
        this.id = UUID.randomUUID();
        this.noteId = noteId;
        this.sharedWithUserId = sharedWithUserId;
        this.permission = permission;
        this.createdAt = Instant.now();
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getNoteId() {
        return noteId;
    }

    public UUID getSharedWithUserId() {
        return sharedWithUserId;
    }

    public SharePermission getPermission() {
        return permission;
    }

    public void setPermission(SharePermission permission) {
        this.permission = permission;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
