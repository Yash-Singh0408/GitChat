package com.example.backend.services.indexing;

import com.example.backend.services.ai.RagSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class CodeChunkerTests {
    @Test
    void retainsTheIndexedCommitOnEveryChunk() {
        var chunker = new CodeChunker(200, new CodeFileFilter());
        String commit = "a".repeat(40);
        String source = "class Example {\n    int count = 1;\n}\n".repeat(40);
        var chunks = chunker.chunkFile("repo-id", commit, "src/Example.java", source);

        assertFalse(chunks.isEmpty());
        for (var chunk : chunks) {
            assertEquals(commit, chunk.getMetadata().get(RagSettings.METADATA_COMMIT_SHA));
            assertEquals("repo-id", chunk.getMetadata().get(RagSettings.METADATA_REPO_ID));
            assertEquals("src/Example.java", chunk.getMetadata().get("filePath"));
        }
    }
}
