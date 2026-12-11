package com.jasyptview.scan;

import com.jasyptview.core.JasyptSettings;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class EncryptedScanner {
    private EncryptedScanner() {
    }

    public static @NotNull List<EncryptedEntry> scan(
            @NotNull CharSequence text,
            @NotNull String path,
            @NotNull String relativePath,
            @NotNull JasyptSettings settings
    ) {
        // Offsets are consumed against an editor Document, which always stores '\n'.
        String normalized = text.toString().replace("\r\n", "\n").replace('\r', '\n');
        String prefix = settings.propertyPrefix();
        String suffix = settings.propertySuffix();
        Pattern pattern = buildPattern(prefix, suffix);
        List<EncryptedEntry> result = new ArrayList<>();
        TextLineIndex index = TextLineIndex.of(normalized);

        FileKind kind = kindOf(path);
        List<ValueRange> ranges = switch (kind) {
            case YAML -> yamlRanges(normalized);
            case PROPERTIES -> propertiesRanges(normalized);
            case OTHER -> List.of();
        };

        Matcher matcher = pattern.matcher(normalized);
        while (matcher.find()) {
            int tokenStart = matcher.start();
            int tokenEnd = matcher.end();
            int cipherStart = matcher.start(1);
            int cipherEnd = matcher.end(1);
            ValueRange range = findRange(ranges, cipherStart, cipherEnd);
            TextLineIndex.Line line = index.lineAt(cipherStart);
            if (range == null && isCommented(kind, line.text(), cipherStart - line.start())) {
                continue;
            }
            String keyPath = range != null ? range.path() : "line " + line.number();
            result.add(new EncryptedEntry(
                    path,
                    relativePath,
                    tokenStart,
                    tokenEnd,
                    cipherStart,
                    cipherEnd,
                    line.number(),
                    keyPath,
                    matcher.group(1),
                    matcher.group()
            ));
        }
        return result;
    }

    public static @NotNull List<EncryptedEntry> scan(
            @NotNull CharSequence text,
            @NotNull String path,
            @NotNull String relativePath,
            @NotNull String prefix,
            @NotNull String suffix
    ) {
        JasyptSettings settings = JasyptSettings.defaults().withOverrides(
                new com.jasyptview.core.CryptoOverrides(null, null, null, null, null, prefix, suffix)
        );
        return scan(text, path, relativePath, settings);
    }

    public static @NotNull Pattern buildPattern(@NotNull String prefix, @NotNull String suffix) {
        String inner = (prefix.endsWith("(") && ")".equals(suffix))
                ? "[^()\\r\\n]+"
                : "[^\\r\\n]+?";
        return Pattern.compile(Pattern.quote(prefix) + "(" + inner + ")" + Pattern.quote(suffix));
    }

    private static List<ValueRange> yamlRanges(CharSequence text) {
        List<YamlKeyIndex.Scalar> scalars = YamlKeyIndex.parse(text);
        List<ValueRange> result = new ArrayList<>(scalars.size());
        for (YamlKeyIndex.Scalar scalar : scalars) {
            result.add(new ValueRange(scalar.path(), scalar.valueStart(), scalar.valueEnd()));
        }
        return result;
    }

    private static List<ValueRange> propertiesRanges(CharSequence text) {
        List<PropertiesKeyIndex.Scalar> scalars = PropertiesKeyIndex.parse(text);
        List<ValueRange> result = new ArrayList<>(scalars.size());
        for (PropertiesKeyIndex.Scalar scalar : scalars) {
            result.add(new ValueRange(scalar.key(), scalar.valueStart(), scalar.valueEnd()));
        }
        return result;
    }

    private static ValueRange findRange(List<ValueRange> ranges, int start, int end) {
        for (ValueRange range : ranges) {
            if (start >= range.start() && end <= range.end()) {
                return range;
            }
        }
        return null;
    }

    private static boolean isCommented(FileKind kind, String line, int column) {
        String leading = line.stripLeading();
        if (leading.startsWith("#") || (kind == FileKind.PROPERTIES && leading.startsWith("!"))) {
            return true;
        }
        if (kind != FileKind.YAML) {
            return false;
        }
        int comment = yamlCommentStart(line);
        return comment >= 0 && column >= comment;
    }

    private static int yamlCommentStart(String line) {
        char quote = 0;
        boolean escaped = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && quote == '"') {
                escaped = true;
                continue;
            }
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '\'' || c == '"') {
                quote = c;
                continue;
            }
            if (c == '#' && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) {
                return i;
            }
        }
        return -1;
    }

    private static FileKind kindOf(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".yml") || lower.endsWith(".yaml")) {
            return FileKind.YAML;
        }
        if (lower.endsWith(".properties")) {
            return FileKind.PROPERTIES;
        }
        return FileKind.OTHER;
    }

    private enum FileKind {
        YAML,
        PROPERTIES,
        OTHER
    }

    private record ValueRange(String path, int start, int end) {
    }
}
