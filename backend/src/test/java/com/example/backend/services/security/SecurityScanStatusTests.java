package com.example.backend.services.security;

import com.example.backend.entity.SecurityScan;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.*;

class SecurityScanStatusTests {
    private static final Instant STARTED = Instant.parse("2026-12-03T00:00:00Z");

    @Test
    void legacyImportsRemainCompleted() {
        var oldRecord = SecurityScan.builder().createdAt(STARTED).build();
        assertEquals(SecurityScan.Status.COMPLETED, oldRecord.statusAt(STARTED));
    }

    @Test
    void interruptedRunsExpireAndSuccessClearsTheRunningState() {
        var scan = SecurityScan.builder().createdAt(STARTED).status(SecurityScan.Status.RUNNING).build();
        assertEquals(SecurityScan.Status.RUNNING, scan.statusAt(STARTED));
        Instant later = STARTED.plus(11, ChronoUnit.MINUTES);
        assertEquals(SecurityScan.Status.FAILED, scan.statusAt(later));
        assertNotNull(scan.errorAt(later));

        scan.complete("[]", 0, 0);
        assertEquals(SecurityScan.Status.COMPLETED, scan.statusAt(later));
        assertNull(scan.errorAt(later));
    }
}
