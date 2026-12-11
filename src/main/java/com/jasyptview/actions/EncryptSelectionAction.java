package com.jasyptview.actions;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.jasyptview.JasyptBundle;
import com.jasyptview.core.JasyptSettings;
import com.jasyptview.service.JasyptProjectService;
import org.jetbrains.annotations.NotNull;

/**
 * Encrypts the current editor selection and replaces it with an ENC(...) token.
 */
public final class EncryptSelectionAction extends AnAction {
    public EncryptSelectionAction() {
        super(
                JasyptBundle.message("action.encrypt.title"),
                JasyptBundle.message("action.encrypt.description"),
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
        if (selected == null || selected.isEmpty()) {
            notifyMessage(project, JasyptBundle.message("action.encrypt.noSelection"), NotificationType.WARNING);
            return;
        }

        try {
            JasyptProjectService service = JasyptProjectService.getInstance(project);
            JasyptSettings settings = service.getEffectiveConfig().settings();
            String encrypted = service.encrypt(selected);
            String token = settings.propertyPrefix() + encrypted + settings.propertySuffix();
            int start = editor.getSelectionModel().getSelectionStart();
            int end = editor.getSelectionModel().getSelectionEnd();
            WriteCommandAction.runWriteCommandAction(project, "Encrypt Jasypt value", null, () -> {
                editor.getDocument().replaceString(start, end, token);
                editor.getSelectionModel().setSelection(start, start + token.length());
            });
            notifyMessage(project, JasyptBundle.message("action.encrypt.done"), NotificationType.INFORMATION);
        } catch (Throwable error) {
            String detail = error.getMessage();
            if (detail == null || detail.isBlank()) {
                detail = error.getClass().getSimpleName();
            }
            notifyMessage(project, detail, NotificationType.ERROR);
        }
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
}
