package com.example.backend.services.github;

import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class GithubApiClient {

    private static final String API_BASE = "https://api.github.com";
    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST_MAP = new ParameterizedTypeReference<>() {
    };
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() {
    };
    private static final String[] CONTENT_PATH = {"repos", "{owner}", "{repo}", "contents"};
    private final RestClient.Builder restClientBuilder;

//    To list all the user repositories
    public List<Map<String, Object>> listUserRepos(String accessToken) {
        List<Map<String, Object>> all = new ArrayList<>();
        int page = 1;
        while (page <= 10) {
            final int currentPage = page;
            List<Map<String, Object>> pageRepos = client()
                    .get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/user/repos")
                            .queryParam("affiliation", "owner,collaborator,organization_member")
                            .queryParam("sort", "updated")
                            .queryParam("per_page", 100)
                            .queryParam("page", currentPage)
                            .build())
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(LIST_MAP);
            if (pageRepos == null || pageRepos.isEmpty()) {
                break;
            }
            all.addAll(pageRepos);
            if (pageRepos.size() < 100) {
                break;
            }
            page++;
        }
        return all;
    }

//    Ti form the tree of the user's Repo
    public Map<String, Object> getRepoTree(String accessToken, String owner, String repo, String branch) {
        return client()
                .get()
                .uri("/repos/{owner}/{repo}/git/trees/{branch}?recursive=1", owner, repo, branch)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .body(MAP);
    }

    public CommitSnapshot resolveCommit(String accessToken, String owner, String repo, String ref) {
        Map<String, Object> response = client()
                .get()
                .uri("/repos/{owner}/{repo}/commits/{ref}", owner, repo, ref)
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .body(MAP);
        if (response != null && response.get("sha") instanceof String sha
                && response.get("commit") instanceof Map<?, ?> commit
                && commit.get("tree") instanceof Map<?, ?> tree && tree.get("sha") instanceof String treeSha) {
            return new CommitSnapshot(sha, treeSha);
        }
        throw new RestClientException("GitHub did not return the commit and tree SHAs");
    }

    public String getFileContent(String accessToken, String owner, String repo, String path, String ref) {
        Map<String, String> variables = new HashMap<>(Map.of("owner", owner, "repo", repo, "ref", ref));
        String[] segments = path.split("/");
        for (int i = 0; i < segments.length; i++) {
            String variable = "segment" + i;
            variables.put(variable, segments[i]);
            segments[i] = "{" + variable + "}";
        }
        Map<String, Object> body = client()
                .get()
                .uri(builder -> builder.pathSegment(CONTENT_PATH)
                        .pathSegment(segments)
                        .queryParam("ref", "{ref}")
                        .build(variables))
                .headers(headers -> headers.setBearerAuth(accessToken))
                .retrieve()
                .body(MAP);
        if (body == null) {
            return null;
        }
        Object encoding = body.get("encoding");
        Object content = body.get("content");
        if (content == null) {
            return null;
        }
        if ("base64".equals(String.valueOf(encoding))) {
            String raw = String.valueOf(content).replaceAll("\\s", "");
            return new String(Base64.getDecoder().decode(raw), StandardCharsets.UTF_8);
        }
        return String.valueOf(content);
    }

    public void downloadZipball(String accessToken, String owner, String repo, String commitSha,
                                OutputStream output, long maxBytes) throws IOException {
        URI endpoint = UriComponentsBuilder.fromUriString(API_BASE)
                .pathSegment("repos", owner, repo, "zipball", commitSha).build().encode().toUri();
        HttpURLConnection api = archiveConnection(endpoint);
        URI download;
        try {
            api.setRequestProperty(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
            api.setRequestProperty(HttpHeaders.ACCEPT, "application/vnd.github+json");
            api.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            String location = api.getHeaderField(HttpHeaders.LOCATION);
            if (api.getResponseCode() != 302 || location == null) {
                throw new ArchiveDownloadException("GitHub could not open the archive for the indexed commit");
            }
            download = endpoint.resolve(location);
        } finally {
            api.disconnect();
        }

        if (!"https".equalsIgnoreCase(download.getScheme()) || !"codeload.github.com".equalsIgnoreCase(download.getHost())
                || download.getUserInfo() != null || download.getPort() != -1) {
            throw new ArchiveDownloadException("GitHub returned an unexpected archive location");
        }
        HttpURLConnection archive = archiveConnection(download);
        try {
            if (archive.getResponseCode() != 200) {
                throw new ArchiveDownloadException("GitHub could not download the archive for the indexed commit");
            }
            try (var input = archive.getInputStream()) {
                copyArchive(input, output, maxBytes);
            }
        } finally {
            archive.disconnect();
        }
    }

    static void copyArchive(InputStream input, OutputStream output, long maxBytes) throws IOException {
        byte[] buffer = new byte[8192];
        long remaining = maxBytes;
        int read;
        while ((read = input.read(buffer, 0, (int) Math.min(buffer.length, remaining + 1))) != -1) {
            if (read > remaining) {
                throw new ArchiveDownloadException("The repository ZIP exceeds the "
                        + maxBytes / (1024 * 1024) + " MiB download limit");
            }
            output.write(buffer, 0, read);
            remaining -= read;
        }
    }

    public static final class ArchiveDownloadException extends IOException {
        private ArchiveDownloadException(String message) {
            super(message);
        }
    }

    private HttpURLConnection archiveConnection(URI uri) throws IOException {
        var connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(30_000);
        connection.setRequestProperty(HttpHeaders.USER_AGENT, "GitChat");
        return connection;
    }

    private RestClient client(){
        return restClientBuilder.clone()
                .baseUrl(API_BASE)
                .defaultHeader(HttpHeaders.ACCEPT, "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
                .defaultHeader(HttpHeaders.USER_AGENT, "DevPilot")
                .build();
    }

    public record CommitSnapshot(String sha, String treeSha) {}
}
