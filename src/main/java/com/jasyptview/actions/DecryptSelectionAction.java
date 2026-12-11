package com.jasyptview.actions;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.ui.JBUI;
import com.jasyptview.JasyptBundle;
import com.jasyptview.core.DecryptResult;
import com.jasyptview.service.JasyptProjectService;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Action;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.datatransfer.StringSelection;

/**
 * Decrypts the selected ENC(...) token (or a bare ciphertext) and shows the
 * plaintext in a read-only dialog.
 */
public final class DecryptSelectionAction extends AnAction {
    public DecryptSelectionAction() {
        super(
                JasyptBundle.message("action.decrypt.title"),
                JasyptBundle.message("action.decrypt.description"),
                null
        );
    }

    @Override
    public void update(@NotNull AnActionEvent event) {
        Editor editor = event.getData(CommonDataKeys.EDITOR);
        event.getPresentation().setEnabledAndVisible(
                editor != null && editor.getSelectionModel().hasSelection()
        );
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent event) {
        Project project = event.getProject();
        Editor editor = event.getData(CommonDataKeys.EDITOR);
        if (project == null || editor == null) {
            return;
        }
        String selected = editor.getSelectionModel().getSelectedText();
        if (selected == null || selected.isBlank()) {
            notifyMessage(project, JasyptBundle.message("action.decrypt.noSelection"), NotificationType.WARNING);
            return;
        }

        JasyptProjectService service = JasyptProjectService.getInstance(project);
        String cipherText = extractCipherText(selected, service);
        DecryptResult result = service.decrypt(cipherText);
        if (!result.success() || result.plainText() == null) {
            String detail = result.error();
            if (detail == null || detail.isBlank()) {
                detail = JasyptBundle.message("action.noKey");
            }
            notifyMessage(project, detail, NotificationType.ERROR);
            return;
        }
        new DecryptResultDialog(project, result.plainText(), cipherText).show();
    }

    private static @NotNull String extractCipherText(
            @NotNull String selected,
            @NotNull JasyptProjectService service
    ) {
        String value = selected.trim();
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                value = value.substring(1, value.length() - 1).trim();
            }
        }
        String prefix = service.getEffectiveConfig().settings().propertyPrefix();
        String suffix = service.getEffectiveConfig().settings().propertySuffix();
        if (value.startsWith(prefix) && value.endsWith(suffix) && value.length() > prefix.length() + suffix.length()) {
            return value.substring(prefix.length(), value.length() - suffix.length()).trim();
        }
        int start = value.indexOf(prefix);
        if (start >= 0) {
            int end = value.lastIndexOf(suffix);
            if (end > start + prefix.length()) {
                return value.substring(start + prefix.length(), end).trim();
            }
        }
        return value;
    }

    private static void notifyMessage(
            @NotNull Project project,
            @NotNull String message,
            @NotNull NotificationType type
    ) {
        NotificationGroupManager.getInstance()
                .getNotificationGroup("JasyptView Notifications")
                .createNotification(message, type)
                .notify(project);
    }

    private static final class DecryptResultDialog extends DialogWrapper {
        private final String plainText;
        private final String cipherText;
        private final JTextArea area;

        private DecryptResultDialog(
                @NotNull Project project,
                @NotNull String plainText,
                @NotNull String cipherText
        ) {
            super(project, true);
            this.plainText = plainText;
            this.cipherText = cipherText;
            this.area = new JTextArea(plainText);
            this.area.setEditable(false);
            this.area.setLineWrap(true);
            this.area.setWrapStyleWord(false);
            init();
        }

        @Override
        protected @Nullable JComponent createCenterPanel() {
            JBScrollPane scroll = new JBScrollPane(area);
            scroll.setPreferredSize(new Dimension(680, 240));
            scroll.setBorder(JBUI.Borders.empty(4));

            JButton copy = new JButton(JasyptBundle.message("action.decrypt.copy"));
            copy.addActionListener(event -> CopyPasteManager.getInstance()
                    .setContents(new StringSelection(plainText)));
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            buttons.add(copy);

            JPanel root = new JPanel(new BorderLayout(0, 6));
            root.add(scroll, BorderLayout.CENTER);
            root.add(buttons, BorderLayout.SOUTH);
            root.setBorder(JBUI.Borders.empty(6));
            return root;
        }

        @Override
        protected @NotNull Action[] createActions() {
            return new Action[]{getOKAction()};
        }

        @Override
        protected void init() {
            super.init();
            setTitle(JasyptBundle.message("action.decrypt.resultTitle"));
            setResizable(true);
            setOKButtonText(JasyptBundle.message("action.close"));
        }

        @Override
        protected @Nullable String getDimensionServiceKey() {
            return "com.jasyptview.decrypt.result";
        }
    }
}
