package com.jasyptview.key;

import com.jasyptview.core.CryptoOverrides;
import com.jasyptview.scan.PropertiesKeyIndex;
import com.jasyptview.scan.YamlKeyIndex;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Parses the handful of configuration formats that can carry Jasypt settings.
 */
public final class ConfigFileParser {
    private ConfigFileParser() {
    }

    public static @NotNull Map<String, String> parse(@NotNull String fileName, @NotNull CharSequence text) {
        Map<String, String> values = new LinkedHashMap<>();
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".yml") || lower.endsWith(".yaml")) {
            for (YamlKeyIndex.Scalar scalar : YamlKeyIndex.parse(text)) {
                if (YamlKeyIndex.isUsableValue(scalar.value())) {
                    values.put(normalizeKey(scalar.path()), scalar.value());
                }
            }
        } else if (lower.endsWith(".properties")) {
            for (PropertiesKeyIndex.Scalar scalar : PropertiesKeyIndex.parse(text)) {
                if (YamlKeyIndex.isUsableValue(scalar.value())) {
                    values.put(normalizeKey(scalar.key()), scalar.value());
                }
            }
        } else {
            parseDotEnv(text, values);
        }
        return values;
    }

    public static @Nullable String get(@NotNull Map<String, String> values, @NotNull String key) {
        String value = values.get(normalizeKey(key));
        return YamlKeyIndex.isUsableValue(value) ? value : null;
    }

    public static @NotNull CryptoOverrides cryptoOverrides(@NotNull Map<String, String> values) {
        Integer iterations = parseInt(get(values, "jasypt.encryptor.key-obtention-iterations"));
        String prefix = firstNonNull(
                get(values, "jasypt.encryptor.property.prefix"),
                get(values, "jasypt.encryptor.prefix")
        );
        String suffix = firstNonNull(
                get(values, "jasypt.encryptor.property.suffix"),
                get(values, "jasypt.encryptor.suffix")
        );
        return new CryptoOverrides(
                get(values, "jasypt.encryptor.algorithm"),
                iterations,
                get(values, "jasypt.encryptor.salt-generator-classname"),
                get(values, "jasypt.encryptor.iv-generator-classname"),
                get(values, "jasypt.encryptor.string-output-type"),
                prefix,
                suffix
        );
    }

    public static @Nullable String password(@NotNull Map<String, String> values) {
        return get(values, "jasypt.encryptor.password");
    }

    public static @NotNull String normalizeKey(@NotNull String key) {
        StringBuilder result = new StringBuilder(key.length());
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                result.append(Character.toLowerCase(c));
            }
        }
        return result.toString();
    }

    private static void parseDotEnv(CharSequence text, Map<String, String> values) {
        for (String line : text.toString().split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            if (trimmed.startsWith("export ")) {
                trimmed = trimmed.substring("export ".length()).stripLeading();
            }
            int equals = trimmed.indexOf('=');
            if (equals <= 0) {
                continue;
            }
            String key = trimmed.substring(0, equals).strip();
            String value = unquote(trimmed.substring(equals + 1).strip());
            if (!key.isEmpty() && YamlKeyIndex.isUsableValue(value)) {
                values.put(normalizeKey(key), value);
            }
        }
    }

    private static String unquote(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }

    private static Integer parseInt(@Nullable String value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignore) {
            return null;
        }
    }

    private static @Nullable String firstNonNull(@Nullable String first, @Nullable String second) {
        return first != null ? first : second;
    }
}
