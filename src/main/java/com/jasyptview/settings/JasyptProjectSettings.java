package com.jasyptview.settings;

import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.project.Project;
import com.jasyptview.core.CryptoOverrides;
import com.jasyptview.core.JasyptSettings;
import com.jasyptview.key.KeySourceType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Project-scoped settings. Passwords are intentionally absent: they live in the IDE Password Safe.
 */
@Service(Service.Level.PROJECT)
@State(name = "JasyptViewProjectSettings", storages = @Storage("jasyptview.xml"))
public final class JasyptProjectSettings implements PersistentStateComponent<JasyptProjectSettings.State> {
    private static final int CURRENT_SETTINGS_VERSION = 2;

    private State state = new State();
    private transient long revision;

    public JasyptProjectSettings(@NotNull Project ignored) {
    }

    public static @NotNull JasyptProjectSettings getInstance(@NotNull Project project) {
        return project.getService(JasyptProjectSettings.class);
    }

    @Override
    public @Nullable State getState() {
        return state;
    }

    @Override
    public void loadState(@NotNull State state) {
        this.state = state;
        normalize();
    }

    public long getRevision() {
        return revision;
    }

    public void touch() {
        revision++;
    }

    public @NotNull KeySourceType getKeySource() {
        try {
            return KeySourceType.valueOf(state.keySource);
        } catch (Throwable ignore) {
            return KeySourceType.AUTO;
        }
    }

    public void setKeySource(@NotNull KeySourceType source) {
        state.keySource = source.name();
    }

    public @NotNull String getKeyFilePath() {
        return state.keyFilePath == null ? "" : state.keyFilePath;
    }

    public void setKeyFilePath(@Nullable String path) {
        state.keyFilePath = path == null ? "" : path.trim();
    }

    public @NotNull String getEnvVarName() {
        return blankTo(state.envVarName, "JASYPT_ENCRYPTOR_PASSWORD");
    }

    public void setEnvVarName(@Nullable String name) {
        state.envVarName = blankTo(name, "JASYPT_ENCRYPTOR_PASSWORD");
    }

    public @NotNull String getSystemPropertyName() {
        return blankTo(state.systemPropertyName, "jasypt.encryptor.password");
    }

    public void setSystemPropertyName(@Nullable String name) {
        state.systemPropertyName = blankTo(name, "jasypt.encryptor.password");
    }

    public @NotNull JasyptSettings getCryptoDefaults() {
        return new JasyptSettings(
                state.algorithm,
                state.keyObtentionIterations,
                state.saltGeneratorClassName,
                state.ivGeneratorClassName,
                state.stringOutputType,
                state.propertyPrefix,
                state.propertySuffix,
                state.tryCommonAlgorithms
        );
    }

    public @NotNull JasyptSettings effectiveSettings(@Nullable CryptoOverrides overrides) {
        JasyptSettings defaults = getCryptoDefaults();
        return state.autoDetectCryptoParameters && overrides != null
                ? defaults.withOverrides(overrides)
                : defaults;
    }

    public void setCryptoDefaults(@NotNull JasyptSettings settings, boolean autoDetect) {
        state.algorithm = settings.algorithm();
        state.keyObtentionIterations = settings.keyObtentionIterations();
        state.saltGeneratorClassName = settings.saltGeneratorClassName();
        state.ivGeneratorClassName = settings.ivGeneratorClassName();
        state.stringOutputType = settings.stringOutputType();
        state.propertyPrefix = settings.propertyPrefix();
        state.propertySuffix = settings.propertySuffix();
        state.tryCommonAlgorithms = settings.tryCommonAlgorithms();
        state.autoDetectCryptoParameters = autoDetect;
    }

    public boolean isAutoDetectCryptoParameters() {
        return state.autoDetectCryptoParameters;
    }

    public boolean isTryCommonAlgorithms() {
        return state.tryCommonAlgorithms;
    }

    public boolean isShowInlineHints() {
        return state.showInlineHints;
    }

    public void setShowInlineHints(boolean value) {
        state.showInlineHints = value;
    }

    public boolean isMaskInlineValues() {
        return state.maskInlineValues;
    }

    public void setMaskInlineValues(boolean value) {
        state.maskInlineValues = value;
    }

    public int getMaxInlineHints() {
        return Math.max(1, Math.min(5000, state.maxInlineHints));
    }

    public void setMaxInlineHints(int value) {
        state.maxInlineHints = Math.max(1, Math.min(5000, value));
    }

    private void normalize() {
        if (state.keySource == null || state.keySource.isBlank()) {
            state.keySource = KeySourceType.AUTO.name();
        }
        if (state.settingsVersion < CURRENT_SETTINGS_VERSION) {
            // 0.1.0 shipped with inline masking enabled by a confusing option; old
            // project files did not show plaintext. Reset it once on upgrade.
            state.maskInlineValues = false;
            state.settingsVersion = CURRENT_SETTINGS_VERSION;
        }
        if (state.keyFilePath == null) {
            state.keyFilePath = "";
        }
        state.envVarName = blankTo(state.envVarName, "JASYPT_ENCRYPTOR_PASSWORD");
        state.systemPropertyName = blankTo(state.systemPropertyName, "jasypt.encryptor.password");
        state.algorithm = blankTo(state.algorithm, JasyptSettings.DEFAULT_ALGORITHM);
        state.saltGeneratorClassName = blankTo(state.saltGeneratorClassName, JasyptSettings.DEFAULT_SALT_GENERATOR);
        state.ivGeneratorClassName = blankTo(state.ivGeneratorClassName, JasyptSettings.DEFAULT_IV_GENERATOR);
        state.stringOutputType = blankTo(state.stringOutputType, JasyptSettings.DEFAULT_OUTPUT_TYPE);
        state.propertyPrefix = blankTo(state.propertyPrefix, JasyptSettings.DEFAULT_PREFIX);
        state.propertySuffix = blankTo(state.propertySuffix, JasyptSettings.DEFAULT_SUFFIX);
        if (state.keyObtentionIterations < 1) {
            state.keyObtentionIterations = 1000;
        }
        if (state.maxInlineHints < 1) {
            state.maxInlineHints = 500;
        }
    }

    private static String blankTo(@Nullable String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    public static final class State {
        public int settingsVersion = 0;
        public String keySource = KeySourceType.AUTO.name();
        public String keyFilePath = "";
        public String envVarName = "JASYPT_ENCRYPTOR_PASSWORD";
        public String systemPropertyName = "jasypt.encryptor.password";
        public String algorithm = JasyptSettings.DEFAULT_ALGORITHM;
        public int keyObtentionIterations = 1000;
        public String saltGeneratorClassName = JasyptSettings.DEFAULT_SALT_GENERATOR;
        public String ivGeneratorClassName = JasyptSettings.DEFAULT_IV_GENERATOR;
        public String stringOutputType = JasyptSettings.DEFAULT_OUTPUT_TYPE;
        public String propertyPrefix = JasyptSettings.DEFAULT_PREFIX;
        public String propertySuffix = JasyptSettings.DEFAULT_SUFFIX;
        public boolean autoDetectCryptoParameters = true;
        public boolean tryCommonAlgorithms = true;
        public boolean showInlineHints = true;
        public boolean maskInlineValues = false;
        public int maxInlineHints = 500;
    }
}
