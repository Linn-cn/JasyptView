package com.jasyptview.scan;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Line and offset index shared by the YAML, Properties and ENC scanners.
 */
public final class TextLineIndex {
    public record Line(int number, int start, int end, @NotNull String text) {
    }

    private final List<Line> lines;
    private final int[] starts;

    private TextLineIndex(List<Line> lines) {
        this.lines = List.copyOf(lines);
        this.starts = new int[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            starts[i] = lines.get(i).start();
        }
    }

    public static @NotNull TextLineIndex of(@NotNull CharSequence text) {
        List<Line> result = new ArrayList<>();
        int length = text.length();
        int lineStart = 0;
        int lineNumber = 1;
        int i = 0;
        while (i < length) {
            char c = text.charAt(i);
            if (c == '\r' || c == '\n') {
                result.add(new Line(lineNumber++, lineStart, i, text.subSequence(lineStart, i).toString()));
                if (c == '\r' && i + 1 < length && text.charAt(i + 1) == '\n') {
                    i++;
                }
                lineStart = i + 1;
            }
            i++;
        }
        if (lineStart <= length) {
            result.add(new Line(lineNumber, lineStart, length, text.subSequence(lineStart, length).toString()));
        }
        return new TextLineIndex(result);
    }

    public @NotNull List<Line> lines() {
        return lines;
    }

    public int lineNumberAt(int offset) {
        if (offset <= 0 || starts.length == 0) {
            return 1;
        }
        int low = 0;
        int high = starts.length - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (starts[mid] <= offset) {
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return Math.max(1, high + 1);
    }

    public @NotNull Line lineAt(int offset) {
        if (lines.isEmpty()) {
            return new Line(1, 0, 0, "");
        }
        int index = Math.min(lines.size() - 1, Math.max(0, lineNumberAt(offset) - 1));
        return lines.get(index);
    }
}
