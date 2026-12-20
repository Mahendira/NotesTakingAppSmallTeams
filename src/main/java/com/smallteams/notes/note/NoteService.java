package com.smallteams.notes.note;

import com.smallteams.notes.common.exception.ResourceNotFoundException;
import com.smallteams.notes.summarization.NoteSummarizationService;
import com.smallteams.notes.summarization.SummaryResult;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoteService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "updatedAt", "title");

    private final NoteRepository noteRepository;
    private final NoteSummarizationService summarizationService;

    public NoteService(NoteRepository noteRepository, NoteSummarizationService summarizationService) {
        this.noteRepository = noteRepository;
        this.summarizationService = summarizationService;
    }

    @Transactional
    public NoteResponse createNote(UUID ownerId, CreateNoteRequest request) {
        Note note = new Note(ownerId, request.title().trim(), request.content());
        Note saved = noteRepository.save(note);
        return NoteResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<NoteResponse> listOwnNotes(UUID ownerId, int page, int size, String sortBy, String direction) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        String safeSortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "updatedAt";
        Sort.Direction sortDir = "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(
                safePage, safeSize, Sort.by(sortDir, safeSortField).and(Sort.by(sortDir, "id")));

        Page<NoteResponse> result = noteRepository.findByOwnerId(ownerId, pageable).map(NoteResponse::from);
        return PagedResponse.from(result);
    }

    @Transactional(readOnly = true)
    public NoteResponse getOwnNote(UUID ownerId, UUID noteId) {
        Note note = findOwnedNoteOrThrow(ownerId, noteId);
        return NoteResponse.from(note);
    }

    @Transactional
    public NoteResponse updateOwnNote(UUID ownerId, UUID noteId, UpdateNoteRequest request) {
        Note note = findOwnedNoteOrThrow(ownerId, noteId);
        note.setTitle(request.title().trim());
        note.setContent(request.content());
        Note saved = noteRepository.saveAndFlush(note);
        return NoteResponse.from(saved);
    }

    @Transactional
    public void deleteOwnNote(UUID ownerId, UUID noteId) {
        long deleted = noteRepository.deleteByIdAndOwnerId(noteId, ownerId);
        if (deleted == 0) {
            throw new ResourceNotFoundException("Note not found");
        }
    }

    public NoteSummaryResponse summarizeOwnNote(UUID ownerId, UUID noteId) {
        Note note = findOwnedNoteOrThrow(ownerId, noteId);
        SummaryResult result = summarizationService.summarize(note.getTitle(), note.getContent());
        return NoteSummaryResponse.from(note.getId(), result);
    }

    private Note findOwnedNoteOrThrow(UUID ownerId, UUID noteId) {
        return noteRepository
                .findByIdAndOwnerId(noteId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Note not found"));
    }
}
