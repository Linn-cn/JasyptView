package com.jasyptview.key;

import com.jasyptview.JasyptBundle;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectFileIndex;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.jasyptview.core.CryptoOverrides;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Finds jasypt.encryptor.* values in project configuration files. Candidate discovery is cheap,
 * and callers cache the resulting resolution.
 */
public final class ProjectConfigReader {
    private static final long MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_CANDIDATES = 300;

    public record Result(
            @Nullable String password,
            @NotNull String source,
            @NotNull String detail,
            @NotNull CryptoOverrides overrides
    ) {
        public boolean available() {
            return password != null && !password.isBlank();
        }
    }

    private record Candidate(VirtualFile file, int priority) {
    }

    private ProjectConfigReader() {
    }

    public static @NotNull Result read(@NotNull Project project) {
        if (DumbService.getInstance(project).isDumb()) {
            return new Result(null, "", JasyptBundle.message("projectConfig.indexing"), CryptoOverrides.empty());
        }
        try {
            return ReadAction.compute(() -> readInReadAction(project));
        } catch (Throwable error) {
            return new Result(null, "",
                    JasyptBundle.message("projectConfig.readFailed", error.getMessage()),
                    CryptoOverrides.empty());
        }
    }

    private static @NotNull Result readInReadAction(@NotNull Project project) {
        List<Candidate> candidates = candidates(project);
        String password = null;
        String source = "";
        CryptoOverrides merged = CryptoOverrides.empty();
        String projectBase = project.getBasePath();

        for (Candidate candidate : candidates) {
            Map<String, String> values = parse(candidate.file());
            if (values.isEmpty()) {
                continue;
            }
            CryptoOverrides overrides = ConfigFileParser.cryptoOverrides(values);
            merged = merge(merged, overrides);

            if (password == null) {
                String candidatePassword = ConfigFileParser.password(values);
                if (candidatePassword == null) {
                    candidatePassword = passwordFromReferencedFile(candidate.file(), values);
                }
                if (candidatePassword != null) {
                    candidatePassword = PlaceholderResolver.resolve(candidatePassword).trim();
                    if (!candidatePassword.isEmpty()) {
                        password = candidatePassword;
                        String relative = relativePath(candidate.file(), projectBase);
                        source = JasyptBundle.message("key.source.projectConfig", relative);
                    }
                }
            }
        }
        if (password == null) {
            return new Result(null, "", JasyptBundle.message("projectConfig.notFound"), merged);
        }
        return new Result(password, source, source, merged);
    }

    private static @NotNull List<Candidate> candidates(@NotNull Project project) {
        List<Candidate> result = new ArrayList<>();
        ProjectFileIndex index = ProjectFileIndex.getInstance(project);
        index.iterateContent(file -> {
            if (file.isDirectory()) {
                return true;
            }
            if (!isCandidateName(file.getName())) {
                return true;
            }
            if (isIgnoredPath(file.getPath())) {
                return true;
            }
            long length = file.getLength();
            if (length <= 0 || length > MAX_BYTES) {
                return true;
            }
            result.add(new Candidate(file, priority(file.getName())));
            return result.size() < MAX_CANDIDATES;
        });
        result.sort(Comparator
                .comparingInt(Candidate::priority)
                .thenComparingInt(candidate -> candidate.file().getPath().length()));
        return result;
    }

    private static @NotNull Map<String, String> parse(@NotNull VirtualFile file) {
        try {
            byte[] bytes = file.contentsToByteArray();
            String text = new String(bytes, StandardCharsets.UTF_8);
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                text = text.substring(1);
            }
            return ConfigFileParser.parse(file.getName(), text);
        } catch (IOException ignore) {
            return Map.of();
        }
    }

    private static @Nullable String passwordFromReferencedFile(
            @NotNull VirtualFile configFile,
            @NotNull Map<String, String> values
    ) {
        String referenced = ConfigFileParser.get(values, "jasypt.encryptor.password-file");
        if (referenced == null) {
            referenced = ConfigFileParser.get(values, "jasypt.encryptor.passwordfile");
        }
        if (referenced == null) {
            return null;
        }
        String trimmed = PlaceholderResolver.resolve(referenced).trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            java.nio.file.Path path = java.nio.file.Path.of(trimmed);
            if (!path.isAbsolute()) {
                VirtualFile parent = configFile.getParent();
                if (parent == null) {
                    return null;
                }
                path = java.nio.file.Path.of(parent.getPath()).resolve(path);
            }
            return KeyFileParser.read(path).password();
        } catch (Throwable ignore) {
            return null;
        }
    }

    private static @NotNull CryptoOverrides merge(@NotNull CryptoOverrides base, @NotNull CryptoOverrides extra) {
        return new CryptoOverrides(
                base.algorithm() != null ? base.algorithm() : extra.algorithm(),
                base.keyObtentionIterations() != null ? base.keyObtentionIterations() : extra.keyObtentionIterations(),
                base.saltGeneratorClassName() != null ? base.saltGeneratorClassName() : extra.saltGeneratorClassName(),
                base.ivGeneratorClassName() != null ? base.ivGeneratorClassName() : extra.ivGeneratorClassName(),
                base.stringOutputType() != null ? base.stringOutputType() : extra.stringOutputType(),
                base.propertyPrefix() != null ? base.propertyPrefix() : extra.propertyPrefix(),
                base.propertySuffix() != null ? base.propertySuffix() : extra.propertySuffix()
        );
    }

    private static boolean isCandidateName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("jasypt.properties")
                || lower.equals("jasypt.yml")
                || lower.equals("jasypt.yaml")
                || (lower.startsWith("application")
                && (lower.endsWith(".properties") || lower.endsWith(".yml") || lower.endsWith(".yaml")))
                || (lower.startsWith("bootstrap")
                && (lower.endsWith(".properties") || lower.endsWith(".yml") || lower.endsWith(".yaml")))
                || lower.equals(".env")
                || lower.startsWith(".env.");
    }

    private static int priority(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.equals("jasypt.properties")) {
            return 0;
        }
        if (lower.equals("jasypt.yml") || lower.equals("jasypt.yaml")) {
            return 1;
        }
        if (lower.equals("application.properties")) {
            return 2;
        }
        if (lower.equals("application.yml") || lower.equals("application.yaml")) {
            return 3;
        }
        if (lower.startsWith("application-")) {
            return 4;
        }
        if (lower.startsWith("bootstrap")) {
            return 5;
        }
        if (lower.startsWith(".env")) {
            return 6;
        }
        return 7;
    }

    private static boolean isIgnoredPath(String path) {
        String normalized = path.replace('\\', '/').toLowerCase(Locale.ROOT);
        return normalized.contains("/node_modules/")
                || normalized.contains("/build/")
                || normalized.contains("/target/")
                || normalized.contains("/out/")
                || normalized.contains("/.git/");
    }

    private static String relativePath(VirtualFile file, @Nullable String basePath) {
        if (basePath == null) {
            return file.getPath();
        }
        VirtualFile base = com.intellij.openapi.vfs.LocalFileSystem.getInstance().findFileByPath(basePath);
        if (base == null) {
            return file.getPath();
        }
        String relative = VfsUtilCore.getRelativePath(file, base, '/');
        return relative == null ? file.getPath() : relative;
    }
}
