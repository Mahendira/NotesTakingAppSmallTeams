package com.smallteams.notes.note;

import com.smallteams.notes.auth.UserPrincipal;
import com.smallteams.notes.config.OpenApiConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
@Tag(name = "Notes", description = "Private note management and optional AI summarization")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME_NAME)
public class NoteController {

    private final NoteService noteService;

    public NoteController(NoteService noteService) {
        this.noteService = noteService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a private note", description = "Creates a note owned by the authenticated user.")
    @ApiResponse(responseCode = "201", description = "Note created")
    @ApiResponse(responseCode = "400", description = "Validation error")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    public NoteResponse createNote(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateNoteRequest request) {
        return noteService.createNote(principal.userId(), request);
    }

    @GetMapping
    @Operation(summary = "List own notes", description = "Returns a paginated list of notes owned by the authenticated user.")
    @ApiResponse(responseCode = "200", description = "Paginated list of notes")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    public PagedResponse<NoteResponse> listNotes(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "Zero-based page index") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size (1-100)") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field: updatedAt, createdAt, or title")
                    @RequestParam(defaultValue = "updatedAt")
                    String sortBy,
            @Parameter(description = "Sort direction: asc or desc") @RequestParam(defaultValue = "desc")
                    String direction) {
        return noteService.listOwnNotes(principal.userId(), page, size, sortBy, direction);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a private note by ID", description = "Returns the note if owned by the authenticated user; otherwise returns 404.")
    @ApiResponse(responseCode = "200", description = "Note returned")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "404", description = "Note not found")
    public NoteResponse getNote(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return noteService.getOwnNote(principal.userId(), id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a private note", description = "Updates title and content of a note owned by the authenticated user.")
    @ApiResponse(responseCode = "200", description = "Note updated")
    @ApiResponse(responseCode = "400", description = "Validation error")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "404", description = "Note not found")
    public NoteResponse updateNote(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateNoteRequest request) {
        return noteService.updateOwnNote(principal.userId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a private note", description = "Deletes a note owned by the authenticated user.")
    @ApiResponse(responseCode = "204", description = "Note deleted")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "404", description = "Note not found")
    public void deleteNote(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        noteService.deleteOwnNote(principal.userId(), id);
    }

    @PostMapping("/{id}/summarize")
    @Operation(
            summary = "Generate an AI summary for a private note",
            description = "Verifies note ownership first, then summarizes the note via the configured AI provider.")
    @ApiResponse(responseCode = "200", description = "Summary generated")
    @ApiResponse(responseCode = "401", description = "Unauthorized")
    @ApiResponse(responseCode = "404", description = "Note not found")
    @ApiResponse(responseCode = "429", description = "AI provider rate limit exceeded")
    @ApiResponse(responseCode = "503", description = "AI provider unconfigured or unavailable")
    public NoteSummaryResponse summarizeNote(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return noteService.summarizeOwnNote(principal.userId(), id);
    }
}
