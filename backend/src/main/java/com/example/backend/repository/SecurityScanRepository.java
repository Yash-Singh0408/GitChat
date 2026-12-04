package com.example.backend.repository;

import com.example.backend.entity.SecurityScan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SecurityScanRepository extends JpaRepository<SecurityScan, UUID> {
    List<SecurityScan> findTop20ByRepositoryIdOrderByCreatedAtDescIdDesc(UUID repositoryId);

    Optional<SecurityScan> findByIdAndRepositoryId(UUID id, UUID repositoryId);

    Optional<SecurityScan> findFirstByRepositoryIdAndStatusOrderByCreatedAtDescIdDesc(
            UUID repositoryId, SecurityScan.Status status);
}
