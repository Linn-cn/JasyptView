package com.jasyptview.key;

import com.intellij.openapi.project.Project;
import com.jasyptview.JasyptBundle;
import com.jasyptview.core.CryptoOverrides;
import com.jasyptview.settings.JasyptProjectSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;

public final class KeyResolver {
    private final Project project;
    private final JasyptProjectSettings settings;
    private final ProjectKeyStore keyStore;

    public KeyResolver(@NotNull Project project, @NotNull JasyptProjectSettings settings) {
        this.project = project;
        this.settings = settings;
        this.keyStore = new ProjectKeyStore(project);
    }

    public @NotNull KeyResolution resolve() {
        try {
            return switch (settings.getKeySource()) {
                case AUTO -> resolveAuto();
                case PROJECT_CONFIG -> fromProjectConfig();
                case IDE_PASSWORD_SAFE -> fromPasswordSafe();
                case KEY_FILE -> fromKeyFile();
                case ENVIRONMENT_VARIABLE -> fromEnvironment(settings.getEnvVarName());
                case SYSTEM_PROPERTY -> fromSystemProperty(settings.getSystemPropertyName());
            };
        } catch (Throwable error) {
            return KeyResolution.unavailable(JasyptBundle.message("key.resolveFailed", error.getMessage()));
        }
    }

    private KeyResolution resolveAuto() {
        KeyResolution passwordSafe = fromPasswordSafe();
        if (passwordSafe.available()) {
            return passwordSafe;
        }
        KeyResolution projectConfig = fromProjectConfig();
        if (projectConfig.available()) {
            return projectConfig;
        }
        KeyResolution keyFile = fromKeyFile();
        if (keyFile.available()) {
            return keyFile;
        }
        KeyResolution environment = fromEnvironment(settings.getEnvVarName());
        if (environment.available()) {
            return environment;
        }
        KeyResolution systemProperty = fromSystemProperty(settings.getSystemPropertyName());
        if (systemProperty.available()) {
            return systemProperty;
        }
        return KeyResolution.unavailable(JasyptBundle.message(
                "key.notFound",
                safeName(settings.getEnvVarName(), "JASYPT_ENCRYPTOR_PASSWORD"),
                safeName(settings.getSystemPropertyName(), "jasypt.encryptor.password")
        ));
    }

    private KeyResolution fromPasswordSafe() {
        String password = keyStore.read();
        if (password == null || password.isBlank()) {
            return KeyResolution.unavailable(JasyptBundle.message("key.passwordSafe.empty"));
        }
        String source = JasyptBundle.message("key.source.passwordSafe");
        return KeyResolution.available(password, source, source, CryptoOverrides.empty());
    }

    private KeyResolution fromProjectConfig() {
        ProjectConfigReader.Result result = ProjectConfigReader.read(project);
        if (!result.available()) {
            return KeyResolution.unavailable(result.detail());
        }
        return KeyResolution.available(result.password(), result.source(), result.detail(), result.overrides());
    }

    private KeyResolution fromKeyFile() {
        String configured = settings.getKeyFilePath();
        if (configured == null || configured.isBlank()) {
            return KeyResolution.unavailable(JasyptBundle.message("key.keyFile.unset"));
        }
        Path path = Path.of(configured.trim());
        if (!path.isAbsolute() && project.getBasePath() != null) {
            path = Path.of(project.getBasePath()).resolve(path);
        }
        if (!Files.isRegularFile(path)) {
            return KeyResolution.unavailable(JasyptBundle.message("key.keyFile.missing", path));
        }
        try {
            KeyFileParser.ParsedKey parsed = KeyFileParser.read(path);
            return KeyResolution.available(
                    parsed.password(),
                    JasyptBundle.message("key.source.keyFile", path.getFileName()),
                    path.toString(),
                    parsed.overrides()
            );
        } catch (KeyFileParser.KeyFileException error) {
            return KeyResolution.unavailable(error.getMessage());
        }
    }

    private KeyResolution fromEnvironment(@Nullable String configuredName) {
        String name = safeName(configuredName, "JASYPT_ENCRYPTOR_PASSWORD");
        String password = System.getenv(name);
        if (password == null || password.isBlank()) {
            password = System.getenv("JASYPT_ENCRYPTOR_PASSWORD");
            if (password != null && !password.isBlank()) {
                name = "JASYPT_ENCRYPTOR_PASSWORD";
            }
        }
        if (password == null || password.isBlank()) {
            return KeyResolution.unavailable(JasyptBundle.message("key.env.missing", name));
        }
        return KeyResolution.available(
                PlaceholderResolver.resolve(password).trim(),
                JasyptBundle.message("key.source.env", name),
                name,
                envOverrides()
        );
    }

    private KeyResolution fromSystemProperty(@Nullable String configuredName) {
        String name = safeName(configuredName, "jasypt.encryptor.password");
        String password = System.getProperty(name);
        if (password == null || password.isBlank()) {
            return KeyResolution.unavailable(JasyptBundle.message("key.sysProp.missing", name));
        }
        return KeyResolution.available(
                PlaceholderResolver.resolve(password).trim(),
                JasyptBundle.message("key.source.systemProperty", name),
                name,
                systemOverrides()
        );
    }

    public static @NotNull CryptoOverrides environmentOverrides() {
        Integer iterations = parseInt(System.getenv("JASYPT_ENCRYPTOR_KEY_OBTENTION_ITERATIONS"));
        return new CryptoOverrides(
                System.getenv("JASYPT_ENCRYPTOR_ALGORITHM"),
                iterations,
                System.getenv("JASYPT_ENCRYPTOR_SALT_GENERATOR_CLASSNAME"),
                System.getenv("JASYPT_ENCRYPTOR_IV_GENERATOR_CLASSNAME"),
                System.getenv("JASYPT_ENCRYPTOR_STRING_OUTPUT_TYPE"),
                System.getenv("JASYPT_ENCRYPTOR_PROPERTY_PREFIX"),
                System.getenv("JASYPT_ENCRYPTOR_PROPERTY_SUFFIX")
        );
    }

    public static @NotNull CryptoOverrides systemPropertyOverrides() {
        Integer iterations = parseInt(System.getProperty("jasypt.encryptor.key-obtention-iterations"));
        return new CryptoOverrides(
                System.getProperty("jasypt.encryptor.algorithm"),
                iterations,
                System.getProperty("jasypt.encryptor.salt-generator-classname"),
                System.getProperty("jasypt.encryptor.iv-generator-classname"),
                System.getProperty("jasypt.encryptor.string-output-type"),
                firstNonNull(System.getProperty("jasypt.encryptor.property.prefix"), System.getProperty("jasypt.encryptor.prefix")),
                firstNonNull(System.getProperty("jasypt.encryptor.property.suffix"), System.getProperty("jasypt.encryptor.suffix"))
        );
    }

    private CryptoOverrides envOverrides() {
        return environmentOverrides();
    }

    private CryptoOverrides systemOverrides() {
        return systemPropertyOverrides();
    }

    private static @Nullable String firstNonNull(@Nullable String first, @Nullable String second) {
        return first != null ? first : second;
    }

    private static String safeName(@Nullable String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static Integer parseInt(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignore) {
            return null;
        }
    }
}
