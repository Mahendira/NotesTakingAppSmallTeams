package com.smallteams.notes.note;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NoteRepository extends JpaRepository<Note, UUID> {

    Page<Note> findByOwnerId(UUID ownerId, Pageable pageable);

    Optional<Note> findByIdAndOwnerId(UUID id, UUID ownerId);

    long deleteByIdAndOwnerId(UUID id, UUID ownerId);

    @Query("""
            SELECT n FROM Note n
            WHERE n.ownerId = :userId
               OR (n.visibility = com.smallteams.notes.note.NoteVisibility.TEAM AND n.teamId = :teamId)
               OR EXISTS (
                   SELECT 1 FROM NoteShare s
                   WHERE s.noteId = n.id AND s.sharedWithUserId = :userId
               )
            """)
    Page<Note> findAccessibleNotesWithTeam(
            @Param("userId") UUID userId, @Param("teamId") UUID teamId, Pageable pageable);

    @Query("""
            SELECT n FROM Note n
            WHERE n.ownerId = :userId
               OR EXISTS (
                   SELECT 1 FROM NoteShare s
                   WHERE s.noteId = n.id AND s.sharedWithUserId = :userId
               )
            """)
    Page<Note> findAccessibleNotesWithoutTeam(@Param("userId") UUID userId, Pageable pageable);

    @Query("""
            SELECT n FROM Note n
            WHERE n.ownerId <> :userId
              AND (
                  (n.visibility = com.smallteams.notes.note.NoteVisibility.TEAM AND n.teamId = :teamId)
                  OR EXISTS (
                      SELECT 1 FROM NoteShare s
                      WHERE s.noteId = n.id AND s.sharedWithUserId = :userId
                  )
              )
            """)
    Page<Note> findSharedNotesWithTeam(
            @Param("userId") UUID userId, @Param("teamId") UUID teamId, Pageable pageable);

    @Query("""
            SELECT n FROM Note n
            WHERE n.ownerId <> :userId
              AND EXISTS (
                  SELECT 1 FROM NoteShare s
                  WHERE s.noteId = n.id AND s.sharedWithUserId = :userId
              )
            """)
    Page<Note> findSharedNotesWithoutTeam(@Param("userId") UUID userId, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Note n
            SET n.title = :title,
                n.content = :content,
                n.updatedAt = :updatedAt
            WHERE n.id = :id
            """)
    int updateContent(
            @Param("id") UUID id,
            @Param("title") String title,
            @Param("content") String content,
            @Param("updatedAt") Instant updatedAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Note n
            SET n.visibility = :visibility,
                n.teamId = :teamId,
                n.teamPermission = :teamPermission,
                n.updatedAt = :updatedAt
            WHERE n.id = :id
            """)
    int updateVisibility(
            @Param("id") UUID id,
            @Param("visibility") NoteVisibility visibility,
            @Param("teamId") UUID teamId,
            @Param("teamPermission") SharePermission teamPermission,
            @Param("updatedAt") Instant updatedAt);
}
