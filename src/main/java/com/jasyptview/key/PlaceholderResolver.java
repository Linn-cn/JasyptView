package com.jasyptview.key;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves the common Spring-style placeholders used for secrets: ${VAR}, ${VAR:default},
 * ${env:VAR} and ${sys:property}.
 */
public final class PlaceholderResolver {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^}]+)}");

    private PlaceholderResolver() {
    }

    public static @NotNull String resolve(@Nullable String value) {
        if (value == null || value.indexOf("${") < 0) {
            return value == null ? "" : value;
        }
        String result = value;
        for (int round = 0; round < 10; round++) {
            Matcher matcher = PLACEHOLDER.matcher(result);
            StringBuilder builder = new StringBuilder();
            boolean changed = false;
            while (matcher.find()) {
                String expression = matcher.group(1);
                String replacement = resolveExpression(expression);
                if (replacement == null) {
                    matcher.appendReplacement(builder, Matcher.quoteReplacement(matcher.group()));
                } else {
                    matcher.appendReplacement(builder, Matcher.quoteReplacement(replacement));
                    changed = true;
                }
            }
            matcher.appendTail(builder);
            result = builder.toString();
            if (!changed) {
                break;
            }
        }
        return result;
    }

    private static @Nullable String resolveExpression(String expression) {
        String name = expression;
        String defaultValue = null;
        int separator = expression.indexOf(':');
        if (separator >= 0) {
            name = expression.substring(0, separator);
            defaultValue = expression.substring(separator + 1);
        }
        String value;
        if (name.startsWith("sys:")) {
            value = System.getProperty(name.substring(4));
        } else if (name.startsWith("env:")) {
            value = System.getenv(name.substring(4));
        } else {
            value = System.getenv(name);
            if (value == null) {
                value = System.getProperty(name);
            }
        }
        if (value != null && !value.isEmpty()) {
            return value;
        }
        return defaultValue;
    }
}
