package com.smallteams.notes.note;

import com.smallteams.notes.auth.UserPrincipal;
import com.smallteams.notes.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notes")
@Tag(name = "Notes", description = "Note management, visibility/sharing controls, and optional AI summarization")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
public class NoteController {

    private final NoteService noteService;

    public NoteController(NoteService noteService) {
        this.noteService = noteService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Create a note",
            description = "Creates a note owned by the authenticated user. Defaults to PRIVATE visibility unless TEAM is specified.")
    @ApiResponse(responseCode = "201", description = "Note created")
    @ApiResponse(responseCode = "400", description = "Validation error")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    public NoteResponse createNote(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateNoteRequest request) {
        return noteService.createNote(principal.userId(), request);
    }

    @GetMapping
    @Operation(
            summary = "List accessible notes",
            description = "Returns a paginated list of notes accessible to the caller. Use scope=all (default), scope=owned, or scope=shared.")
    @ApiResponse(responseCode = "200", description = "Paginated list of notes")
    @ApiResponse(responseCode = "400", description = "Invalid scope parameter")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    public PagedResponse<NoteResponse> listNotes(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "Filter scope: all (default), owned, or shared")
                    @RequestParam(defaultValue = "all")
                    String scope,
            @Parameter(description = "Zero-based page index") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size (1-100)") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field: updatedAt, createdAt, or title")
                    @RequestParam(defaultValue = "updatedAt")
                    String sortBy,
            @Parameter(description = "Sort direction: asc or desc") @RequestParam(defaultValue = "desc")
                    String direction) {
        return noteService.listNotes(principal.userId(), scope, page, size, sortBy, direction);
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Get a note by ID",
            description = "Returns the note if the caller owns it, has a direct share, or belongs to the note's team when visibility is TEAM; otherwise returns 404.")
    @ApiResponse(responseCode = "200", description = "Note returned")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "404", description = "Note not found")
    public NoteResponse getNote(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return noteService.getNote(principal.userId(), id);
    }

    @PutMapping("/{id}")
    @Operation(
            summary = "Update a note",
            description = "Updates title and content if the caller is the owner or has EDIT permission. Returns 403 for READ-only access and 404 when inaccessible.")
    @ApiResponse(responseCode = "200", description = "Note updated")
    @ApiResponse(responseCode = "400", description = "Validation error")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "403", description = "Read-only access")
    @ApiResponse(responseCode = "404", description = "Note not found")
    public NoteResponse updateNote(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateNoteRequest request) {
        return noteService.updateNote(principal.userId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary = "Delete a note",
            description = "Deletes a note. Owner-only (returns 403 for shared collaborators and 404 when inaccessible).")
    @ApiResponse(responseCode = "204", description = "Note deleted")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "403", description = "Only the owner can delete")
    @ApiResponse(responseCode = "404", description = "Note not found")
    public void deleteNote(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        noteService.deleteNote(principal.userId(), id);
    }

    @PostMapping("/{id}/summarize")
    @Operation(
            summary = "Generate an AI summary for a note",
            description = "Verifies note read access (owner, team share, or direct share), then summarizes the note via the configured AI provider.")
    @ApiResponse(responseCode = "200", description = "Summary generated")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "404", description = "Note not found")
    @ApiResponse(responseCode = "429", description = "AI provider rate limit exceeded")
    @ApiResponse(responseCode = "503", description = "AI provider unconfigured or unavailable")
    public NoteSummaryResponse summarizeNote(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return noteService.summarizeNote(principal.userId(), id);
    }

    @PutMapping("/{id}/visibility")
    @Operation(
            summary = "Update note visibility (PRIVATE or TEAM)",
            description = "Owner-only. Switch between PRIVATE and TEAM visibility (with READ or EDIT teamPermission, defaulting to READ).")
    @ApiResponse(responseCode = "200", description = "Visibility updated")
    @ApiResponse(responseCode = "400", description = "Validation error or owner has no team")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "403", description = "Only the owner can change visibility")
    @ApiResponse(responseCode = "404", description = "Note not found")
    public NoteResponse updateVisibility(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateNoteVisibilityRequest request) {
        return noteService.updateVisibility(principal.userId(), id, request);
    }

    @GetMapping("/{id}/shares")
    @Operation(
            summary = "List per-user shares for a note",
            description = "Owner-only. Lists all specific users explicitly granted READ or EDIT access to this note.")
    @ApiResponse(responseCode = "200", description = "List of per-user shares")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "403", description = "Only the owner can view shares")
    @ApiResponse(responseCode = "404", description = "Note not found")
    public List<NoteShareResponse> listShares(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return noteService.listShares(principal.userId(), id);
    }

    @PostMapping("/{id}/shares")
    @Operation(
            summary = "Share a note with a specific user (or update permission)",
            description = "Owner-only. Grants or updates READ (default) or EDIT access for a specific user by email or userId.")
    @ApiResponse(responseCode = "200", description = "Share granted or updated")
    @ApiResponse(responseCode = "400", description = "Invalid share request")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "403", description = "Only the owner can manage shares")
    @ApiResponse(responseCode = "404", description = "Note or target user not found")
    public NoteShareResponse shareNote(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody ShareNoteRequest request) {
        return noteService.shareWithUser(principal.userId(), id, request);
    }

    @DeleteMapping("/{id}/shares/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary = "Revoke a specific user's share on a note",
            description = "Owner-only. Removes an explicit per-user share grant.")
    @ApiResponse(responseCode = "204", description = "Share revoked")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "403", description = "Only the owner can revoke shares")
    @ApiResponse(responseCode = "404", description = "Note or share not found")
    public void revokeShare(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @PathVariable UUID userId) {
        noteService.revokeShare(principal.userId(), id, userId);
    }
}
