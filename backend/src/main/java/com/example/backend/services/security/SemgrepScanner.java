package com.example.backend.services.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
class SemgrepScanner {
    static final int MAX_REPORT_BYTES = 8 * 1024 * 1024;
    private static final Duration TIMEOUT = Duration.ofMinutes(5);
    private final String image;

    SemgrepScanner(@Value("${gitchat.security.semgrep-image:semgrep/semgrep:1.183.0}") String image) {
        this.image = image;
    }

    String scan(ArchiveDownload download) throws IOException, InterruptedException {
        Path workspace = Files.createTempDirectory("gitchat-scan-").toAbsolutePath();
        try {
            Path source = Files.createDirectory(workspace.resolve("source"));
            Path archive = workspace.resolve("repository.zip");
            try (var output = Files.newOutputStream(archive)) {
                download.writeTo(output);
            }
            try (var input = Files.newInputStream(archive)) {
                RepositoryArchive.extract(input, source);
            } catch (IOException ex) {
                if (ex instanceof ScanFailure) {
                    throw ex;
                }
                throw new ScanFailure("GitChat could not unpack the repository ZIP.", ex);
            }
            Files.delete(archive);
            return runContainer(source, workspace.resolve("report.sarif"));
        } finally {
            cleanWorkspace(workspace);
        }
    }

    @FunctionalInterface
    interface ArchiveDownload {
        void writeTo(OutputStream output) throws IOException;
    }

    private String runContainer(Path source, Path report) throws IOException, InterruptedException {
        String name = source.getParent().getFileName().toString();
        Process scanner;
        try {
            scanner = new ProcessBuilder("docker", "run", "--rm", "--name", name,
                    "--cpus", "2", "--memory", "2g", "--pids-limit", "128",
                    "--cap-drop", "ALL", "--security-opt", "no-new-privileges", "--log-driver", "none",
                    "--volume", source + ":/src:ro",
                    "--workdir", "/src", image, "semgrep", "scan",
                    "--config=p/default", "--metrics=off", "--disable-version-check",
                    "--no-git-ignore", "--sarif", "--quiet", ".")
                    .redirectOutput(report.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
        } catch (IOException ex) {
            throw new ScanFailure("GitChat could not start Docker. Check that Docker Desktop is installed and running.");
        }

        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        try {
            while (!scanner.waitFor(1, TimeUnit.SECONDS)) {
                checkReportSize(report);
                if (System.nanoTime() >= deadline) {
                    throw new ScanFailure("The security scan exceeded its five-minute time limit");
                }
            }
            if (scanner.exitValue() == 125) {
                throw new ScanFailure("Docker could not run Semgrep. Check Docker Desktop and access to the Semgrep image.");
            }
            if (scanner.exitValue() != 0) {
                throw new ScanFailure("Semgrep could not complete the scan (exit code " + scanner.exitValue() + ").");
            }
            checkReportSize(report);
            return Files.readString(report);
        } finally {
            if (scanner.isAlive()) {
                stopContainer(scanner, name);
            }
        }
    }

    private void checkReportSize(Path report) throws IOException {
        if (Files.size(report) > MAX_REPORT_BYTES) {
            throw new ScanFailure("The scanner report exceeds the scan result size limit");
        }
    }

    private void stopContainer(Process scanner, String name) {
        scanner.destroyForcibly();
        try {
            var cleanup = new ProcessBuilder("docker", "rm", "-f", name)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!cleanup.waitFor(10, TimeUnit.SECONDS)) {
                cleanup.destroyForcibly();
            }
        } catch (IOException ex) {
            log.warn("Could not clean up Semgrep container {}", name);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private void cleanWorkspace(Path workspace) {
        try (var paths = Files.walk(workspace)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ex) {
            log.warn("Could not clean up the Semgrep workspace");
        }
    }
}
