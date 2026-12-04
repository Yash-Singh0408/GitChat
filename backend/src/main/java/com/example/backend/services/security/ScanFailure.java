package com.example.backend.services.security;

import java.io.IOException;

final class ScanFailure extends IOException {
    ScanFailure(String message) {
        super(message);
    }

    ScanFailure(String message, IOException cause) {
        super(message, cause);
    }
}
