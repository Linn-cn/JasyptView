package com.jasyptview;

import com.intellij.DynamicBundle;
import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.jasyptview.settings.JasyptGlobalSettings;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.PropertyKey;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * UTF-8 resource bundle access with graceful fallback when the IDE runs under an
 * unsupported locale.
 */
public final class JasyptBundle {
    @NonNls
    private static final String BUNDLE = "messages.JasyptViewBundle";
    private static final ResourceBundle.Control CONTROL = ResourceBundle.Control.getNoFallbackControl(
            ResourceBundle.Control.FORMAT_PROPERTIES);

    private JasyptBundle() {
    }

    public static @Nls String message(@PropertyKey(resourceBundle = BUNDLE) String key, Object... params) {
        String raw;
        try {
            ResourceBundle bundle = ResourceBundle.getBundle(
                    BUNDLE, currentLocale(), JasyptBundle.class.getClassLoader(), CONTROL);
            raw = bundle.getString(key);
        } catch (MissingResourceException error) {
            return "!" + key + "!";
        }
        return params == null || params.length == 0 ? raw : MessageFormat.format(raw, params);
    }

    public static void clearCache() {
        ResourceBundle.clearCache(JasyptBundle.class.getClassLoader());
    }

    private static @NotNull Locale currentLocale() {
        Application application = ApplicationManager.getApplication();
        if (application != null) {
            JasyptGlobalSettings settings = application.getService(JasyptGlobalSettings.class);
            if (settings != null) {
                return settings.getLanguage().resolve(DynamicBundle.getLocale());
            }
        }
        return DynamicBundle.getLocale();
    }
}
