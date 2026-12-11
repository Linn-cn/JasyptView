package com.jasyptview.core;

import org.jetbrains.annotations.Nullable;

/**
 * Values discovered in a project's own Jasypt configuration. {@code null} means "not specified".
 */
public record CryptoOverrides(
        @Nullable String algorithm,
        @Nullable Integer keyObtentionIterations,
        @Nullable String saltGeneratorClassName,
        @Nullable String ivGeneratorClassName,
        @Nullable String stringOutputType,
        @Nullable String propertyPrefix,
        @Nullable String propertySuffix
) {
    public static CryptoOverrides empty() {
        return new CryptoOverrides(null, null, null, null, null, null, null);
    }

    public boolean hasAny() {
        return algorithm != null
                || keyObtentionIterations != null
                || saltGeneratorClassName != null
                || ivGeneratorClassName != null
                || stringOutputType != null
                || propertyPrefix != null
                || propertySuffix != null;
    }
}
