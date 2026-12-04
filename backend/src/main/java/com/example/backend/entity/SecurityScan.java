package com.example.backend.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.Duration;
import java.util.UUID;

@Entity
@Table(name = "security_scans", indexes = @Index(columnList = "repository_id, created_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class SecurityScan {
    private static final Duration RUN_LEASE = Duration.ofMinutes(10);

    public enum Status { RUNNING, COMPLETED, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "repository_id", nullable = false)
    private UUID repositoryId;

    @Column(nullable = false, length = 40)
    private String commitSha;

    @Column(nullable = false)
    private int findingCount;

    @Column(nullable = false)
    private int skippedCount;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String findingsJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Status status;

    @Column(length = 500)
    private String errorMessage;

    public Status statusAt(Instant now) {
        if (status == null) {
            return Status.COMPLETED;
        }
        return status == Status.RUNNING && !createdAt.plus(RUN_LEASE).isAfter(now) ? Status.FAILED : status;
    }

    public String errorAt(Instant now) {
        return status == Status.RUNNING && statusAt(now) == Status.FAILED
                ? "The scan was interrupted or timed out. Run it again to retry." : errorMessage;
    }

    public void complete(String findingsJson, int findingCount, int skippedCount) {
        this.findingsJson = findingsJson;
        this.findingCount = findingCount;
        this.skippedCount = skippedCount;
        this.status = Status.COMPLETED;
    }

    public void fail(String message) {
        this.errorMessage = message;
        this.status = Status.FAILED;
    }
}
