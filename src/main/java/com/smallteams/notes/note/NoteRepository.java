package com.smallteams.notes.note;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
