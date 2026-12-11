package com.jasyptview.editor;

import com.intellij.codeInsight.hints.ImmediateConfigurable;
import com.intellij.codeInsight.hints.InlayGroup;
import com.intellij.codeInsight.hints.InlayHintsCollector;
import com.intellij.codeInsight.hints.InlayHintsProvider;
import com.intellij.codeInsight.hints.InlayHintsSink;
import com.intellij.codeInsight.hints.InlayPresentationFactory;
import com.intellij.codeInsight.hints.NoSettings;
import com.intellij.codeInsight.hints.SettingsKey;
import com.intellij.codeInsight.hints.presentation.InlayPresentation;
import com.intellij.codeInsight.hints.presentation.PresentationFactory;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.jasyptview.JasyptBundle;
import com.jasyptview.core.DecryptResult;
import com.jasyptview.core.JasyptSettings;
import com.jasyptview.scan.EncryptedEntry;
import com.jasyptview.service.JasyptProjectService;
import com.jasyptview.settings.JasyptProjectSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Point;
import java.awt.event.MouseEvent;
import java.awt.datatransfer.StringSelection;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Renders decrypted values as inlay hints. Source files are only read; the only
 * interactive action is copying the plaintext to the clipboard.
 */
public final class JasyptInlayHintsProvider implements InlayHintsProvider<NoSettings> {
    private static final String SETTINGS_KEY = "jasyptview.inlay";
    private static final int MAX_INLINE_TEXT = 160;
    private static final int MAX_TOOLTIP_TEXT = 2000;

    @Override
    public @NotNull InlayHintsCollector getCollectorFor(
            @NotNull PsiFile file,
            @NotNull Editor editor,
            @NotNull NoSettings settings,
            @NotNull InlayHintsSink sink
    ) {
        Project project = file.getProject();
        JasyptProjectSettings viewSettings = JasyptProjectSettings.getInstance(project);
        if (!viewSettings.isShowInlineHints()) {
            return (element, currentEditor, currentSink) -> false;
        }

        AtomicBoolean collected = new AtomicBoolean();
        return (element, currentEditor, currentSink) -> {
            if (!collected.compareAndSet(false, true)) {
                return false;
            }
            PsiFile containingFile = element.getContainingFile();
            if (containingFile == null) {
                containingFile = file;
            }
            addHints(project, containingFile, currentEditor, currentSink);
            return false;
        };
    }

    @Override
    public @NotNull NoSettings createSettings() {
        return new NoSettings();
    }

    @Override
    public @NotNull String getName() {
        return JasyptBundle.message("inlay.name");
    }

    @Override
    public @NotNull SettingsKey<NoSettings> getKey() {
        return new SettingsKey<>(SETTINGS_KEY);
    }

    @Override
    public @NotNull InlayGroup getGroup() {
        return InlayGroup.OTHER_GROUP;
    }

    @Override
    public @NotNull String getPreviewText() {
        return JasyptBundle.message("inlay.preview");
    }

    @Override
    public @Nullable ImmediateConfigurable createConfigurable(@NotNull NoSettings settings) {
        return null;
    }

    @Override
    public boolean isVisibleInSettings() {
        return false;
    }

    private static void addHints(
            @NotNull Project project,
            @NotNull PsiFile file,
            @NotNull Editor editor,
            @NotNull InlayHintsSink sink
    ) {
        JasyptProjectSettings viewSettings = JasyptProjectSettings.getInstance(project);
        JasyptProjectService service = JasyptProjectService.getInstance(project);
        JasyptProjectService.EffectiveConfig config = service.getEffectiveConfig();
        JasyptSettings crypto = config.settings();

        String prefix = crypto.propertyPrefix();
        String text = file.getText();
        if (text.isEmpty() || !text.contains(prefix)) {
            return;
        }

        String path = file.getVirtualFile() == null ? file.getName() : file.getVirtualFile().getPath();
        VirtualFile virtualFile = file.getVirtualFile();
        List<EncryptedEntry> entries = virtualFile == null
                ? com.jasyptview.scan.EncryptedScanner.scan(text, path, path, crypto)
                : service.scanFile(virtualFile, crypto);
        if (entries.isEmpty()) {
            return;
        }

        PresentationFactory factory = new PresentationFactory(editor);
        int limit = Math.min(entries.size(), viewSettings.getMaxInlineHints());
        boolean mask = viewSettings.isMaskInlineValues();

        for (int index = 0; index < limit; index++) {
            EncryptedEntry entry = entries.get(index);
            DecryptResult result = config.keyAvailable()
                    ? service.decrypt(entry.cipherText())
                    : DecryptResult.failure(JasyptBundle.message("inlay.noKey"));
            String inline = inlineText(result, mask, config.keyAvailable());
            String tooltip = tooltip(entry, result, config);
            if (mask) {
                tooltip = tooltip + "\n" + JasyptBundle.message("inlay.tooltip.masked");
            }

            InlayPresentation presentation = factory.smallText(inline);
            presentation = factory.roundWithBackground(presentation);
            presentation = factory.withTooltip(tooltip, presentation);
            if (result.success() && result.plainText() != null) {
                String plain = result.plainText();
                presentation = factory.mouseHandling(
                        presentation,
                        (event, point) -> copyAndConfirm(factory, event, plain),
                        new InlayPresentationFactory.HoverListener() {
                            @Override
                            public void onHover(@NotNull MouseEvent event, @NotNull Point point) {
                                // Tooltip already describes the value.
                            }

                            @Override
                            public void onHoverFinished() {
                            }
                        }
                );
            }
            sink.addInlineElement(entry.tokenEndOffset(), true, presentation, false);
        }
    }

    private static void copyAndConfirm(
            @NotNull PresentationFactory factory,
            @NotNull MouseEvent event,
            @NotNull String plainText
    ) {
        java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(plainText), null);
        factory.showTooltip(event, JasyptBundle.message("inlay.copied"));
    }

    private static @NotNull String inlineText(@NotNull DecryptResult result, boolean mask, boolean keyAvailable) {
        if (!result.success()) {
            return "→ ⚠ " + JasyptBundle.message(keyAvailable ? "inlay.failed" : "inlay.noKey");
        }
        if (mask) {
            return "→ " + JasyptBundle.message("inlay.masked");
        }
        String plain = result.plainText() == null ? "" : result.plainText();
        plain = plain.replace("\r", "").replace("\n", "⏎");
        if (plain.length() > MAX_INLINE_TEXT) {
            plain = plain.substring(0, MAX_INLINE_TEXT) + "…";
        }
        return "→ " + plain;
    }

    private static @NotNull String tooltip(
            @NotNull EncryptedEntry entry,
            @NotNull DecryptResult result,
            @NotNull JasyptProjectService.EffectiveConfig config
    ) {
        StringBuilder tooltip = new StringBuilder(256);
        tooltip.append(JasyptBundle.message("inlay.tooltip.key", entry.keyPath()));
        if (!config.keySource().isBlank()) {
            tooltip.append('\n').append(JasyptBundle.message("inlay.tooltip.source", config.keySource()));
        }
        if (config.settings().algorithm() != null) {
            tooltip.append('\n').append(JasyptBundle.message(
                    "inlay.tooltip.algorithm",
                    result.algorithm() == null ? config.settings().algorithm() : result.algorithm()
            ));
        }
        if (result.success()) {
            String plain = result.plainText() == null ? "" : result.plainText();
            if (plain.length() > MAX_TOOLTIP_TEXT) {
                plain = plain.substring(0, MAX_TOOLTIP_TEXT) + "…";
            }
            tooltip.append("\n\n").append(plain);
            tooltip.append('\n').append(JasyptBundle.message("inlay.copyHint"));
        } else if (result.error() != null) {
            String error = result.error();
            if (error.length() > MAX_TOOLTIP_TEXT) {
                error = error.substring(0, MAX_TOOLTIP_TEXT) + "…";
            }
            tooltip.append('\n').append(JasyptBundle.message("inlay.tooltip.error", error));
        }
        return tooltip.toString();
    }

    @Override
    public @NotNull String getDescription() {
        return getName();
    }

    @Override
    public @Nullable String getCaseDescription(@NotNull ImmediateConfigurable.Case aCase) {
        return null;
    }
}
