package com.example.backend.services.security;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.zip.ZipInputStream;

final class RepositoryArchive {
    private static final int MAX_ENTRIES = 10_000;
    private static final long MAX_EXPANDED_BYTES = 100L * 1024 * 1024;

    private RepositoryArchive() {}

    static void extract(InputStream archive, Path destination) throws IOException {
        int entries = 0;
        long expanded = 0;
        int files = 0;
        String root = null;
        byte[] buffer = new byte[8192];
        try (var zip = new ZipInputStream(archive)) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (++entries > MAX_ENTRIES) {
                    throw new ScanFailure("The repository archive contains too many entries to scan");
                }
                String name = entry.isDirectory() ? entry.getName().substring(0, entry.getName().length() - 1)
                        : entry.getName();
                String[] parts = name.split("/", -1);
                if (root == null) {
                    root = parts[0];
                }
                if (!root.equals(parts[0]) || !safeSegment(root) || (parts.length == 1 && !entry.isDirectory())) {
                    throw new ScanFailure("GitHub returned an invalid repository archive");
                }
                Path path = destination;
                boolean skip = false;
                for (int i = 1; i < parts.length; i++) {
                    if (!safeSegment(parts[i])) {
                        throw new ScanFailure("The repository archive contains an unsupported file path");
                    }
                    skip |= ".git".equalsIgnoreCase(parts[i]);
                    path = path.resolve(parts[i]);
                }

                if (!skip) {
                    Files.createDirectories(entry.isDirectory() ? path : path.getParent());
                }
                boolean write = !skip && !entry.isDirectory();
                try (OutputStream output = write ? Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)
                        : OutputStream.nullOutputStream()) {
                    int read;
                    while ((read = zip.read(buffer)) != -1) {
                        expanded += read;
                        if (expanded > MAX_EXPANDED_BYTES) {
                            throw new ScanFailure("The expanded repository exceeds the scan size limit");
                        }
                        output.write(buffer, 0, read);
                    }
                }
                if (write) {
                    files++;
                }
            }
        }
        if (files == 0) {
            throw new ScanFailure("The archive contains no repository files to scan");
        }
    }

    private static boolean safeSegment(String name) {
        return !name.isEmpty() && !name.endsWith(".") && !name.endsWith(" ")
                && name.chars().noneMatch(c -> Character.isISOControl(c) || "\\:<>|\"?*".indexOf(c) >= 0)
                && !name.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])(?:\\..*)?");
    }
}
