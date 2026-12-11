package com.jasyptview.scan;

import org.jetbrains.annotations.NotNull;

public record EncryptedEntry(
        @NotNull String path,
        @NotNull String relativePath,
        int tokenStartOffset,
        int tokenEndOffset,
        int cipherStartOffset,
        int cipherEndOffset,
        int lineNumber,
        @NotNull String keyPath,
        @NotNull String cipherText,
        @NotNull String rawToken
) {
}
