package com.smallteams.notes.note;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NoteShareRepository extends JpaRepository<NoteShare, UUID> {

    Optional<NoteShare> findByNoteIdAndSharedWithUserId(UUID noteId, UUID sharedWithUserId);

    List<NoteShare> findByNoteIdOrderByCreatedAtAsc(UUID noteId);

    List<NoteShare> findBySharedWithUserIdAndNoteIdIn(UUID sharedWithUserId, Collection<UUID> noteIds);

    long deleteByNoteIdAndSharedWithUserId(UUID noteId, UUID sharedWithUserId);
}
