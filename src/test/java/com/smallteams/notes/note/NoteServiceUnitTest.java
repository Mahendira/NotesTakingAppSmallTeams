package com.smallteams.notes.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.smallteams.notes.common.exception.BadRequestException;
import com.smallteams.notes.common.exception.ResourceNotFoundException;
import com.smallteams.notes.summarization.NoteSummarizationService;
import com.smallteams.notes.summarization.SummaryResult;
import com.smallteams.notes.team.Team;
import com.smallteams.notes.user.User;
import com.smallteams.notes.user.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class NoteServiceUnitTest {

    @Mock
    private NoteRepository noteRepository;

    @Mock
    private NoteShareRepository noteShareRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private NoteSummarizationService summarizationService;

    private NoteService noteService;

    @BeforeEach
    void setUp() {
        PlatformTransactionManager txManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {}

            @Override
            public void rollback(TransactionStatus status) {}
        };
        noteService =
                new NoteService(noteRepository, noteShareRepository, userRepository, summarizationService, txManager);
    }

    @Test
    void createsPrivateNoteByDefaultOwnedByAuthenticatedUser() {
        UUID ownerId = UUID.randomUUID();
        when(noteRepository.save(any(Note.class))).thenAnswer(inv -> inv.getArgument(0));

        NoteResponse response = noteService.createNote(ownerId, new CreateNoteRequest("Title", "Body"));

        assertThat(response.ownerId()).isEqualTo(ownerId);
        assertThat(response.title()).isEqualTo("Title");
        assertThat(response.content()).isEqualTo("Body");
        assertThat(response.visibility()).isEqualTo(NoteVisibility.PRIVATE);
        assertThat(response.teamId()).isNull();
        assertThat(response.accessLevel()).isEqualTo(NoteAccessLevel.OWNER);
    }

    @Test
    void rejectsTeamVisibilityWhenOwnerHasNoTeam() {
        UUID ownerId = UUID.randomUUID();
        when(userRepository.findWithTeamById(ownerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> noteService.createNote(
                        ownerId, new CreateNoteRequest("Title", "Body", NoteVisibility.TEAM, SharePermission.READ)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("not assigned to a team");
    }

    @Test
    void returnsNotFoundWhenPrivateNoteBelongsToAnotherUser() {
        UUID ownerId = UUID.randomUUID();
        UUID attackerId = UUID.randomUUID();
        Note note = new Note(ownerId, "Secret", "Private content");
        when(noteRepository.findById(note.getId())).thenReturn(Optional.of(note));
        when(userRepository.findWithTeamById(attackerId)).thenReturn(Optional.empty());
        when(noteShareRepository.findByNoteIdAndSharedWithUserId(note.getId(), attackerId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> noteService.getNote(attackerId, note.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> noteService.summarizeNote(attackerId, note.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(summarizationService, never()).summarize(any(), any());
    }

    @Test
    void allowsTeamReadCollaboratorToReadButForbidsEditAndDelete() {
        Team team = new Team("Platform");
        User owner = User.createLocal("owner@team.dev", "hash", "Owner", team);
        User teammate = User.createLocal("mate@team.dev", "hash", "Mate", team);
        Note note = new Note(owner.getId(), "Team Runbook", "On-call steps");
        note.shareWithTeam(team.getId(), SharePermission.READ);

        when(noteRepository.findById(note.getId())).thenReturn(Optional.of(note));
        when(userRepository.findWithTeamById(teammate.getId())).thenReturn(Optional.of(teammate));
        when(noteShareRepository.findByNoteIdAndSharedWithUserId(note.getId(), teammate.getId()))
                .thenReturn(Optional.empty());

        NoteResponse read = noteService.getNote(teammate.getId(), note.getId());
        assertThat(read.accessLevel()).isEqualTo(NoteAccessLevel.READ);
        assertThat(read.visibility()).isEqualTo(NoteVisibility.TEAM);

        assertThatThrownBy(() -> noteService.updateNote(
                        teammate.getId(), note.getId(), new UpdateNoteRequest("Edited", "Edited")))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> noteService.deleteNote(teammate.getId(), note.getId()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void allowsDirectEditCollaboratorToUpdateButForbidsDelete() {
        UUID ownerId = UUID.randomUUID();
        UUID collaboratorId = UUID.randomUUID();
        Note note = new Note(ownerId, "Shared Doc", "Original");
        NoteShare editShare = new NoteShare(note.getId(), collaboratorId, SharePermission.EDIT);

        Note updatedNote = new Note(ownerId, "Shared Doc v2", "Collaborator update");
        when(noteRepository.findById(note.getId()))
                .thenReturn(Optional.of(note))
                .thenReturn(Optional.of(updatedNote))
                .thenReturn(Optional.of(note));
        when(userRepository.findWithTeamById(collaboratorId)).thenReturn(Optional.empty());
        when(noteShareRepository.findByNoteIdAndSharedWithUserId(note.getId(), collaboratorId))
                .thenReturn(Optional.of(editShare));
        when(noteRepository.updateContent(any(), any(), any(), any())).thenReturn(1);

        NoteResponse updated = noteService.updateNote(
                collaboratorId, note.getId(), new UpdateNoteRequest("Shared Doc v2", "Collaborator update"));
        assertThat(updated.title()).isEqualTo("Shared Doc v2");
        assertThat(updated.accessLevel()).isEqualTo(NoteAccessLevel.EDIT);
        verify(noteRepository, never()).saveAndFlush(any());

        assertThatThrownBy(() -> noteService.deleteNote(collaboratorId, note.getId()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void rejectsSharingNoteWithSelf() {
        User owner = User.createLocal("owner@team.dev", "hash", "Owner", null);
        Note note = new Note(owner.getId(), "My Note", "Body");
        when(noteRepository.findById(note.getId())).thenReturn(Optional.of(note));
        when(userRepository.findByEmailIgnoreCase("owner@team.dev")).thenReturn(Optional.of(owner));

        assertThatThrownBy(() -> noteService.shareWithUser(
                        owner.getId(), note.getId(), new ShareNoteRequest(null, "owner@team.dev", SharePermission.READ)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("yourself");
    }

    @Test
    void recoversWinningShareWhenConcurrentInsertViolatesUniqueConstraint() {
        User owner = User.createLocal("owner@team.dev", "hash", "Owner", null);
        User target = User.createLocal("target@team.dev", "hash", "Target", null);
        Note note = new Note(owner.getId(), "Shared Doc", "Body");
        NoteShare winningShare = new NoteShare(note.getId(), target.getId(), SharePermission.READ);

        when(noteRepository.findById(note.getId())).thenReturn(Optional.of(note));
        when(userRepository.findByEmailIgnoreCase("target@team.dev")).thenReturn(Optional.of(target));
        when(noteShareRepository.findByNoteIdAndSharedWithUserId(note.getId(), target.getId()))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winningShare));
        when(noteShareRepository.saveAndFlush(any(NoteShare.class)))
                .thenThrow(new DataIntegrityViolationException("uq_note_shares_note_user"))
                .thenAnswer(inv -> inv.getArgument(0));

        NoteShareResponse response = noteService.shareWithUser(
                owner.getId(), note.getId(), new ShareNoteRequest(null, "target@team.dev", SharePermission.EDIT));

        assertThat(response.userId()).isEqualTo(target.getId());
        assertThat(response.permission()).isEqualTo(SharePermission.EDIT);
    }

    @Test
    void summarizesOwnedNoteAfterAccessCheck() {
        UUID ownerId = UUID.randomUUID();
        Note note = new Note(ownerId, "Design", "Long architecture note");
        when(noteRepository.findById(note.getId())).thenReturn(Optional.of(note));
        when(summarizationService.summarize("Design", "Long architecture note"))
                .thenReturn(new SummaryResult("Concise summary", "stub", "stub-v1", false));

        NoteSummaryResponse response = noteService.summarizeNote(ownerId, note.getId());

        assertThat(response.noteId()).isEqualTo(note.getId());
        assertThat(response.summary()).isEqualTo("Concise summary");
    }
}
