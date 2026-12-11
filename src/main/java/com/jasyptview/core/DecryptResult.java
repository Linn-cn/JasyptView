package com.jasyptview.core;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public record DecryptResult(
        boolean success,
        @Nullable String plainText,
        @Nullable String error,
        @Nullable String algorithm
) {
    public static DecryptResult success(@NotNull String plainText, @NotNull String algorithm) {
        return new DecryptResult(true, plainText, null, algorithm);
    }

    public static DecryptResult failure(@NotNull String error) {
        return new DecryptResult(false, null, error, null);
    }
}
