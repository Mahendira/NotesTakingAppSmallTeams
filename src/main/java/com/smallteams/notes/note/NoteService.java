package com.smallteams.notes.note;

import com.smallteams.notes.common.exception.BadRequestException;
import com.smallteams.notes.common.exception.ResourceNotFoundException;
import com.smallteams.notes.summarization.NoteSummarizationService;
import com.smallteams.notes.summarization.SummaryResult;
import com.smallteams.notes.user.User;
import com.smallteams.notes.user.UserRepository;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class NoteService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "updatedAt", "title");

    private final NoteRepository noteRepository;
    private final NoteShareRepository noteShareRepository;
    private final UserRepository userRepository;
    private final NoteSummarizationService summarizationService;
    private final TransactionTemplate requiresNewTx;

    public NoteService(
            NoteRepository noteRepository,
            NoteShareRepository noteShareRepository,
            UserRepository userRepository,
            NoteSummarizationService summarizationService,
            PlatformTransactionManager transactionManager) {
        this.noteRepository = noteRepository;
        this.noteShareRepository = noteShareRepository;
        this.userRepository = userRepository;
        this.summarizationService = summarizationService;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional
    public NoteResponse createNote(UUID ownerId, CreateNoteRequest request) {
        Note note = new Note(ownerId, request.title().trim(), request.content());
        NoteVisibility visibility = request.visibility() != null ? request.visibility() : NoteVisibility.PRIVATE;
        if (visibility == NoteVisibility.TEAM) {
            UUID teamId = findUserTeamId(ownerId);
            if (teamId == null) {
                throw new BadRequestException(
                        "Cannot share a note with a team because your account is not assigned to a team");
            }
            note.shareWithTeam(teamId, request.teamPermission());
        } else {
            note.setPrivate();
        }
        Note saved = noteRepository.save(note);
        return NoteResponse.from(saved, NoteAccessLevel.OWNER);
    }

    @Transactional(readOnly = true)
    public PagedResponse<NoteResponse> listNotes(
            UUID callerId, String scope, int page, int size, String sortBy, String direction) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        String safeSortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "updatedAt";
        Sort.Direction sortDir = "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(
                safePage, safeSize, Sort.by(sortDir, safeSortField).and(Sort.by(sortDir, "id")));

        String normalizedScope = scope == null ? "all" : scope.trim().toLowerCase(Locale.ROOT);
        UUID callerTeamId = findUserTeamId(callerId);

        Page<Note> notesPage = switch (normalizedScope) {
            case "owned" -> noteRepository.findByOwnerId(callerId, pageable);
            case "shared" -> callerTeamId != null
                    ? noteRepository.findSharedNotesWithTeam(callerId, callerTeamId, pageable)
                    : noteRepository.findSharedNotesWithoutTeam(callerId, pageable);
            case "all" -> callerTeamId != null
                    ? noteRepository.findAccessibleNotesWithTeam(callerId, callerTeamId, pageable)
                    : noteRepository.findAccessibleNotesWithoutTeam(callerId, pageable);
            default -> throw new BadRequestException("Invalid scope; allowed values are all, owned, shared");
        };

        List<UUID> noteIds = notesPage.getContent().stream().map(Note::getId).toList();
        Map<UUID, SharePermission> directShares = noteIds.isEmpty()
                ? Collections.emptyMap()
                : noteShareRepository.findBySharedWithUserIdAndNoteIdIn(callerId, noteIds).stream()
                        .collect(Collectors.toMap(NoteShare::getNoteId, NoteShare::getPermission));

        Page<NoteResponse> mapped = notesPage.map(note -> {
            NoteAccessLevel accessLevel =
                    resolveAccessLevel(note, callerId, callerTeamId, directShares.get(note.getId()));
            return NoteResponse.from(note, accessLevel);
        });
        return PagedResponse.from(mapped);
    }

    @Transactional(readOnly = true)
    public NoteResponse getNote(UUID callerId, UUID noteId) {
        NoteWithAccess resolved = requireReadableNote(callerId, noteId);
        return NoteResponse.from(resolved.note(), resolved.accessLevel());
    }

    @Transactional
    public NoteResponse updateNote(UUID callerId, UUID noteId, UpdateNoteRequest request) {
        NoteWithAccess resolved = requireReadableNote(callerId, noteId);
        if (resolved.accessLevel() == NoteAccessLevel.READ) {
            throw new AccessDeniedException("You do not have edit permission for this note");
        }
        String trimmedTitle = request.title().trim();
        int updatedRows = noteRepository.updateContent(noteId, trimmedTitle, request.content(), Instant.now());
        if (updatedRows == 0) {
            throw new ResourceNotFoundException("Note not found");
        }
        Note refreshed = noteRepository
                .findById(noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Note not found"));
        return NoteResponse.from(refreshed, resolved.accessLevel());
    }

    @Transactional
    public void deleteNote(UUID callerId, UUID noteId) {
        Note note = requireOwnedNote(callerId, noteId, "Only the note owner can delete this note");
        noteRepository.delete(note);
    }

    public NoteSummaryResponse summarizeNote(UUID callerId, UUID noteId) {
        NoteWithAccess resolved = requireReadableNote(callerId, noteId);
        SummaryResult result =
                summarizationService.summarize(resolved.note().getTitle(), resolved.note().getContent());
        return NoteSummaryResponse.from(resolved.note().getId(), result);
    }

    @Transactional
    public NoteResponse updateVisibility(UUID callerId, UUID noteId, UpdateNoteVisibilityRequest request) {
        requireOwnedNote(callerId, noteId, "Only the note owner can change note visibility");
        NoteVisibility visibility = request.visibility();
        UUID teamId = null;
        SharePermission teamPermission = null;
        if (visibility == NoteVisibility.TEAM) {
            teamId = findUserTeamId(callerId);
            if (teamId == null) {
                throw new BadRequestException(
                        "Cannot share a note with a team because your account is not assigned to a team");
            }
            teamPermission = request.teamPermission() != null ? request.teamPermission() : SharePermission.READ;
        }
        int updatedRows =
                noteRepository.updateVisibility(noteId, visibility, teamId, teamPermission, Instant.now());
        if (updatedRows == 0) {
            throw new ResourceNotFoundException("Note not found");
        }
        Note refreshed = noteRepository
                .findById(noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Note not found"));
        return NoteResponse.from(refreshed, NoteAccessLevel.OWNER);
    }

    @Transactional(readOnly = true)
    public List<NoteShareResponse> listShares(UUID callerId, UUID noteId) {
        requireOwnedNote(callerId, noteId, "Only the note owner can view note shares");
        List<NoteShare> shares = noteShareRepository.findByNoteIdOrderByCreatedAtAsc(noteId);
        if (shares.isEmpty()) {
            return List.of();
        }
        List<UUID> userIds = shares.stream().map(NoteShare::getSharedWithUserId).toList();
        Map<UUID, User> usersById = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return shares.stream()
                .filter(share -> usersById.containsKey(share.getSharedWithUserId()))
                .map(share -> NoteShareResponse.from(share, usersById.get(share.getSharedWithUserId())))
                .toList();
    }

    public NoteShareResponse shareWithUser(UUID callerId, UUID noteId, ShareNoteRequest request) {
        requireOwnedNote(callerId, noteId, "Only the note owner can manage note shares");
        User targetUser = resolveTargetUser(request);
        if (targetUser.getId().equals(callerId)) {
            throw new BadRequestException("Cannot share a note with yourself");
        }
        SharePermission permission = request.permission() != null ? request.permission() : SharePermission.READ;

        NoteShare share = upsertShare(noteId, targetUser.getId(), permission);
        return NoteShareResponse.from(share, targetUser);
    }

    private NoteShare upsertShare(UUID noteId, UUID targetUserId, SharePermission permission) {
        try {
            return requiresNewTx.execute(status -> noteShareRepository
                    .findByNoteIdAndSharedWithUserId(noteId, targetUserId)
                    .map(existing -> {
                        existing.setPermission(permission);
                        return noteShareRepository.saveAndFlush(existing);
                    })
                    .orElseGet(() -> noteShareRepository.saveAndFlush(
                            new NoteShare(noteId, targetUserId, permission))));
        } catch (DataIntegrityViolationException ex) {
            return requiresNewTx.execute(status -> noteShareRepository
                    .findByNoteIdAndSharedWithUserId(noteId, targetUserId)
                    .map(existing -> {
                        existing.setPermission(permission);
                        return noteShareRepository.saveAndFlush(existing);
                    })
                    .orElseThrow(() -> ex));
        }
    }

    @Transactional
    public void revokeShare(UUID callerId, UUID noteId, UUID targetUserId) {
        requireOwnedNote(callerId, noteId, "Only the note owner can revoke note shares");
        long deleted = noteShareRepository.deleteByNoteIdAndSharedWithUserId(noteId, targetUserId);
        if (deleted == 0) {
            throw new ResourceNotFoundException("Share not found");
        }
    }

    private Note requireOwnedNote(UUID callerId, UUID noteId, String forbiddenMessage) {
        NoteWithAccess resolved = requireReadableNote(callerId, noteId);
        if (resolved.accessLevel() != NoteAccessLevel.OWNER) {
            throw new AccessDeniedException(forbiddenMessage);
        }
        return resolved.note();
    }

    private NoteWithAccess requireReadableNote(UUID callerId, UUID noteId) {
        Note note = noteRepository
                .findById(noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Note not found"));
        if (note.getOwnerId().equals(callerId)) {
            return new NoteWithAccess(note, NoteAccessLevel.OWNER);
        }
        UUID callerTeamId = findUserTeamId(callerId);
        SharePermission directPermission = noteShareRepository
                .findByNoteIdAndSharedWithUserId(noteId, callerId)
                .map(NoteShare::getPermission)
                .orElse(null);
        NoteAccessLevel accessLevel = resolveAccessLevel(note, callerId, callerTeamId, directPermission);
        if (accessLevel == null) {
            throw new ResourceNotFoundException("Note not found");
        }
        return new NoteWithAccess(note, accessLevel);
    }

    private NoteAccessLevel resolveAccessLevel(
            Note note, UUID callerId, UUID callerTeamId, SharePermission directPermission) {
        if (note.getOwnerId().equals(callerId)) {
            return NoteAccessLevel.OWNER;
        }
        boolean teamAccess = note.getVisibility() == NoteVisibility.TEAM
                && note.getTeamId() != null
                && note.getTeamId().equals(callerTeamId);
        boolean teamEdit = teamAccess && note.getTeamPermission() == SharePermission.EDIT;

        if (directPermission == SharePermission.EDIT || teamEdit) {
            return NoteAccessLevel.EDIT;
        }
        if (directPermission == SharePermission.READ || teamAccess) {
            return NoteAccessLevel.READ;
        }
        return null;
    }

    private UUID findUserTeamId(UUID userId) {
        return userRepository
                .findWithTeamById(userId)
                .map(User::getTeam)
                .map(team -> team.getId())
                .orElse(null);
    }

    private User resolveTargetUser(ShareNoteRequest request) {
        boolean hasId = request.userId() != null;
        boolean hasEmail = request.email() != null && !request.email().isBlank();
        if (!hasId && !hasEmail) {
            throw new BadRequestException("Either userId or email must be provided");
        }
        if (hasId) {
            User byId = userRepository
                    .findById(request.userId())
                    .orElseThrow(() -> new ResourceNotFoundException("Target user not found"));
            if (hasEmail && !byId.getEmail().equalsIgnoreCase(request.email().trim())) {
                throw new BadRequestException("Provided userId and email do not refer to the same user");
            }
            return byId;
        }
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        Optional<User> byEmail = userRepository.findByEmailIgnoreCase(normalizedEmail);
        return byEmail.orElseThrow(() -> new ResourceNotFoundException("Target user not found"));
    }

    private record NoteWithAccess(Note note, NoteAccessLevel accessLevel) {
    }
}
