package com.example.backend.services.github;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GithubApiClientTests {
    @Test
    void streamsArchivesUpToTheLimitAndRejectsOverflow() throws Exception {
        byte[] bytes = new byte[8200];
        Arrays.fill(bytes, (byte) 42);
        var output = new ByteArrayOutputStream();

        GithubApiClient.copyArchive(new ByteArrayInputStream(bytes), output, bytes.length);
        assertArrayEquals(bytes, output.toByteArray());

        output.reset();
        assertThrows(GithubApiClient.ArchiveDownloadException.class,
                () -> GithubApiClient.copyArchive(new ByteArrayInputStream(bytes), output, 8192));
        assertEquals(8192, output.size());
    }

    @Test
    void readsTheCommitTreeAndFetchesAnEncodedFileAtThatCommitWithRequestScopedCredentials() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GithubApiClient client = new GithubApiClient(builder);
        server.expect(requestTo("https://api.github.com/repos/owner/repo/commits/feature%2Ftest"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer first-token"))
                .andRespond(withSuccess("""
                        {"sha":"commit-sha","commit":{"tree":{"sha":"tree-sha"}}}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.com/repos/owner/repo/contents/src/hello%20%7Bworld%7D.java?ref=commit-sha"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer second-token"))
                .andRespond(withSuccess("""
                        {"content":"hello"}
                        """, MediaType.APPLICATION_JSON));

        var snapshot = client.resolveCommit("first-token", "owner", "repo", "feature/test");
        assertEquals(new GithubApiClient.CommitSnapshot("commit-sha", "tree-sha"), snapshot);
        assertEquals("hello", client.getFileContent("second-token", "owner", "repo", "src/hello {world}.java",
                snapshot.sha()));
        builder.defaultHeaders(headers -> assertNull(headers.getFirst(HttpHeaders.AUTHORIZATION)));
        server.verify();
    }
}
