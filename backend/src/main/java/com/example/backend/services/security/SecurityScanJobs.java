package com.example.backend.services.security;

import com.example.backend.entity.IndexStatus;
import com.example.backend.entity.SecurityScan;
import com.example.backend.exceptions.BadRequestException;
import com.example.backend.exceptions.NotFoundException;
import com.example.backend.repository.RepositoryRepository;
import com.example.backend.repository.SecurityScanRepository;
import com.example.backend.services.UserService;
import com.example.backend.services.github.GithubApiClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

@Service
@Slf4j
public class SecurityScanJobs {
    private static final long MAX_ARCHIVE_BYTES = 64L * 1024 * 1024;
    private final RepositoryRepository repositories;
    private final SecurityScanRepository scans;
    private final TransactionTemplate transactions;
    private final Executor scannerExecutor;
    private final UserService users;
    private final GithubApiClient github;
    private final SemgrepScanner scanner;
    private final SarifImporter importer;
    private final JsonMapper mapper;

    SecurityScanJobs(RepositoryRepository repositories, SecurityScanRepository scans, TransactionTemplate transactions,
                     @Qualifier("securityScanExecutor") Executor scannerExecutor, UserService users,
                     GithubApiClient github, SemgrepScanner scanner, SarifImporter importer, JsonMapper mapper) {
        this.repositories = repositories;
        this.scans = scans;
        this.transactions = transactions;
        this.scannerExecutor = scannerExecutor;
        this.users = users;
        this.github = github;
        this.scanner = scanner;
        this.importer = importer;
        this.mapper = mapper;
    }

    public SecurityReviewService.ScanSummary start(UUID userId, UUID repoId, String requestedSha) {
        ScanRequest request = transactions.execute(status -> prepare(userId, repoId, requestedSha));
        SecurityScan scan = request.scan();
        var accepted = SecurityReviewService.summary(scan);
        if (request.startWorker()) {
            try {
                scannerExecutor.execute(() -> run(userId, request));
            } catch (RejectedExecutionException ex) {
                scan.fail("The scanner is busy. Run the scan again in a moment.");
                scans.save(scan);
                return SecurityReviewService.summary(scan);
            }
        }
        return accepted;
    }

    private ScanRequest prepare(UUID userId, UUID repoId, String requestedSha) {
        var repo = repositories.lockOwnedRepository(repoId, userId)
                .orElseThrow(() -> new NotFoundException("Repository not found"));
        String indexedSha = repo.getIndexedCommitSha();
        if (repo.getIndexStatus() != IndexStatus.READY || indexedSha == null) {
            throw new BadRequestException("Index the repository before running a security scan");
        }
        if (!indexedSha.equals(requestedSha)) {
            throw new BadRequestException("The indexed commit changed. Reload the page and try again.");
        }

        Instant now = Instant.now();
        SecurityScan active = scans.findFirstByRepositoryIdAndStatusOrderByCreatedAtDescIdDesc(
                repoId, SecurityScan.Status.RUNNING).orElse(null);
        if (active != null && active.statusAt(now) == SecurityScan.Status.RUNNING) {
            return new ScanRequest(active, repo.getOwner(), repo.getName(), false);
        }

        SecurityScan scan = scans.save(SecurityScan.builder().repositoryId(repoId).commitSha(indexedSha)
                .status(SecurityScan.Status.RUNNING).findingsJson("[]").createdAt(now).build());
        return new ScanRequest(scan, repo.getOwner(), repo.getName(), true);
    }

    private void run(UUID userId, ScanRequest request) {
        SecurityScan scan = request.scan();
        try {
            String token = users.decryptAccessToken(users.requiredById(userId));
            String report = scanner.scan(output -> {
                try {
                    github.downloadZipball(token, request.owner(), request.repo(), scan.getCommitSha(),
                            output, MAX_ARCHIVE_BYTES);
                } catch (GithubApiClient.ArchiveDownloadException ex) {
                    throw new ScanFailure(ex.getMessage(), ex);
                } catch (IOException ex) {
                    throw new ScanFailure("GitChat could not finish downloading the repository ZIP from GitHub.", ex);
                }
            });
            var result = importer.parseScannerReport(report);
            scan.complete(mapper.writeValueAsString(result.findings()), result.findings().size(),
                    result.skippedCount());
        } catch (InterruptedException ex) {
            scan.fail("The security scan was interrupted. Run it again to retry.");
            scans.save(scan);
            Thread.currentThread().interrupt();
            return;
        } catch (IOException ex) {
            String message = ex instanceof ScanFailure ? ex.getMessage()
                    : "GitChat could not read or write its local scan workspace.";
            log.warn("Security scan {} failed: {}", scan.getId(), message);
            scan.fail(message);
        } catch (RuntimeException ex) {
            log.warn("Security scan {} failed ({})", scan.getId(), ex.getClass().getSimpleName());
            scan.fail("GitChat could not complete the security scan.");
        }
        scans.save(scan);
    }

    private record ScanRequest(SecurityScan scan, String owner, String repo, boolean startWorker) {}
}
