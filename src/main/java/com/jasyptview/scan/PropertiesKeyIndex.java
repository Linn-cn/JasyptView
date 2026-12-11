package com.jasyptview.scan;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class PropertiesKeyIndex {
    public record Scalar(
            @NotNull String key,
            @NotNull String value,
            int valueStart,
            int valueEnd,
            int lineNumber
    ) {
    }

    private PropertiesKeyIndex() {
    }

    public static @NotNull List<Scalar> parse(@NotNull CharSequence text) {
        List<Scalar> result = new ArrayList<>();
        TextLineIndex index = TextLineIndex.of(text);
        for (TextLineIndex.Line line : index.lines()) {
            String raw = line.text();
            String trimmed = raw.stripLeading();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                continue;
            }

            Separator separator = findSeparator(raw, raw.length() - trimmed.length());
            if (separator == null) {
                continue;
            }
            String key = unescape(raw.substring(separator.keyStart(), separator.keyEnd()).trim());
            if (key.isEmpty()) {
                continue;
            }
            int valueStart = skipSpaces(raw, separator.valueStart(), raw.length());
            int valueEnd = trimEnd(raw, valueStart, raw.length());
            result.add(new Scalar(
                    key,
                    unquote(raw.substring(valueStart, valueEnd)),
                    line.start() + valueStart,
                    line.start() + valueEnd,
                    line.number()
            ));
        }
        return result;
    }

    public static @Nullable String findValue(@NotNull CharSequence text, @NotNull String key) {
        String result = null;
        for (Scalar scalar : parse(text)) {
            if (scalar.key().equals(key) && YamlKeyIndex.isUsableValue(scalar.value())) {
                result = scalar.value();
            }
        }
        return result;
    }

    private record Separator(int keyStart, int keyEnd, int valueStart) {
    }

    private static @Nullable Separator findSeparator(String line, int from) {
        boolean escaped = false;
        int keyEnd = -1;
        int afterKey = -1;
        for (int i = from; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\') {
                escaped = true;
                continue;
            }
            if (c == '=' || c == ':') {
                return new Separator(from, i, skipSpaces(line, i + 1, line.length()));
            }
            if (Character.isWhitespace(c)) {
                keyEnd = i;
                afterKey = skipSpaces(line, i, line.length());
                break;
            }
        }
        if (keyEnd < 0) {
            return new Separator(from, line.length(), line.length());
        }
        if (afterKey < line.length() && (line.charAt(afterKey) == '=' || line.charAt(afterKey) == ':')) {
            return new Separator(from, keyEnd, skipSpaces(line, afterKey + 1, line.length()));
        }
        return new Separator(from, keyEnd, afterKey);
    }

    private static int skipSpaces(String line, int from, int to) {
        int position = from;
        while (position < to && (line.charAt(position) == ' ' || line.charAt(position) == '\t')) {
            position++;
        }
        return position;
    }

    private static int trimEnd(String line, int from, int to) {
        int position = to;
        while (position > from && (line.charAt(position - 1) == ' ' || line.charAt(position - 1) == '\t')) {
            position--;
        }
        return position;
    }

    private static String unescape(String value) {
        if (value.indexOf('\\') < 0) {
            return value;
        }
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                char next = value.charAt(++i);
                switch (next) {
                    case ':', '=', ' ', '\\' -> result.append(next);
                    case 't' -> result.append('\t');
                    case 'n' -> result.append('\n');
                    case 'r' -> result.append('\r');
                    default -> result.append(next);
                }
            } else {
                result.append(c);
            }
        }
        return result.toString();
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
}
