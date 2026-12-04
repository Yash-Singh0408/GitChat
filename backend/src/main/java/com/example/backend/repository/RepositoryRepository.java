package com.example.backend.repository;

import com.example.backend.entity.Repository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RepositoryRepository extends JpaRepository<Repository, UUID> {

    List<Repository> findByUserIdOrderByFullNameAsc(UUID userId);
    Optional<Repository> findByIdAndUserId(UUID id, UUID userId);
    Optional<Repository> findByUserIdAndGithubRepoId(UUID userId, Long githubRepoId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Repository r where r.id = ?1 and r.userId = ?2")
    Optional<Repository> lockOwnedRepository(UUID id, UUID userId);
}
