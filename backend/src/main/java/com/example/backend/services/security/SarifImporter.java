package com.example.backend.services.security;

import com.example.backend.exceptions.BadRequestException;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

@Component
public class SarifImporter {
    private static final int MAX_REPORT_LENGTH = 1_000_000;
    private static final int MAX_RESULTS = 500;
    private static final Set<String> LEVELS = Set.of("error", "warning", "note", "none");
    private final JsonMapper mapper;

    public SarifImporter(JsonMapper mapper) {
        this.mapper = mapper;
    }

    public ImportResult parse(String report) {
        return parse(report, MAX_REPORT_LENGTH, false);
    }

    ImportResult parseScannerReport(String report) {
        return parse(report, SemgrepScanner.MAX_REPORT_BYTES, true);
    }

    private ImportResult parse(String report, int limit, boolean capResults) {
        if (report == null || report.isBlank() || report.length() > limit) {
            throw new BadRequestException("The SARIF report is empty or exceeds its size limit");
        }

        JsonNode root;
        try {
            root = mapper.readTree(report);
        } catch (JacksonException ex) {
            throw new BadRequestException("The report is not valid JSON");
        }
        if (!"2.1.0".equals(root.path("version").asText()) || !root.path("runs").isArray()) {
            throw new BadRequestException("Expected a SARIF 2.1.0 report with a runs array");
        }

        List<Finding> findings = new ArrayList<>();
        int total = 0;
        for (JsonNode run : root.path("runs")) {
            JsonNode results = run.path("results");
            if (!run.isObject() || (!results.isMissingNode() && !results.isArray() && !results.isNull())) {
                throw new BadRequestException("Invalid SARIF run results");
            }
            String scanner = limit(run.path("tool").path("driver").path("name").asText("Unknown scanner"), 120);
            for (JsonNode result : results) {
                total++;
                if (!capResults && total > MAX_RESULTS) {
                    throw new BadRequestException("A report may contain up to " + MAX_RESULTS + " results");
                }
                if (findings.size() == MAX_RESULTS) {
                    continue;
                }
                JsonNode location = result.path("locations").path(0).path("physicalLocation");
                JsonNode artifact = location.path("artifactLocation");
                String path = repositoryPath(artifact.path("uri").asText(""));
                int line = location.path("region").path("startLine").asInt(0);
                if (path == null || line < 1) {
                    continue;
                }
                int endLine = Math.max(line, location.path("region").path("endLine").asInt(line));
                String level = result.path("level").asText("warning");
                findings.add(new Finding(findings.size(), scanner, limit(result.path("ruleId").asText(""), 200),
                        LEVELS.contains(level) ? level : "warning",
                        limit(result.path("message").path("text").asText(""), 2000), path, line, endLine));
            }
        }
        return new ImportResult(List.copyOf(findings), total - findings.size());
    }

    private String repositoryPath(String rawPath) {
        try {
            URI uri = URI.create(rawPath);
            String path = uri.getPath();
            if (path != null && path.startsWith("./")) {
                path = path.substring(2);
            }
            if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getRawFragment() != null
                    || uri.getRawQuery() != null || path == null || path.startsWith("/")
                    || path.length() > 500 || path.contains("\\") || path.contains(":")
                    || path.chars().anyMatch(Character::isISOControl)
                    || Arrays.stream(path.split("/", -1)).anyMatch(part -> part.isEmpty()
                            || part.equals(".") || part.equals(".."))) {
                return null;
            }
            return path;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String limit(String text, int length) {
        return text.length() <= length ? text : text.substring(0, length);
    }

    public record Finding(int id, String scanner, String ruleId, String level, String message,
                          String path, int line, int endLine) {}

    public record ImportResult(List<Finding> findings, int skippedCount) {}
}
