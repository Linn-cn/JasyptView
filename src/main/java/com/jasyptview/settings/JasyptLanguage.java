package com.jasyptview.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Plugin UI language preference. The default follows the IDE locale.
 */
public enum JasyptLanguage {
    FOLLOW_IDE("followIde", "settings.language.followIde"),
    ENGLISH("en", "settings.language.english"),
    CHINESE("zh", "settings.language.chinese");

    private final String id;
    private final String labelKey;

    JasyptLanguage(@NotNull String id, @NotNull String labelKey) {
        this.id = id;
        this.labelKey = labelKey;
    }

    public @NotNull String id() {
        return id;
    }

    public @NotNull String labelKey() {
        return labelKey;
    }

    public @NotNull Locale resolve(@NotNull Locale ideLocale) {
        return switch (this) {
            case ENGLISH -> Locale.ENGLISH;
            case CHINESE -> Locale.SIMPLIFIED_CHINESE;
            case FOLLOW_IDE -> ideLocale;
        };
    }

    public static @NotNull JasyptLanguage fromId(@Nullable String id) {
        for (JasyptLanguage language : values()) {
            if (language.id.equals(id)) {
                return language;
            }
        }
        return FOLLOW_IDE;
    }
}
