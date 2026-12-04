package com.example.backend.dto;

import com.example.backend.entity.IndexStatus;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.UUID;

public record RepositoryResponse (
    UUID id,
    Long githubRepoId,
    String owner,
    String name,
    String fullName,
    @JsonProperty("isPrivate") boolean isPrivate,
    String defaultBranch,
    String language,
    String htmlUrl,
    String description,
    IndexStatus indexStatus,
    Instant indexedAt,
    String indexedCommitSha,
    int chunkCount,
    int filesTotal,
    int filesProcessed,
    String errorMessage){
    }

