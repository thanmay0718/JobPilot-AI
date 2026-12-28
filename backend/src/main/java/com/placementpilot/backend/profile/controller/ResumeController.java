package com.placementpilot.backend.profile.controller;

import com.placementpilot.backend.profile.dto.ResumeParseDtos.ResumeParseResponse;
import com.placementpilot.backend.profile.dto.ResumeResponse;
import com.placementpilot.backend.profile.service.ResumeParsingService;
import com.placementpilot.backend.profile.service.ResumeService;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for uploading, listing, downloading, and deleting candidate resumes.
 */
@RestController
@RequestMapping("/api/v1/profile/resume")
@Tag(name = "Resumes", description = "Upload, list, download, and delete candidate resumes")
@SecurityRequirement(name = "bearerAuth")
public class ResumeController {

    private final ResumeService resumeService;
    private final ResumeParsingService resumeParsingService;

    public ResumeController(ResumeService resumeService, ResumeParsingService resumeParsingService) {
        this.resumeService = resumeService;
        this.resumeParsingService = resumeParsingService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a resume file (PDF, DOC, or DOCX)")
    public ResponseEntity<ResumeResponse> upload(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "primary", defaultValue = "false") boolean primary
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(resumeService.upload(principal.getId(), file, primary));
    }

    @GetMapping
    @Operation(summary = "List resume metadata for the authenticated candidate")
    public ResponseEntity<List<ResumeResponse>> list(@AuthenticationPrincipal CustomUserDetails principal) {
        return ResponseEntity.ok(resumeService.list(principal.getId()));
    }

    public record RenameResumeRequest(String displayName) {
    }

    @PatchMapping("/{id}/rename")
    @Operation(summary = "Update the display name of an owned resume collection without altering stored files")
    public ResponseEntity<ResumeResponse> rename(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id,
            @RequestBody RenameResumeRequest request
    ) {
        return ResponseEntity.ok(resumeService.rename(principal.getId(), id, request != null ? request.displayName() : null));
    }

    @PostMapping(value = "/{collectionId}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a new version in an owned resume collection (never replaces primary automatically)")
    public ResponseEntity<ResumeResponse> uploadVersion(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID collectionId,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "changeNotes", required = false) String changeNotes
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(resumeService.uploadVersion(principal.getId(), collectionId, file, changeNotes));
    }

    @GetMapping("/{id}/versions")
    @Operation(summary = "List all persisted versions belonging to an owned resume collection")
    public ResponseEntity<List<ResumeResponse>> listVersions(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(resumeService.listVersions(principal.getId(), id));
    }

    @PutMapping("/{id}/primary")
    @Operation(summary = "Set an owned resume as the active primary resume and mark previous latest matches stale")
    public ResponseEntity<ResumeResponse> setPrimary(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(resumeService.setPrimary(principal.getId(), id));
    }

    @GetMapping("/{id}/download")
    @Operation(summary = "Download an owned resume file")
    public ResponseEntity<byte[]> download(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        ResumeService.ResumeDownload download = resumeService.download(principal.getId(), id);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(download.metadata().fileName(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType(download.metadata().contentType()))
                .contentLength(download.bytes().length)
                .body(download.bytes());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an owned resume and its stored file")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        resumeService.delete(principal.getId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/parse")
    @Operation(summary = "Parse an owned resume (PDF or DOCX) into structured candidate data")
    public ResponseEntity<ResumeParseResponse> parse(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(resumeParsingService.parseOwnedResume(principal.getId(), id));
    }

    @GetMapping("/{id}/parsed")
    @Operation(summary = "Retrieve structured parse results for an owned resume")
    public ResponseEntity<ResumeParseResponse> getParsed(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(resumeParsingService.getParsedResult(principal.getId(), id));
    }
}
