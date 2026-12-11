package com.jasyptview.settings;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.fileChooser.FileChooser;
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory;
import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.options.ConfigurationException;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.JBColor;
import com.intellij.ui.TitledSeparator;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextArea;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBUI;
import com.jasyptview.JasyptBundle;
import com.jasyptview.core.CryptoException;
import com.jasyptview.core.CryptoOverrides;
import com.jasyptview.core.DecryptResult;
import com.jasyptview.core.JasyptCipher;
import com.jasyptview.core.JasyptSettings;
import com.jasyptview.key.KeyFileParser;
import com.jasyptview.key.KeyResolver;
import com.jasyptview.key.KeySourceType;
import com.jasyptview.key.ProjectConfigReader;
import com.jasyptview.key.ProjectKeyStore;
import com.jasyptview.scan.EncryptedEntry;
import com.jasyptview.service.JasyptProjectService;
import com.jasyptview.service.ScanSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Project-level settings page. The password is written only to the IDE Password
 * Safe; everything else is persisted in the project's .idea directory.
 */
public final class JasyptConfigurable implements Configurable {
    private static final String[] ALGORITHMS = {
            JasyptSettings.DEFAULT_ALGORITHM,
            "PBEWITHHMACSHA256ANDAES_256",
            "PBEWITHHMACSHA1ANDAES_256",
            "PBEWithMD5AndDES",
            "PBEWithMD5AndTripleDES",
            "PBEWithSHA1AndDESede",
            "PBEWithSHA1AndRC2_40"
    };
    private static final String[] SALT_GENERATORS = {
            "org.jasypt.salt.RandomSaltGenerator",
            "org.jasypt.salt.ZeroSaltGenerator"
    };
    private static final String[] IV_GENERATORS = {
            "org.jasypt.iv.RandomIvGenerator",
            "org.jasypt.iv.ZeroIvGenerator",
            "org.jasypt.iv.NoIvGenerator"
    };
    private static final String[] OUTPUT_TYPES = {"base64", "hexadecimal"};

    private final Project project;

    private final JComboBox<LanguageItem> languageCombo = new JComboBox<>();
    private final JComboBox<KeySourceItem> keySourceCombo = new JComboBox<>();
    private final JPasswordField passwordField = new JPasswordField(28);
    private final JBLabel passwordStateLabel = new JBLabel();
    private final JBTextArea sourceDescription = new JBTextArea();
    private final JTextField keyFileField = new JTextField(28);
    private final JTextField envVarField = new JTextField(28);
    private final JTextField systemPropertyField = new JTextField(28);
    private final JButton browseKeyFileButton = new JButton(JasyptBundle.message("settings.browse"));
    private final JComboBox<String> algorithmCombo = new JComboBox<>(ALGORITHMS);
    private final JSpinner iterationsSpinner = new JSpinner(
            new SpinnerNumberModel(1000, 1, 10_000_000, 1000)
    );
    private final JComboBox<String> saltGeneratorCombo = new JComboBox<>(SALT_GENERATORS);
    private final JComboBox<String> ivGeneratorCombo = new JComboBox<>(IV_GENERATORS);
    private final JComboBox<String> outputTypeCombo = new JComboBox<>(OUTPUT_TYPES);
    private final JTextField prefixField = new JTextField(12);
    private final JTextField suffixField = new JTextField(12);
    private final JCheckBox autoDetect = new JCheckBox(JasyptBundle.message("settings.autoDetect"));
    private final JCheckBox tryCommon = new JCheckBox(JasyptBundle.message("settings.tryCommon"));
    private final JCheckBox showInline = new JCheckBox(JasyptBundle.message("settings.showInline"));
    private final JCheckBox maskInline = new JCheckBox(JasyptBundle.message("settings.maskInline"));
    private final JSpinner maxInlineSpinner = new JSpinner(
            new SpinnerNumberModel(500, 1, 5000, 100)
    );
    private final JButton testButton = new JButton(JasyptBundle.message("settings.test"));
    private final JButton clearPasswordButton = new JButton(JasyptBundle.message("settings.clearPassword"));
    private final JBLabel testResultLabel = new JBLabel(" ");

    private @Nullable JComponent panel;

    public JasyptConfigurable(@NotNull Project project) {
        this.project = project;
        for (JasyptLanguage language : JasyptLanguage.values()) {
            languageCombo.addItem(new LanguageItem(language));
        }
        keySourceCombo.addItem(new KeySourceItem(KeySourceType.AUTO, "settings.keySource.auto"));
        keySourceCombo.addItem(new KeySourceItem(KeySourceType.IDE_PASSWORD_SAFE, "settings.keySource.passwordSafe"));
        keySourceCombo.addItem(new KeySourceItem(KeySourceType.PROJECT_CONFIG, "settings.keySource.projectConfig"));
        keySourceCombo.addItem(new KeySourceItem(KeySourceType.KEY_FILE, "settings.keySource.keyFile"));
        keySourceCombo.addItem(new KeySourceItem(KeySourceType.ENVIRONMENT_VARIABLE, "settings.keySource.env"));
        keySourceCombo.addItem(new KeySourceItem(KeySourceType.SYSTEM_PROPERTY, "settings.keySource.systemProperty"));

        algorithmCombo.setEditable(true);
        saltGeneratorCombo.setEditable(true);
        ivGeneratorCombo.setEditable(true);
        outputTypeCombo.setEditable(true);
        keySourceCombo.setMaximumRowCount(8);

        passwordField.setToolTipText(JasyptBundle.message("settings.keyPassword.hint"));
        styleHintLabel(passwordStateLabel);
        sourceDescription.setEditable(false);
        sourceDescription.setLineWrap(true);
        sourceDescription.setWrapStyleWord(true);
        sourceDescription.setOpaque(false);
        sourceDescription.setBorder(null);
        sourceDescription.setFocusable(false);
        sourceDescription.setColumns(48);
        sourceDescription.setRows(4);
        sourceDescription.setFont(sourceDescription.getFont().deriveFont(
                Font.PLAIN,
                sourceDescription.getFont().getSize2D() - 1f
        ));
        sourceDescription.setForeground(JBColor.GRAY);
        styleHintLabel(testResultLabel);

        testButton.addActionListener(event -> runTest());
        clearPasswordButton.addActionListener(event -> clearSavedPassword());
        browseKeyFileButton.addActionListener(event -> browseKeyFile());
        keySourceCombo.addActionListener(event -> updateSourceFields());
        reset();
    }

    @Override
    public @NotNull String getDisplayName() {
        return JasyptBundle.message("settings.title");
    }

    @Override
    public @Nullable JComponent createComponent() {
        if (panel == null) {
            panel = buildPanel();
        }
        return panel;
    }

    @Override
    public boolean isModified() {
        if (selectedLanguage() != JasyptGlobalSettings.getInstance().getLanguage()) {
            return true;
        }
        JasyptProjectSettings settings = JasyptProjectSettings.getInstance(project);
        if (selectedSource() != settings.getKeySource()) {
            return true;
        }
        if (passwordField.getPassword().length > 0) {
            return true;
        }
        if (!keyFileField.getText().trim().equals(settings.getKeyFilePath())) {
            return true;
        }
        if (!envVarField.getText().trim().equals(settings.getEnvVarName())) {
            return true;
        }
        if (!systemPropertyField.getText().trim().equals(settings.getSystemPropertyName())) {
            return true;
        }
        if (!currentCrypto().sameCryptoParameters(settings.getCryptoDefaults())) {
            return true;
        }
        if (autoDetect.isSelected() != settings.isAutoDetectCryptoParameters()) {
            return true;
        }
        if (showInline.isSelected() != settings.isShowInlineHints()) {
            return true;
        }
        if (maskInline.isSelected() != settings.isMaskInlineValues()) {
            return true;
        }
        return ((Number) maxInlineSpinner.getValue()).intValue() != settings.getMaxInlineHints();
    }

    @Override
    public void apply() throws ConfigurationException {
        KeySourceType source = selectedSource();
        String keyFilePath = keyFileField.getText().trim();
        if (source == KeySourceType.KEY_FILE) {
            validateKeyFile(keyFilePath);
        }

        JasyptProjectSettings settings = JasyptProjectSettings.getInstance(project);
        settings.setKeySource(source);
        settings.setKeyFilePath(keyFilePath);
        settings.setEnvVarName(envVarField.getText());
        settings.setSystemPropertyName(systemPropertyField.getText());
        settings.setCryptoDefaults(currentCrypto(), autoDetect.isSelected());
        settings.setShowInlineHints(showInline.isSelected());
        settings.setMaskInlineValues(maskInline.isSelected());
        settings.setMaxInlineHints(((Number) maxInlineSpinner.getValue()).intValue());
        settings.touch();

        JasyptGlobalSettings globalSettings = JasyptGlobalSettings.getInstance();
        JasyptLanguage language = selectedLanguage();
        if (globalSettings.getLanguage() != language) {
            globalSettings.setLanguage(language);
            JasyptBundle.clearCache();
        }

        char[] password = passwordField.getPassword();
        if (password.length > 0) {
            try {
                new ProjectKeyStore(project).save(new String(password));
            } catch (IllegalStateException error) {
                throw new ConfigurationException(error.getMessage());
            } finally {
                java.util.Arrays.fill(password, '\0');
            }
            passwordField.setText("");
        }

        JasyptProjectService.getInstance(project).invalidateAll();
        updatePasswordState();
        testResultLabel.setText(" ");
    }

    @Override
    public void reset() {
        setSelectedLanguage(JasyptGlobalSettings.getInstance().getLanguage());

        JasyptProjectSettings settings = JasyptProjectSettings.getInstance(project);
        setSelectedSource(settings.getKeySource());
        passwordField.setText("");
        keyFileField.setText(settings.getKeyFilePath());
        envVarField.setText(settings.getEnvVarName());
        systemPropertyField.setText(settings.getSystemPropertyName());
        updateSourceFields();

        JasyptSettings crypto = settings.getCryptoDefaults();
        setComboValue(algorithmCombo, crypto.algorithm());
        iterationsSpinner.setValue(crypto.keyObtentionIterations());
        setComboValue(saltGeneratorCombo, crypto.saltGeneratorClassName());
        setComboValue(ivGeneratorCombo, crypto.ivGeneratorClassName());
        setComboValue(outputTypeCombo, crypto.stringOutputType());
        prefixField.setText(crypto.propertyPrefix());
        suffixField.setText(crypto.propertySuffix());
        tryCommon.setSelected(crypto.tryCommonAlgorithms());

        autoDetect.setSelected(settings.isAutoDetectCryptoParameters());
        showInline.setSelected(settings.isShowInlineHints());
        maskInline.setSelected(settings.isMaskInlineValues());
        maxInlineSpinner.setValue(settings.getMaxInlineHints());
        testResultLabel.setText(" ");
        testResultLabel.setForeground(JBColor.GRAY);
        updatePasswordState();
    }

    @Override
    public void disposeUIResources() {
        panel = null;
    }

    @NotNull JComponent buildPanel() {
        JPanel keyFilePanel = new JPanel(new BorderLayout(4, 0));
        keyFilePanel.add(keyFileField, BorderLayout.CENTER);
        keyFilePanel.add(browseKeyFileButton, BorderLayout.EAST);

        JPanel testButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        testButtons.add(testButton);
        testButtons.add(clearPasswordButton);

        FormBuilder builder = FormBuilder.createFormBuilder();
        builder.addComponent(new TitledSeparator(JasyptBundle.message("settings.languageGroup")));
        builder.addLabeledComponent(JasyptBundle.message("settings.language"), languageCombo);
        builder.addComponentToRightColumn(hintLabel("settings.language.hint"));
        builder.addVerticalGap(8);

        builder.addComponent(new TitledSeparator(JasyptBundle.message("settings.keyGroup")));
        builder.addLabeledComponent(JasyptBundle.message("settings.keySource"), keySourceCombo);
        builder.addComponentToRightColumn(sourceDescription, JBUI.scale(2));
        builder.addLabeledComponent(JasyptBundle.message("settings.keyPassword"), passwordField);
        builder.addComponentToRightColumn(hintLabel("settings.keyPassword.hint"));
        builder.addComponentToRightColumn(passwordStateLabel, JBUI.scale(2));
        builder.addVerticalGap(4);
        builder.addLabeledComponent(JasyptBundle.message("settings.keyFile"), keyFilePanel);
        builder.addComponentToRightColumn(hintLabel("settings.keyFile.hint"));
        builder.addLabeledComponent(JasyptBundle.message("settings.envVar"), envVarField);
        builder.addComponentToRightColumn(hintLabel("settings.envVar.hint"));
        builder.addLabeledComponent(JasyptBundle.message("settings.systemProperty"), systemPropertyField);
        builder.addComponentToRightColumn(hintLabel("settings.systemProperty.hint"));
        builder.addVerticalGap(4);
        builder.addComponent(testButtons);
        builder.addComponent(testResultLabel);

        builder.addComponent(new TitledSeparator(JasyptBundle.message("settings.cryptoGroup")));
        builder.addLabeledComponent(JasyptBundle.message("settings.algorithm"), algorithmCombo);
        builder.addLabeledComponent(JasyptBundle.message("settings.iterations"), iterationsSpinner);
        builder.addLabeledComponent(JasyptBundle.message("settings.saltGenerator"), saltGeneratorCombo);
        builder.addLabeledComponent(JasyptBundle.message("settings.ivGenerator"), ivGeneratorCombo);
        builder.addLabeledComponent(JasyptBundle.message("settings.outputType"), outputTypeCombo);
        builder.addLabeledComponent(JasyptBundle.message("settings.prefix"), prefixField);
        builder.addLabeledComponent(JasyptBundle.message("settings.suffix"), suffixField);
        builder.addComponent(autoDetect);
        builder.addComponent(tryCommon);

        builder.addComponent(new TitledSeparator(JasyptBundle.message("settings.inlineGroup")));
        builder.addComponent(showInline);
        builder.addComponent(checkboxHint("settings.showInline.hint"));
        builder.addComponent(maskInline);
        builder.addComponent(checkboxHint("settings.maskInline.hint"));
        builder.addLabeledComponent(JasyptBundle.message("settings.maxInlineHints"), maxInlineSpinner);

        JPanel result = builder.getPanel();
        result.setBorder(JBUI.Borders.empty(8));
        return result;
    }

    private void updateSourceFields() {
        KeySourceType source = selectedSource();
        sourceDescription.setText(JasyptBundle.message(sourceDetailKey(source)));

        boolean passwordUsed = source == KeySourceType.AUTO || source == KeySourceType.IDE_PASSWORD_SAFE;
        if (!passwordUsed) {
            passwordField.setText("");
        }
        passwordField.setEnabled(passwordUsed);

        boolean keyFileUsed = source == KeySourceType.AUTO || source == KeySourceType.KEY_FILE;
        keyFileField.setEnabled(keyFileUsed);
        browseKeyFileButton.setEnabled(keyFileUsed);

        envVarField.setEnabled(source == KeySourceType.AUTO
                || source == KeySourceType.ENVIRONMENT_VARIABLE);
        systemPropertyField.setEnabled(source == KeySourceType.AUTO
                || source == KeySourceType.SYSTEM_PROPERTY);
    }

    private static @NotNull String sourceDetailKey(@NotNull KeySourceType source) {
        return switch (source) {
            case AUTO -> "settings.keySource.auto.detail";
            case PROJECT_CONFIG -> "settings.keySource.projectConfig.detail";
            case IDE_PASSWORD_SAFE -> "settings.keySource.passwordSafe.detail";
            case KEY_FILE -> "settings.keySource.keyFile.detail";
            case ENVIRONMENT_VARIABLE -> "settings.keySource.env.detail";
            case SYSTEM_PROPERTY -> "settings.keySource.systemProperty.detail";
        };
    }

    private static @NotNull JBLabel hintLabel(@NotNull String key) {
        JBLabel label = new JBLabel(JasyptBundle.message(key));
        styleHintLabel(label);
        return label;
    }

    private static @NotNull JBLabel checkboxHint(@NotNull String key) {
        JBLabel label = hintLabel(key);
        label.setBorder(JBUI.Borders.emptyLeft(JBUI.scale(24)));
        return label;
    }

    private static void styleHintLabel(@NotNull JBLabel label) {
        label.setFont(label.getFont().deriveFont(Font.PLAIN, label.getFont().getSize2D() - 1f));
        label.setForeground(JBColor.GRAY);
    }

    private void browseKeyFile() {
        VirtualFile selected = FileChooser.chooseFile(
                FileChooserDescriptorFactory.createSingleFileDescriptor(),
                project,
                null
        );
        if (selected != null) {
            keyFileField.setText(selected.getPath());
        }
    }

    private void validateKeyFile(@NotNull String configured) throws ConfigurationException {
        if (configured.isEmpty()) {
            throw new ConfigurationException(JasyptBundle.message("settings.invalidKeyFile", configured));
        }
        Path path = resolvePath(configured);
        if (!Files.isRegularFile(path)) {
            throw new ConfigurationException(JasyptBundle.message("settings.invalidKeyFile", path));
        }
    }

    private void runTest() {
        TestRequest request = new TestRequest(
                selectedSource(),
                new String(passwordField.getPassword()),
                keyFileField.getText().trim(),
                envVarField.getText().trim(),
                systemPropertyField.getText().trim(),
                currentCrypto(),
                autoDetect.isSelected()
        );
        testButton.setEnabled(false);
        testResultLabel.setForeground(JBColor.GRAY);
        testResultLabel.setText(JasyptBundle.message("settings.testRunning"));

        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            boolean ok;
            String message;
            try {
                String password = resolveTestPassword(request);
                if (password == null || password.isBlank()) {
                    throw new CryptoException(JasyptBundle.message("action.noKey"));
                }
                JasyptSettings settings = request.autoDetect()
                        ? request.crypto().withOverrides(testOverrides(request))
                        : request.crypto();
                JasyptCipher cipher = new JasyptCipher(settings, password);
                cipher.testRoundTrip();

                String sample = firstEncryptedValue();
                if (sample == null) {
                    message = JasyptBundle.message("settings.testRoundTripOk");
                } else {
                    DecryptResult result = cipher.decrypt(sample);
                    if (!result.success()) {
                        throw new CryptoException(result.error());
                    }
                    String plain = result.plainText() == null ? "" : result.plainText();
                    plain = plain.replace('\r', ' ').replace('\n', ' ');
                    if (plain.length() > 120) {
                        plain = plain.substring(0, 120) + "…";
                    }
                    message = JasyptBundle.message("settings.testOk", plain);
                }
                ok = true;
            } catch (Throwable error) {
                String detail = error.getMessage();
                if (detail == null || detail.isBlank()) {
                    detail = error.getClass().getSimpleName();
                }
                message = JasyptBundle.message("settings.testFailed", detail);
                ok = false;
            }

            boolean success = ok;
            String resultMessage = message;
            ApplicationManager.getApplication().invokeLater(() -> {
                if (project.isDisposed()) {
                    return;
                }
                testButton.setEnabled(true);
                testResultLabel.setForeground(success ? new JBColor(0x1A7F37, 0x6CCB8C) : JBColor.RED);
                testResultLabel.setText(resultMessage);
            });
        });
    }

    private @Nullable String firstEncryptedValue() {
        try {
            ScanSnapshot snapshot = JasyptProjectService.getInstance(project).scanAll(null);
            for (ScanSnapshot.ScannedFile file : snapshot.files()) {
                for (ScanSnapshot.ScannedEntry entry : file.entries()) {
                    EncryptedEntry item = entry.entry();
                    if (!item.cipherText().isBlank()) {
                        return item.cipherText();
                    }
                }
            }
            return null;
        } catch (Throwable ignore) {
            return null;
        }
    }

    private @Nullable String resolveTestPassword(@NotNull TestRequest request) {
        if (!request.typedPassword().isEmpty()) {
            return request.typedPassword();
        }
        return switch (request.source()) {
            case PROJECT_CONFIG -> ProjectConfigReader.read(project).password();
            case IDE_PASSWORD_SAFE -> savedPassword();
            case KEY_FILE -> {
                KeyFileParser.ParsedKey parsed = readKeyFile(request.keyFilePath());
                yield parsed == null ? null : parsed.password();
            }
            case ENVIRONMENT_VARIABLE -> environmentPassword(request.envVarName());
            case SYSTEM_PROPERTY -> systemPropertyPassword(request.systemPropertyName());
            case AUTO -> {
                String saved = savedPassword();
                yield saved != null ? saved : autoPassword(request);
            }
        };
    }

    private @Nullable String savedPassword() {
        String saved = new ProjectKeyStore(project).read();
        return saved == null || saved.isBlank() ? null : saved;
    }

    private @Nullable String autoPassword(@NotNull TestRequest request) {
        ProjectConfigReader.Result fromProject = ProjectConfigReader.read(project);
        if (fromProject.available()) {
            return fromProject.password();
        }
        KeyFileParser.ParsedKey fromKeyFile = readKeyFile(request.keyFilePath());
        if (fromKeyFile != null) {
            return fromKeyFile.password();
        }
        String environment = environmentPassword(request.envVarName());
        if (environment != null && !environment.isBlank()) {
            return environment;
        }
        return systemPropertyPassword(request.systemPropertyName());
    }

    private @NotNull CryptoOverrides testOverrides(@NotNull TestRequest request) {
        return switch (request.source()) {
            case PROJECT_CONFIG -> ProjectConfigReader.read(project).overrides();
            case KEY_FILE -> {
                KeyFileParser.ParsedKey parsed = readKeyFile(request.keyFilePath());
                yield parsed == null ? CryptoOverrides.empty() : parsed.overrides();
            }
            case ENVIRONMENT_VARIABLE -> KeyResolver.environmentOverrides();
            case SYSTEM_PROPERTY -> KeyResolver.systemPropertyOverrides();
            case AUTO -> autoOverrides(request);
            case IDE_PASSWORD_SAFE -> CryptoOverrides.empty();
        };
    }

    private @NotNull CryptoOverrides autoOverrides(@NotNull TestRequest request) {
        ProjectConfigReader.Result fromProject = ProjectConfigReader.read(project);
        if (fromProject.available()) {
            return fromProject.overrides();
        }
        KeyFileParser.ParsedKey fromKeyFile = readKeyFile(request.keyFilePath());
        if (fromKeyFile != null) {
            return fromKeyFile.overrides();
        }
        String environment = environmentPassword(request.envVarName());
        if (environment != null && !environment.isBlank()) {
            return KeyResolver.environmentOverrides();
        }
        return KeyResolver.systemPropertyOverrides();
    }

    private @Nullable KeyFileParser.ParsedKey readKeyFile(@NotNull String configured) {
        if (configured.isBlank()) {
            return null;
        }
        try {
            return KeyFileParser.read(resolvePath(configured));
        } catch (Throwable ignore) {
            return null;
        }
    }

    private static @Nullable String environmentPassword(@NotNull String configuredName) {
        String name = configuredName.isBlank() ? "JASYPT_ENCRYPTOR_PASSWORD" : configuredName;
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            value = System.getenv("JASYPT_ENCRYPTOR_PASSWORD");
        }
        return value;
    }

    private static @Nullable String systemPropertyPassword(@NotNull String configuredName) {
        String name = configuredName.isBlank() ? "jasypt.encryptor.password" : configuredName;
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            value = System.getProperty("jasypt.encryptor.password");
        }
        return value;
    }

    private @NotNull Path resolvePath(@NotNull String configured) {
        Path path = Path.of(configured.trim());
        if (!path.isAbsolute() && project.getBasePath() != null) {
            path = Path.of(project.getBasePath()).resolve(path);
        }
        return path.normalize();
    }

    private void clearSavedPassword() {
        new ProjectKeyStore(project).clear();
        passwordField.setText("");
        updatePasswordState();
        testResultLabel.setForeground(JBColor.GRAY);
        testResultLabel.setText(JasyptBundle.message("settings.passwordCleared"));
        JasyptProjectService.getInstance(project).invalidateAll();
    }

    private void updatePasswordState() {
        String saved = new ProjectKeyStore(project).read();
        boolean hasSaved = saved != null && !saved.isBlank();
        passwordStateLabel.setForeground(hasSaved ? new JBColor(0x1A7F37, 0x6CCB8C) : JBColor.GRAY);
        passwordStateLabel.setText(JasyptBundle.message(
                hasSaved ? "settings.passwordSaved" : "settings.passwordNotSaved"
        ));
    }

    private @NotNull JasyptSettings currentCrypto() {
        Object iterations = iterationsSpinner.getValue();
        int iterationCount = iterations instanceof Number number ? number.intValue() : 1000;
        return new JasyptSettings(
                comboText(algorithmCombo),
                iterationCount,
                comboText(saltGeneratorCombo),
                comboText(ivGeneratorCombo),
                comboText(outputTypeCombo),
                prefixField.getText(),
                suffixField.getText(),
                tryCommon.isSelected()
        );
    }

    private static @NotNull String comboText(@NotNull JComboBox<String> combo) {
        Object editorValue = combo.isEditable() ? combo.getEditor().getItem() : combo.getSelectedItem();
        if (editorValue != null) {
            return editorValue.toString();
        }
        Object selected = combo.getSelectedItem();
        return selected == null ? "" : selected.toString();
    }

    private static void setComboValue(@NotNull JComboBox<String> combo, @NotNull String value) {
        if (combo.isEditable()) {
            combo.getEditor().setItem(value);
        }
        combo.setSelectedItem(value);
    }

    private @NotNull KeySourceType selectedSource() {
        Object selected = keySourceCombo.getSelectedItem();
        return selected instanceof KeySourceItem item ? item.type() : KeySourceType.AUTO;
    }

    private @NotNull JasyptLanguage selectedLanguage() {
        Object selected = languageCombo.getSelectedItem();
        return selected instanceof LanguageItem item ? item.language() : JasyptLanguage.FOLLOW_IDE;
    }

    private void setSelectedLanguage(@NotNull JasyptLanguage language) {
        for (int index = 0; index < languageCombo.getItemCount(); index++) {
            LanguageItem item = languageCombo.getItemAt(index);
            if (item.language() == language) {
                languageCombo.setSelectedIndex(index);
                return;
            }
        }
        languageCombo.setSelectedIndex(0);
    }

    private void setSelectedSource(@NotNull KeySourceType type) {
        for (int index = 0; index < keySourceCombo.getItemCount(); index++) {
            KeySourceItem item = keySourceCombo.getItemAt(index);
            if (item.type() == type) {
                keySourceCombo.setSelectedIndex(index);
                return;
            }
        }
        keySourceCombo.setSelectedIndex(0);
    }

    private record KeySourceItem(@NotNull KeySourceType type, @NotNull String labelKey) {
        @Override
        public String toString() {
            return JasyptBundle.message(labelKey);
        }
    }

    private record LanguageItem(@NotNull JasyptLanguage language) {
        @Override
        public String toString() {
            return JasyptBundle.message(language.labelKey());
        }
    }

    private record TestRequest(
            @NotNull KeySourceType source,
            @NotNull String typedPassword,
            @NotNull String keyFilePath,
            @NotNull String envVarName,
            @NotNull String systemPropertyName,
            @NotNull JasyptSettings crypto,
            boolean autoDetect
    ) {
    }
}
