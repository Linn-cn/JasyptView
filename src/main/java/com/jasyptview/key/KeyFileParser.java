package com.jasyptview.key;

import com.jasyptview.JasyptBundle;
import com.jasyptview.core.CryptoOverrides;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class KeyFileParser {
    private static final long MAX_BYTES = 1024 * 1024;

    public record ParsedKey(@NotNull String password, @NotNull CryptoOverrides overrides) {
    }

    private KeyFileParser() {
    }

    public static @NotNull ParsedKey read(@NotNull Path path) throws KeyFileException {
        try {
            if (!Files.isRegularFile(path)) {
                throw new KeyFileException(JasyptBundle.message("keyFile.missing", path));
            }
            if (Files.size(path) > MAX_BYTES) {
                throw new KeyFileException(JasyptBundle.message("keyFile.tooLarge", path));
            }
            String text = Files.readString(path, StandardCharsets.UTF_8);
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                text = text.substring(1);
            }
            Map<String, String> values = ConfigFileParser.parse(path.getFileName().toString(), text);
            String password = ConfigFileParser.password(values);
            if (password == null) {
                password = firstPlainLine(text);
            }
            password = PlaceholderResolver.resolve(password).trim();
            if (password.isEmpty()) {
                throw new KeyFileException(JasyptBundle.message("keyFile.empty", path));
            }
            if (password.startsWith("ENC(") || password.startsWith("ENC[")) {
                throw new KeyFileException(JasyptBundle.message("keyFile.encrypted", path));
            }
            return new ParsedKey(password, ConfigFileParser.cryptoOverrides(values));
        } catch (KeyFileException error) {
            throw error;
        } catch (IOException error) {
            throw new KeyFileException(
                    JasyptBundle.message("keyFile.readFailed", path, error.getMessage()), error);
        }
    }

    private static @NotNull String firstPlainLine(@NotNull String text) {
        for (String line : text.split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                continue;
            }
            String lower = trimmed.toLowerCase(java.util.Locale.ROOT);
            boolean knownKey = lower.startsWith("jasypt.encryptor.password")
                    || lower.startsWith("password=")
                    || lower.startsWith("password:");
            if (knownKey) {
                int equals = trimmed.indexOf('=');
                if (equals < 0) {
                    equals = trimmed.indexOf(':');
                }
                if (equals >= 0 && equals + 1 < trimmed.length()) {
                    return trimmed.substring(equals + 1).trim();
                }
            }
            // A plain-text key can legitimately contain '=' or ':' (for example base64 padding).
            return trimmed;
        }
        return "";
    }

    public static final class KeyFileException extends Exception {
        public KeyFileException(String message) {
            super(message);
        }

        public KeyFileException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
