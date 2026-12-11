package com.jasyptview.core;

import com.jasyptview.JasyptBundle;
import org.jasypt.encryption.pbe.StandardPBEStringEncryptor;
import org.jasypt.iv.IvGenerator;
import org.jasypt.salt.SaltGenerator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe facade over jasypt. The encryptor instance is reused because PBKDF initialization is
 * the expensive part of a decryption.
 */
public final class JasyptCipher {
    private static final List<String> COMMON_ALGORITHMS = List.of(
            "PBEWITHHMACSHA512ANDAES_256",
            "PBEWITHHMACSHA256ANDAES_256",
            "PBEWITHHMACSHA1ANDAES_256",
            "PBEWithMD5AndDES",
            "PBEWithMD5AndTripleDES",
            "PBEWithSHA1AndDESede",
            "PBEWithSHA1AndRC2_40"
    );

    private final JasyptSettings settings;
    private final String password;
    private final StandardPBEStringEncryptor primary;
    private final Map<String, StandardPBEStringEncryptor> fallbackEncryptors = new ConcurrentHashMap<>();

    public JasyptCipher(@NotNull JasyptSettings settings, @NotNull String password) {
        if (password.isEmpty()) {
            throw new CryptoException(JasyptBundle.message("error.emptyPassword"));
        }
        this.settings = settings;
        this.password = password;
        this.primary = createEncryptor(settings, password, settings.algorithm());
    }

    public @NotNull JasyptSettings settings() {
        return settings;
    }

    public synchronized @NotNull DecryptResult decrypt(@NotNull String cipherText) {
        if (cipherText.isBlank()) {
            return DecryptResult.failure(JasyptBundle.message("error.emptyCipher"));
        }
        try {
            return DecryptResult.success(primary.decrypt(cipherText), settings.algorithm());
        } catch (Throwable primaryError) {
            if (settings.tryCommonAlgorithms()) {
                for (String algorithm : fallbackAlgorithms()) {
                    try {
                        StandardPBEStringEncryptor encryptor = fallbackEncryptors.computeIfAbsent(
                                normalizeAlgorithm(algorithm),
                                ignored -> createEncryptor(settings, password, algorithm)
                        );
                        return DecryptResult.success(encryptor.decrypt(cipherText), algorithm);
                    } catch (Throwable ignored) {
                        // Try the next algorithm.
                    }
                }
            }
            return DecryptResult.failure(describeFailure(primaryError));
        }
    }

    public synchronized @NotNull String encrypt(@NotNull String plainText) {
        try {
            return primary.encrypt(plainText);
        } catch (Throwable error) {
            throw new CryptoException(describeFailure(error), error);
        }
    }

    /**
     * Encrypts with the algorithm that successfully decrypted the old value, keeping projects that
     * contain a mix of algorithms consistent.
     */
    public synchronized @NotNull String encrypt(@NotNull String plainText, @Nullable String algorithm) {
        if (algorithm == null || algorithm.isBlank()
                || normalizeAlgorithm(algorithm).equals(normalizeAlgorithm(settings.algorithm()))) {
            return encrypt(plainText);
        }
        try {
            StandardPBEStringEncryptor encryptor = fallbackEncryptors.computeIfAbsent(
                    normalizeAlgorithm(algorithm),
                    ignored -> createEncryptor(settings, password, algorithm)
            );
            return encryptor.encrypt(plainText);
        } catch (Throwable error) {
            throw new CryptoException(describeFailure(error), error);
        }
    }

    public synchronized void testRoundTrip() {
        String probe = "JasyptView-round-trip-" + System.nanoTime();
        String encrypted = encrypt(probe);
        String decrypted = primary.decrypt(encrypted);
        if (!probe.equals(decrypted)) {
            throw new CryptoException(JasyptBundle.message("error.selfTestFailed"));
        }
    }

    private List<String> fallbackAlgorithms() {
        List<String> result = new ArrayList<>(COMMON_ALGORITHMS.size());
        String primaryAlgorithm = normalizeAlgorithm(settings.algorithm());
        for (String algorithm : COMMON_ALGORITHMS) {
            if (!normalizeAlgorithm(algorithm).equals(primaryAlgorithm)) {
                result.add(algorithm);
            }
        }
        return result;
    }

    private static StandardPBEStringEncryptor createEncryptor(
            JasyptSettings settings,
            String password,
            String algorithm
    ) {
        StandardPBEStringEncryptor encryptor = new StandardPBEStringEncryptor();
        encryptor.setAlgorithm(algorithm);
        encryptor.setPassword(password);
        encryptor.setKeyObtentionIterations(settings.keyObtentionIterations());
        encryptor.setStringOutputType(settings.stringOutputType());

        SaltGenerator saltGenerator = instantiate(
                settings.saltGeneratorClassName(),
                SaltGenerator.class,
                "SaltGenerator"
        );
        if (saltGenerator != null) {
            encryptor.setSaltGenerator(saltGenerator);
        }
        IvGenerator ivGenerator = instantiate(
                settings.ivGeneratorClassName(),
                IvGenerator.class,
                "IvGenerator"
        );
        if (ivGenerator != null) {
            encryptor.setIvGenerator(ivGenerator);
        }
        return encryptor;
    }

    private static <T> T instantiate(String className, Class<T> type, String label) {
        if (className == null || className.isBlank()) {
            return null;
        }
        try {
            Class<?> loaded = Class.forName(className.trim());
            if (!type.isAssignableFrom(loaded)) {
                throw new CryptoException(JasyptBundle.message(
                        "error.unsupportedType", label, type.getName(), className));
            }
            return type.cast(loaded.getDeclaredConstructor().newInstance());
        } catch (CryptoException error) {
            throw error;
        } catch (Throwable error) {
            throw new CryptoException(JasyptBundle.message(
                    "error.createFailed", label, className, error.getMessage()), error);
        }
    }

    private static String normalizeAlgorithm(String algorithm) {
        return algorithm == null ? "" : algorithm.trim().toUpperCase(Locale.ROOT);
    }

    private static String describeFailure(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) {
            message = error.getClass().getSimpleName();
        }
        return JasyptBundle.message("error.decryptFailed", message);
    }
}
