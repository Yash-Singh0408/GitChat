package com.example.backend.services.security;

import com.example.backend.exceptions.BadRequestException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class SarifImporterTests {
    private final SarifImporter importer = new SarifImporter(JsonMapper.builder().build());

    @Test
    void importsRepositoryRelativeSourceLocations() {
        var result = importer.parse(reportWithPath("./src/Example%20File.java"));
        assertEquals(0, result.skippedCount());
        assertEquals(new SarifImporter.Finding(0, "Static analyzer", "example-rule", "warning",
                "Review resource handling", "src/Example File.java", 3, 5), result.findings().getFirst());
    }

    @Test
    void skipsLocationsOutsideTheRepository() {
        for (String path : new String[]{"../Example.java", "src/%2e%2e/Example.java",
                "file:///Example.java", "/src/Example.java", "https://example.com/Example.java"}) {
            var result = importer.parse(reportWithPath(path));
            assertTrue(result.findings().isEmpty(), path);
            assertEquals(1, result.skippedCount(), path);
        }
    }

    @Test
    void rejectsNonSarifDocuments() {
        assertThrows(BadRequestException.class, () -> importer.parse("{\"runs\":[]}"));
        assertThrows(BadRequestException.class, () -> importer.parse("not valid JSON"));
    }

    @Test
    void capsScannerResultsAndCountsTheOmittedFindings() {
        String finding = """
                {"message":{"text":"Example"},"locations":[{"physicalLocation":{
                  "artifactLocation":{"uri":"src/example.js"},"region":{"startLine":3}
                }}]}
                """;
        String report = "{\"version\":\"2.1.0\",\"runs\":[{\"results\":["
                + (finding + ",").repeat(500) + finding + "]}]}";

        var result = importer.parseScannerReport(report);
        assertEquals(500, result.findings().size());
        assertEquals(1, result.skippedCount());
        assertThrows(BadRequestException.class, () -> importer.parse(report));
    }

    private String reportWithPath(String path) {
        return """
                {
                  "version": "2.1.0",
                  "runs": [{
                    "tool": {"driver": {"name": "Static analyzer"}},
                    "results": [{
                      "ruleId": "example-rule",
                      "message": {"text": "Review resource handling"},
                      "locations": [{"physicalLocation": {
                        "artifactLocation": {"uri": "%s"},
                        "region": {"startLine": 3, "endLine": 5}
                      }}]
                    }]
                  }]
                }
                """.formatted(path);
    }
}
