package com.jasyptview.scan;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight YAML key-path parser. It is deliberately not a full YAML implementation: it only
 * needs to associate scalar values with stable dotted key paths for configuration files.
 */
public final class YamlKeyIndex {
    public record Scalar(
            @NotNull String path,
            @NotNull String value,
            int valueStart,
            int valueEnd,
            int lineNumber
    ) {
    }

    private record Frame(int indent, String path, boolean list, boolean block) {
    }

    private YamlKeyIndex() {
    }

    public static @NotNull List<Scalar> parse(@NotNull CharSequence text) {
        List<Scalar> result = new ArrayList<>();
        List<Frame> stack = new ArrayList<>();
        Map<String, Integer> listCounters = new HashMap<>();
        TextLineIndex index = TextLineIndex.of(text);

        for (TextLineIndex.Line line : index.lines()) {
            String raw = line.text();
            String trimmed = raw.strip();
            if (trimmed.isEmpty()
                    || trimmed.startsWith("#")
                    || trimmed.equals("---")
                    || trimmed.equals("...")) {
                continue;
            }

            int indent = leadingIndent(raw);
            if (!stack.isEmpty() && stack.get(stack.size() - 1).block()) {
                if (indent > stack.get(stack.size() - 1).indent()) {
                    continue;
                }
                stack.remove(stack.size() - 1);
            }

            boolean sequence = isSequenceItem(trimmed);
            int contentStart;
            String body;
            if (sequence) {
                int position = indent + 1;
                while (position < raw.length() && isSpace(raw.charAt(position))) {
                    position++;
                }
                contentStart = position;
                body = raw.substring(position);
            } else {
                contentStart = indent;
                body = trimmed;
            }

            int colon = findKeyColon(body);
            if (colon < 0) {
                if (sequence) {
                    while (!stack.isEmpty() && stack.get(stack.size() - 1).indent() >= indent) {
                        stack.remove(stack.size() - 1);
                    }
                    String parent = stack.isEmpty() ? "" : stack.get(stack.size() - 1).path();
                    int listIndex = listCounters.merge(parent, 1, Integer::sum) - 1;
                    String listPath = listPath(parent, listIndex);
                    int valueStart = skipSpaces(raw, contentStart, raw.length());
                    int valueEnd = trimEnd(raw, valueStart, raw.length());
                    result.add(new Scalar(
                            listPath,
                            cleanScalar(raw.substring(valueStart, valueEnd)),
                            line.start() + valueStart,
                            line.start() + valueEnd,
                            line.number()
                    ));
                    stack.add(new Frame(indent, listPath, true, false));
                }
                continue;
            }

            String key = unquote(body.substring(0, colon).trim());
            if (key.isEmpty()) {
                continue;
            }

            int valueStart = skipSpaces(raw, contentStart + colon + 1, raw.length());
            int commentStart = findCommentStart(raw, valueStart);
            int valueEnd = trimEnd(raw, valueStart, commentStart);
            String value = cleanScalar(raw.substring(valueStart, valueEnd));
            boolean block = isBlockIndicator(value);

            if (sequence) {
                while (!stack.isEmpty() && stack.get(stack.size() - 1).indent() >= indent) {
                    stack.remove(stack.size() - 1);
                }
                String parent = stack.isEmpty() ? "" : stack.get(stack.size() - 1).path();
                int listIndex = listCounters.merge(parent, 1, Integer::sum) - 1;
                String listPath = listPath(parent, listIndex);
                stack.add(new Frame(indent, listPath, true, false));

                String fullPath = listPath + "." + key;
                stack.add(new Frame(contentStart, fullPath, false, block));
                result.add(new Scalar(
                        fullPath,
                        value,
                        line.start() + valueStart,
                        line.start() + valueEnd,
                        line.number()
                ));
            } else {
                while (!stack.isEmpty() && stack.get(stack.size() - 1).indent() >= indent) {
                    stack.remove(stack.size() - 1);
                }
                String parent = stack.isEmpty() ? "" : stack.get(stack.size() - 1).path();
                String fullPath = parent.isEmpty() ? key : parent + "." + key;
                stack.add(new Frame(indent, fullPath, false, block));
                result.add(new Scalar(
                        fullPath,
                        value,
                        line.start() + valueStart,
                        line.start() + valueEnd,
                        line.number()
                ));
            }
        }
        return result;
    }

    public static @Nullable String findValue(@NotNull CharSequence text, @NotNull String path) {
        String result = null;
        for (Scalar scalar : parse(text)) {
            if (scalar.path().equals(path) && isUsableValue(scalar.value())) {
                result = scalar.value();
            }
        }
        return result;
    }

    public static boolean isUsableValue(@Nullable String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return !trimmed.isEmpty() && !"~".equals(trimmed) && !"null".equalsIgnoreCase(trimmed);
    }

    private static String listPath(String parent, int index) {
        return parent.isEmpty() ? "[" + index + "]" : parent + "[" + index + "]";
    }

    private static boolean isSequenceItem(String trimmed) {
        return trimmed.startsWith("-")
                && (trimmed.length() == 1 || Character.isWhitespace(trimmed.charAt(1)));
    }

    private static int leadingIndent(String line) {
        int column = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == ' ') {
                column++;
            } else if (c == '\t') {
                column += 4;
            } else {
                break;
            }
        }
        return column;
    }

    private static int findKeyColon(String body) {
        char quote = 0;
        boolean escaped = false;
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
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
            if (c == ':' && (i + 1 == body.length() || Character.isWhitespace(body.charAt(i + 1)))) {
                return i;
            }
        }
        return -1;
    }

    private static int findCommentStart(String line, int from) {
        char quote = 0;
        boolean escaped = false;
        for (int i = from; i < line.length(); i++) {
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
        return line.length();
    }

    private static int skipSpaces(String line, int from, int to) {
        int position = from;
        while (position < to && isSpace(line.charAt(position))) {
            position++;
        }
        return position;
    }

    private static int trimEnd(String line, int from, int to) {
        int position = to;
        while (position > from && isSpace(line.charAt(position - 1))) {
            position--;
        }
        return position;
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t';
    }

    private static String cleanScalar(String value) {
        return unquote(value.trim());
    }

    private static String unquote(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                String inner = value.substring(1, value.length() - 1);
                if (first == '\'') {
                    return inner.replace("''", "'");
                }
                return inner.replace("\\\"", "\"").replace("\\\\", "\\");
            }
        }
        return value;
    }

    private static boolean isBlockIndicator(String value) {
        return !value.isEmpty() && (value.charAt(0) == '|' || value.charAt(0) == '>');
    }
}
