package com.quantora.backend.rag;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

record RagServiceKey(byte[] bytes) {
    RagServiceKey(String secret) {
        this(secret.getBytes(StandardCharsets.UTF_8));
    }

    boolean matches(String secret) {
        return bytes.length >= 32 && secret != null
                && MessageDigest.isEqual(bytes, secret.getBytes(StandardCharsets.UTF_8));
    }
}
