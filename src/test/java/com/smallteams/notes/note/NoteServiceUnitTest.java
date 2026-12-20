package com.smallteams.notes.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.smallteams.notes.common.exception.ResourceNotFoundException;
import com.smallteams.notes.summarization.NoteSummarizationService;
import com.smallteams.notes.summarization.SummaryResult;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NoteServiceUnitTest {

    @Mock
    private NoteRepository noteRepository;

    @Mock
    private NoteSummarizationService summarizationService;

    private NoteService noteService;

    @BeforeEach
    void setUp() {
        noteService = new NoteService(noteRepository, summarizationService);
    }

    @Test
    void createsNoteOwnedByAuthenticatedUser() {
        UUID ownerId = UUID.randomUUID();
        when(noteRepository.save(any(Note.class))).thenAnswer(inv -> inv.getArgument(0));

        NoteResponse response = noteService.createNote(ownerId, new CreateNoteRequest("Title", "Body"));

        assertThat(response.ownerId()).isEqualTo(ownerId);
        assertThat(response.title()).isEqualTo("Title");
        assertThat(response.content()).isEqualTo("Body");
    }

    @Test
    void returnsNotFoundWhenNoteBelongsToAnotherUser() {
        UUID attackerId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        when(noteRepository.findByIdAndOwnerId(noteId, attackerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> noteService.getOwnNote(attackerId, noteId))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> noteService.summarizeOwnNote(attackerId, noteId))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(summarizationService, never()).summarize(any(), any());
    }

    @Test
    void summarizesOwnedNoteAfterOwnershipCheck() {
        UUID ownerId = UUID.randomUUID();
        Note note = new Note(ownerId, "Design", "Long architecture note");
        when(noteRepository.findByIdAndOwnerId(note.getId(), ownerId)).thenReturn(Optional.of(note));
        when(summarizationService.summarize("Design", "Long architecture note"))
                .thenReturn(new SummaryResult("Concise summary", "stub", "stub-v1", false));

        NoteSummaryResponse response = noteService.summarizeOwnNote(ownerId, note.getId());

        assertThat(response.noteId()).isEqualTo(note.getId());
        assertThat(response.summary()).isEqualTo("Concise summary");
    }
}
