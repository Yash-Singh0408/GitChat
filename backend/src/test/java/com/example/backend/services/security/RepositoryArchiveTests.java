package com.example.backend.services.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class RepositoryArchiveTests {
    @TempDir Path workspace;

    @Test
    void stripsTheGitHubWrapperAndSkipsGitMetadata() throws IOException {
        RepositoryArchive.extract(zip("owner-repo-abc/src/index.js", "owner-repo-abc/.git/config"), workspace);

        assertEquals("example", Files.readString(workspace.resolve("src/index.js")));
        assertFalse(Files.exists(workspace.resolve(".git")));
    }

    @Test
    void rejectsEntriesOutsideTheSnapshotAndWindowsDevicePaths() throws IOException {
        for (String name : new String[]{"repo/../outside.js", "repo/src/..\\outside.js", "repo/CON.js", "/repo/file.js"}) {
            assertThrows(ScanFailure.class, () -> RepositoryArchive.extract(zip(name), workspace), name);
        }
    }

    private ByteArrayInputStream zip(String... names) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zipper = new ZipOutputStream(bytes)) {
            for (String name : names) {
                zipper.putNextEntry(new ZipEntry(name));
                zipper.write("example".getBytes(StandardCharsets.UTF_8));
                zipper.closeEntry();
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
