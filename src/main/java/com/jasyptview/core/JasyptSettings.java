package com.jasyptview.core;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;

/**
 * Immutable encryption configuration. The fingerprint is used as part of the decrypt cache key.
 */
public record JasyptSettings(
        @NotNull String algorithm,
        int keyObtentionIterations,
        @NotNull String saltGeneratorClassName,
        @NotNull String ivGeneratorClassName,
        @NotNull String stringOutputType,
        @NotNull String propertyPrefix,
        @NotNull String propertySuffix,
        boolean tryCommonAlgorithms
) {
    public static final String DEFAULT_ALGORITHM = "PBEWITHHMACSHA512ANDAES_256";
    public static final String DEFAULT_SALT_GENERATOR = "org.jasypt.salt.RandomSaltGenerator";
    public static final String DEFAULT_IV_GENERATOR = "org.jasypt.iv.RandomIvGenerator";
    public static final String DEFAULT_OUTPUT_TYPE = "base64";
    public static final String DEFAULT_PREFIX = "ENC(";
    public static final String DEFAULT_SUFFIX = ")";

    public JasyptSettings {
        algorithm = normalize(algorithm, DEFAULT_ALGORITHM);
        keyObtentionIterations = Math.max(1, keyObtentionIterations);
        saltGeneratorClassName = normalize(saltGeneratorClassName, DEFAULT_SALT_GENERATOR);
        ivGeneratorClassName = normalize(ivGeneratorClassName, DEFAULT_IV_GENERATOR);
        stringOutputType = normalize(stringOutputType, DEFAULT_OUTPUT_TYPE).toLowerCase(Locale.ROOT);
        propertyPrefix = normalize(propertyPrefix, DEFAULT_PREFIX);
        propertySuffix = normalize(propertySuffix, DEFAULT_SUFFIX);
    }

    public static JasyptSettings defaults() {
        return new JasyptSettings(
                DEFAULT_ALGORITHM,
                1000,
                DEFAULT_SALT_GENERATOR,
                DEFAULT_IV_GENERATOR,
                DEFAULT_OUTPUT_TYPE,
                DEFAULT_PREFIX,
                DEFAULT_SUFFIX,
                true
        );
    }

    public static JasyptSettings of(
            @Nullable String algorithm,
            int keyObtentionIterations,
            @Nullable String saltGeneratorClassName,
            @Nullable String ivGeneratorClassName,
            @Nullable String stringOutputType,
            @Nullable String propertyPrefix,
            @Nullable String propertySuffix,
            boolean tryCommonAlgorithms
    ) {
        return new JasyptSettings(
                algorithm,
                keyObtentionIterations,
                saltGeneratorClassName,
                ivGeneratorClassName,
                stringOutputType,
                propertyPrefix,
                propertySuffix,
                tryCommonAlgorithms
        );
    }

    public JasyptSettings withOverrides(@Nullable CryptoOverrides overrides) {
        if (overrides == null || !overrides.hasAny()) {
            return this;
        }
        return new JasyptSettings(
                overrides.algorithm() != null ? overrides.algorithm() : algorithm,
                overrides.keyObtentionIterations() != null ? overrides.keyObtentionIterations() : keyObtentionIterations,
                overrides.saltGeneratorClassName() != null ? overrides.saltGeneratorClassName() : saltGeneratorClassName,
                overrides.ivGeneratorClassName() != null ? overrides.ivGeneratorClassName() : ivGeneratorClassName,
                overrides.stringOutputType() != null ? overrides.stringOutputType() : stringOutputType,
                overrides.propertyPrefix() != null ? overrides.propertyPrefix() : propertyPrefix,
                overrides.propertySuffix() != null ? overrides.propertySuffix() : propertySuffix,
                tryCommonAlgorithms
        );
    }

    public String fingerprint() {
        return algorithm.toUpperCase(Locale.ROOT)
                + '|' + keyObtentionIterations
                + '|' + saltGeneratorClassName
                + '|' + ivGeneratorClassName
                + '|' + stringOutputType
                + '|' + propertyPrefix
                + '|' + propertySuffix
                + '|' + tryCommonAlgorithms;
    }

    public boolean sameCryptoParameters(@NotNull JasyptSettings other) {
        return Objects.equals(fingerprint(), other.fingerprint());
    }

    private static String normalize(@Nullable String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }
}
