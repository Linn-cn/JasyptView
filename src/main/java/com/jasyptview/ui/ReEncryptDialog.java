package com.jasyptview.ui;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.JBColor;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.table.JBTable;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBUI;
import com.jasyptview.JasyptBundle;
import com.jasyptview.core.DecryptResult;
import com.jasyptview.core.JasyptCipher;
import com.jasyptview.service.JasyptProjectService;
import com.jasyptview.service.ScanSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTable;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Preview-first bulk re-encryption. Writes are grouped per document and applied
 * in descending offset order inside a single undoable write command.
 */
public final class ReEncryptDialog extends DialogWrapper {
    private final Project project;
    private final ScanSnapshot snapshot;
    private final List<PreviewRow> rows = new ArrayList<>();
    private final PreviewTableModel tableModel = new PreviewTableModel();
    private final JBTable table;
    private final JPasswordField newPassword = new JPasswordField(24);
    private final JPasswordField confirmPassword = new JPasswordField(24);
    private final JBLabel statusLabel = new JBLabel(" ");
    private final JButton previewButton = new JButton(JasyptBundle.message("reencrypt.preview"));
    private final JButton selectAllButton = new JButton(JasyptBundle.message("reencrypt.selectAll"));
    private final JButton selectNoneButton = new JButton(JasyptBundle.message("reencrypt.selectNone"));
    private final AtomicLong previewGeneration = new AtomicLong();

    private boolean initialized;
    private @Nullable String previewPassword;

    public ReEncryptDialog(@NotNull Project project, @NotNull ScanSnapshot snapshot) {
        super(project, true);
        this.project = project;
        this.snapshot = snapshot;

        for (ScanSnapshot.ScannedFile file : snapshot.files()) {
            for (ScanSnapshot.ScannedEntry entry : file.entries()) {
                rows.add(new PreviewRow(file, entry));
            }
        }

        table = createTable();
        previewButton.addActionListener(event -> generatePreview());
        selectAllButton.addActionListener(event -> selectAll(true));
        selectNoneButton.addActionListener(event -> selectAll(false));
        newPassword.getDocument().addDocumentListener(new PasswordListener());
        confirmPassword.getDocument().addDocumentListener(new PasswordListener());
        statusLabel.setForeground(JBColor.GRAY);
        statusLabel.setText(snapshot.config().keyAvailable()
                ? JasyptBundle.message("reencrypt.oldKey", snapshot.config().keySource())
                : JasyptBundle.message("reencrypt.noKey"));
        if (!snapshot.config().keyAvailable()) {
            statusLabel.setForeground(JBColor.RED);
            previewButton.setEnabled(false);
        }

        init();
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        FormBuilder form = FormBuilder.createFormBuilder()
                .addLabeledComponent(JasyptBundle.message("reencrypt.newPassword"), newPassword)
                .addLabeledComponent(JasyptBundle.message("reencrypt.confirmPassword"), confirmPassword);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        buttons.add(previewButton);
        buttons.add(selectAllButton);
        buttons.add(selectNoneButton);

        JPanel bottom = new JPanel(new BorderLayout(8, 0));
        bottom.add(buttons, BorderLayout.WEST);
        bottom.add(statusLabel, BorderLayout.CENTER);

        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBorder(JBUI.Borders.empty(6));
        root.add(form.getPanel(), BorderLayout.NORTH);
        root.add(new JBScrollPane(table), BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        root.setPreferredSize(new Dimension(1040, 580));
        return root;
    }

    @Override
    protected void init() {
        super.init();
        setTitle(JasyptBundle.message("reencrypt.title"));
        setResizable(true);
        setOKButtonText(JasyptBundle.message("reencrypt.apply"));
        setCancelButtonText(JasyptBundle.message("reencrypt.cancel"));
        getOKAction().setEnabled(false);
        initialized = true;
    }

    @Override
    protected @Nullable String getDimensionServiceKey() {
        return "com.jasyptview.reencrypt.dialog";
    }

    @Override
    public @NotNull JComponent getPreferredFocusedComponent() {
        return newPassword;
    }

    private @NotNull JBTable createTable() {
        JBTable result = new JBTable(tableModel) {
            @Override
            public String getToolTipText(java.awt.event.MouseEvent event) {
                int viewRow = rowAtPoint(event.getPoint());
                int viewColumn = columnAtPoint(event.getPoint());
                if (viewRow < 0 || viewColumn < 0) {
                    return null;
                }
                int modelRow = convertRowIndexToModel(viewRow);
                int modelColumn = convertColumnIndexToModel(viewColumn);
                if (modelRow < 0 || modelRow >= rows.size()) {
                    return null;
                }
                PreviewRow row = rows.get(modelRow);
                if (modelColumn == 3) {
                    return row.entry.entry().cipherText();
                }
                if (modelColumn == 4) {
                    return row.newCipher;
                }
                if (modelColumn == 5) {
                    return row.error;
                }
                return null;
            }
        };
        result.setRowHeight(22);
        result.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        result.setFillsViewportHeight(true);
        result.getColumnModel().getColumn(0).setPreferredWidth(46);
        result.getColumnModel().getColumn(0).setMaxWidth(56);
        result.getColumnModel().getColumn(1).setPreferredWidth(220);
        result.getColumnModel().getColumn(2).setPreferredWidth(190);
        result.getColumnModel().getColumn(3).setPreferredWidth(300);
        result.getColumnModel().getColumn(4).setPreferredWidth(300);
        result.getColumnModel().getColumn(5).setPreferredWidth(90);
        return result;
    }

    private void generatePreview() {
        String password = new String(newPassword.getPassword());
        String confirmation = new String(confirmPassword.getPassword());
        if (password.isBlank()) {
            showValidationError(JasyptBundle.message("reencrypt.empty"));
            return;
        }
        if (!password.equals(confirmation)) {
            showValidationError(JasyptBundle.message("reencrypt.mismatch"));
            return;
        }
        if (!snapshot.config().keyAvailable()) {
            showValidationError(JasyptBundle.message("reencrypt.noKey"));
            return;
        }

        long generation = previewGeneration.incrementAndGet();
        previewButton.setEnabled(false);
        getOKAction().setEnabled(false);
        previewPassword = null;
        statusLabel.setForeground(JBColor.GRAY);
        statusLabel.setText(JasyptBundle.message("reencrypt.generating"));

        List<PreviewRow> workRows = List.copyOf(rows);
        var crypto = snapshot.config().settings();
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            JasyptCipher newCipher;
            try {
                newCipher = new JasyptCipher(crypto, password);
                newCipher.testRoundTrip();
            } catch (Throwable error) {
                String detail = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (generation != previewGeneration.get() || project.isDisposed()) {
                        return;
                    }
                    previewButton.setEnabled(true);
                    showValidationError(JasyptBundle.message("settings.testFailed", detail));
                });
                return;
            }

            int ready = 0;
            int failed = 0;
            for (PreviewRow row : workRows) {
                DecryptResult old = row.entry.decrypt();
                if (!old.success() || old.plainText() == null) {
                    row.newCipher = null;
                    row.ready = false;
                    row.selected = false;
                    row.error = old.error() == null
                            ? JasyptBundle.message("reencrypt.decryptFailed")
                            : old.error();
                    failed++;
                    continue;
                }
                try {
                    row.newCipher = newCipher.encrypt(old.plainText(), old.algorithm());
                    row.ready = true;
                    row.selected = true;
                    row.error = null;
                    ready++;
                } catch (Throwable error) {
                    row.newCipher = null;
                    row.ready = false;
                    row.selected = false;
                    row.error = error.getMessage() == null
                            ? error.getClass().getSimpleName()
                            : error.getMessage();
                    failed++;
                }
            }

            int readyCount = ready;
            int failedCount = failed;
            ApplicationManager.getApplication().invokeLater(() -> {
                if (generation != previewGeneration.get() || project.isDisposed()) {
                    return;
                }
                previewButton.setEnabled(true);
                previewPassword = password;
                tableModel.fireTableDataChanged();
                statusLabel.setForeground(failedCount > 0 ? JBColor.RED : JBColor.GRAY);
                statusLabel.setText(JasyptBundle.message(
                        "reencrypt.previewReady",
                        readyCount,
                        failedCount
                ));
                getOKAction().setEnabled(readyCount > 0);
            });
        });
    }

    private void showValidationError(@NotNull String message) {
        statusLabel.setForeground(JBColor.RED);
        statusLabel.setText(message);
    }

    private void selectAll(boolean selected) {
        for (PreviewRow row : rows) {
            row.selected = selected && row.ready;
        }
        tableModel.fireTableDataChanged();
    }

    @Override
    protected void doOKAction() {
        String password = new String(newPassword.getPassword());
        String confirmation = new String(confirmPassword.getPassword());
        if (password.isBlank()) {
            showValidationError(JasyptBundle.message("reencrypt.empty"));
            return;
        }
        if (!password.equals(confirmation)) {
            showValidationError(JasyptBundle.message("reencrypt.mismatch"));
            return;
        }
        if (previewPassword == null || !previewPassword.equals(password)) {
            showValidationError(JasyptBundle.message("reencrypt.preview"));
            return;
        }

        List<PreviewRow> selected = rows.stream()
                .filter(row -> row.selected && row.ready && row.newCipher != null)
                .toList();
        if (selected.isEmpty()) {
            showValidationError(JasyptBundle.message("reencrypt.noSelection"));
            return;
        }

        long fileCount = selected.stream()
                .map(row -> row.file.virtualFile())
                .distinct()
                .count();
        int answer = Messages.showYesNoDialog(
                project,
                JasyptBundle.message("reencrypt.confirm", selected.size(), fileCount),
                JasyptBundle.message("reencrypt.confirmTitle"),
                Messages.getWarningIcon()
        );
        if (answer != Messages.YES) {
            return;
        }

        WriteResult result = writeBack(selected);
        JasyptProjectService.getInstance(project).invalidateAll();
        if (result.written == 0) {
            Messages.showErrorDialog(
                    project,
                    JasyptBundle.message("reencrypt.done", 0, result.failed),
                    JasyptBundle.message("reencrypt.title")
            );
            return;
        }
        Messages.showInfoMessage(
                project,
                JasyptBundle.message("reencrypt.done", result.written, result.failed),
                JasyptBundle.message("reencrypt.title")
        );
        super.doOKAction();
    }

    private @NotNull WriteResult writeBack(@NotNull List<PreviewRow> selected) {
        Map<VirtualFile, List<PreviewRow>> byFile = new LinkedHashMap<>();
        for (PreviewRow row : selected) {
            byFile.computeIfAbsent(row.file.virtualFile(), ignored -> new ArrayList<>()).add(row);
        }

        int[] counters = new int[2];
        WriteCommandAction.runWriteCommandAction(project, "Re-encrypt Jasypt values", null, () -> {
            FileDocumentManager documentManager = FileDocumentManager.getInstance();
            for (Map.Entry<VirtualFile, List<PreviewRow>> entry : byFile.entrySet()) {
                VirtualFile file = entry.getKey();
                if (!file.isValid()) {
                    counters[1] += entry.getValue().size();
                    continue;
                }
                Document document = documentManager.getDocument(file);
                if (document == null) {
                    counters[1] += entry.getValue().size();
                    continue;
                }
                List<PreviewRow> fileRows = new ArrayList<>(entry.getValue());
                fileRows.sort(Comparator.comparingInt(
                        (PreviewRow row) -> row.entry.entry().cipherStartOffset()
                ).reversed());
                String originalText = document.getText();

                for (PreviewRow row : fileRows) {
                    int start = row.entry.entry().cipherStartOffset();
                    int end = row.entry.entry().cipherEndOffset();
                    if (start < 0 || end > document.getTextLength() || start >= end) {
                        counters[1]++;
                        continue;
                    }
                    String expected = row.entry.entry().cipherText();
                    if (!originalText.substring(start, end).equals(expected)) {
                        row.error = JasyptBundle.message("reencrypt.changedFile");
                        counters[1]++;
                        continue;
                    }
                    String replacement = row.newCipher;
                    if (replacement == null) {
                        counters[1]++;
                        continue;
                    }
                    document.replaceString(start, end, replacement);
                    counters[0]++;
                }
                try {
                    documentManager.saveDocument(document);
                } catch (Throwable ignore) {
                    // The document stays modified; the user can still undo or save manually.
                }
            }
        });
        tableModel.fireTableDataChanged();
        return new WriteResult(counters[0], counters[1]);
    }

    private final class PasswordListener implements DocumentListener {
        @Override
        public void insertUpdate(DocumentEvent event) {
            resetPreview();
        }

        @Override
        public void removeUpdate(DocumentEvent event) {
            resetPreview();
        }

        @Override
        public void changedUpdate(DocumentEvent event) {
            resetPreview();
        }
    }

    private void resetPreview() {
        if (!initialized) {
            return;
        }
        previewGeneration.incrementAndGet();
        previewPassword = null;
        for (PreviewRow row : rows) {
            row.newCipher = null;
            row.ready = false;
            row.selected = false;
            row.error = null;
        }
        tableModel.fireTableDataChanged();
        getOKAction().setEnabled(false);
        statusLabel.setForeground(JBColor.GRAY);
        statusLabel.setText(snapshot.config().keyAvailable()
                ? JasyptBundle.message("reencrypt.oldKey", snapshot.config().keySource())
                : JasyptBundle.message("reencrypt.noKey"));
    }

    private final class PreviewTableModel extends AbstractTableModel {
        private static final String[] COLUMN_KEYS = {
                "reencrypt.column.select",
                "reencrypt.column.file",
                "reencrypt.column.key",
                "reencrypt.column.oldCipher",
                "reencrypt.column.newCipher",
                "reencrypt.column.status"
        };

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMN_KEYS.length;
        }

        @Override
        public @NotNull String getColumnName(int column) {
            return JasyptBundle.message(COLUMN_KEYS[column]);
        }

        @Override
        public @NotNull Class<?> getColumnClass(int columnIndex) {
            return columnIndex == 0 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int rowIndex, int columnIndex) {
            return columnIndex == 0 && rows.get(rowIndex).ready;
        }

        @Override
        public @NotNull Object getValueAt(int rowIndex, int columnIndex) {
            PreviewRow row = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> row.selected;
                case 1 -> row.file.relativePath();
                case 2 -> row.entry.entry().keyPath();
                case 3 -> row.entry.entry().cipherText();
                case 4 -> row.newCipher == null ? "" : row.newCipher;
                case 5 -> statusText(row);
                default -> "";
            };
        }

        @Override
        public void setValueAt(Object value, int rowIndex, int columnIndex) {
            if (columnIndex != 0) {
                return;
            }
            PreviewRow row = rows.get(rowIndex);
            if (!row.ready) {
                return;
            }
            row.selected = Boolean.TRUE.equals(value);
            fireTableRowsUpdated(rowIndex, rowIndex);
        }

        private @NotNull String statusText(@NotNull PreviewRow row) {
            if (row.error != null) {
                return JasyptBundle.message("reencrypt.status.failed");
            }
            if (row.ready) {
                return JasyptBundle.message("reencrypt.status.ok");
            }
            return JasyptBundle.message("reencrypt.status.pending");
        }
    }

    private static final class PreviewRow {
        private final ScanSnapshot.ScannedFile file;
        private final ScanSnapshot.ScannedEntry entry;
        private boolean selected;
        private boolean ready;
        private @Nullable String newCipher;
        private @Nullable String error;

        private PreviewRow(
                @NotNull ScanSnapshot.ScannedFile file,
                @NotNull ScanSnapshot.ScannedEntry entry
        ) {
            this.file = file;
            this.entry = entry;
        }
    }

    private record WriteResult(int written, int failed) {
    }
}
