package com.example.backend.controller;

import com.example.backend.security.CurrentUser;
import com.example.backend.services.security.SecurityReviewService;
import com.example.backend.services.security.SecurityReviewService.*;
import com.example.backend.services.security.SecurityScanJobs;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/repos/{repoId}/security/scans")
@RequiredArgsConstructor
public class SecurityReviewController {
    private final CurrentUser currentUser;
    private final SecurityReviewService reviews;
    private final SecurityScanJobs jobs;

    @GetMapping
    public List<ScanSummary> list(@PathVariable UUID repoId) {
        return reviews.list(currentUser.require().getId(), repoId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ScanDetail upload(@PathVariable UUID repoId, @RequestBody ImportRequest request) {
        return reviews.importScan(currentUser.require().getId(), repoId, request.commitSha(), request.sarif());
    }

    @PostMapping("/run")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ScanSummary run(@PathVariable UUID repoId, @RequestBody RunRequest request) {
        return jobs.start(currentUser.require().getId(), repoId, request.commitSha());
    }

    @GetMapping("/{scanId}")
    public ScanDetail detail(@PathVariable UUID repoId, @PathVariable UUID scanId) {
        return reviews.detail(currentUser.require().getId(), repoId, scanId);
    }

    @PostMapping("/{scanId}/findings/{findingId}/review")
    public FindingReview review(@PathVariable UUID repoId, @PathVariable UUID scanId, @PathVariable int findingId) {
        return reviews.review(currentUser.require().getId(), repoId, scanId, findingId);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> upstreamError(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", ex.getReason()));
    }

    public record ImportRequest(String commitSha, String sarif) {}

    public record RunRequest(String commitSha) {}
}
