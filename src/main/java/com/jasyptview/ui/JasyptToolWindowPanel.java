package com.jasyptview.ui;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.JBColor;
import com.intellij.ui.JBSplitter;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextField;
import com.intellij.ui.table.JBTable;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import com.jasyptview.JasyptBundle;
import com.jasyptview.service.JasyptProjectService;
import com.jasyptview.service.ScanSnapshot;
import com.jasyptview.settings.JasyptConfigurable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.TableColumnModel;
import javax.swing.table.TableRowSorter;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Main tool window: file tree on the left, flat entry table on the right, and a
 * status bar showing the resolved key source.
 */
public final class JasyptToolWindowPanel extends JPanel implements Disposable {
    private final Project project;
    private final JasyptProjectService service;
    private final JasyptToolWindowPanel.InputListener inputListener = new InputListener();
    private final Runnable changeListener = this::refresh;

    private final EntryTableModel tableModel = new EntryTableModel();
    private final JBTable table;
    private final JTree tree = new JTree(new DefaultTreeModel(new DefaultMutableTreeNode()));
    private final JBTextField searchField = new JBTextField();
    private final JCheckBox showPlaintext = new JCheckBox();
    private final JBLabel statusLabel = new JBLabel();

    private volatile ScanSnapshot snapshot;
    private boolean disposed;

    public JasyptToolWindowPanel(@NotNull Project project) {
        super(new BorderLayout(0, 6));
        this.project = project;
        this.service = JasyptProjectService.getInstance(project);
        this.table = createTable();

        setBorder(JBUI.Borders.empty(6));
        add(createToolbar(), BorderLayout.NORTH);
        add(createCenter(), BorderLayout.CENTER);
        add(createStatusBar(), BorderLayout.SOUTH);

        tree.setRootVisible(true);
        tree.setShowsRootHandles(true);
        tree.setCellRenderer(new EntryTreeCellRenderer());
        tree.setBorder(JBUI.Borders.empty(2));
        tree.addTreeSelectionListener(event -> applyFilter());
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) {
                    openSelectedTreeEntry();
                }
            }
        });

        searchField.getEmptyText().setText(JasyptBundle.message("toolwindow.search"));
        searchField.getDocument().addDocumentListener(inputListener);

        showPlaintext.setSelected(true);
        showPlaintext.setText(JasyptBundle.message("toolwindow.showPlain"));
        showPlaintext.setToolTipText(JasyptBundle.message("toolwindow.showPlain.hint"));
        showPlaintext.addActionListener(event -> tableModel.setShowPlaintext(showPlaintext.isSelected()));

        service.addChangeListener(changeListener);
        refresh();
    }

    private @NotNull JComponent createToolbar() {
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.add(button("toolwindow.refresh", this::refresh));
        actions.add(button("toolwindow.reencrypt", this::openReEncryptDialog));
        actions.add(button("toolwindow.settings", this::openSettings));
        actions.add(showPlaintext);

        JPanel search = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        searchField.setPreferredSize(new Dimension(280, searchField.getPreferredSize().height));
        search.add(searchField);

        JPanel toolbar = new JPanel(new BorderLayout(6, 0));
        toolbar.add(actions, BorderLayout.WEST);
        toolbar.add(search, BorderLayout.EAST);
        return toolbar;
    }

    private @NotNull JComponent createCenter() {
        JScrollPane treeScroll = new JBScrollPane(tree);
        treeScroll.setMinimumSize(new Dimension(180, 120));
        treeScroll.setBackground(UIUtil.getPanelBackground());
        treeScroll.getViewport().setBackground(UIUtil.getPanelBackground());

        JScrollPane tableScroll = new JBScrollPane(table);
        tableScroll.setMinimumSize(new Dimension(320, 120));

        tree.setBackground(UIUtil.getPanelBackground());

        JBSplitter splitter = new JBSplitter(false, 0.22f);
        splitter.setFirstComponent(treeScroll);
        splitter.setSecondComponent(tableScroll);
        splitter.setDividerWidth(1);
        splitter.setShowDividerControls(false);
        splitter.setShowDividerIcon(false);
        splitter.setAndLoadSplitterProportionKey("jasyptview.toolwindow.splitter");
        splitter.setBackground(UIUtil.getPanelBackground());
        return splitter;
    }

    private @NotNull JComponent createStatusBar() {
        JPanel bottom = new JPanel(new BorderLayout(8, 0));
        statusLabel.setText(JasyptBundle.message("toolwindow.loading"));
        statusLabel.setForeground(JBColor.GRAY);
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN));

        JButton openSettings = new JButton(JasyptBundle.message("toolwindow.openSettings"));
        openSettings.setBorderPainted(false);
        openSettings.setContentAreaFilled(false);
        openSettings.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        openSettings.setForeground(JBColor.BLUE);
        openSettings.setFont(openSettings.getFont().deriveFont(Font.PLAIN, openSettings.getFont().getSize2D() - 1f));
        openSettings.addActionListener(event -> openSettings());

        bottom.add(statusLabel, BorderLayout.CENTER);
        bottom.add(openSettings, BorderLayout.EAST);
        return bottom;
    }

    private @NotNull JButton button(String key, @NotNull Runnable action) {
        JButton button = new JButton(JasyptBundle.message(key));
        button.addActionListener(event -> action.run());
        return button;
    }

    private @NotNull JBTable createTable() {
        JBTable result = new JBTable(tableModel) {
            @Override
            public String getToolTipText(MouseEvent event) {
                int viewRow = rowAtPoint(event.getPoint());
                int viewColumn = columnAtPoint(event.getPoint());
                if (viewRow < 0 || viewColumn < 0) {
                    return null;
                }
                int modelRow = convertRowIndexToModel(viewRow);
                int modelColumn = convertColumnIndexToModel(viewColumn);
                if (modelRow < 0 || modelRow >= tableModel.getRowCount()) {
                    return null;
                }
                Object value = tableModel.getValueAt(modelRow, modelColumn);
                return value == null ? null : value.toString();
            }
        };
        result.setAutoResizeMode(JBTable.AUTO_RESIZE_LAST_COLUMN);
        result.setRowHeight(22);
        result.setShowGrid(true);
        result.setFillsViewportHeight(true);
        result.setRowSorter(new TableRowSorter<>(tableModel));

        TableColumnModel columns = result.getColumnModel();
        columns.getColumn(0).setPreferredWidth(240);
        columns.getColumn(1).setPreferredWidth(220);
        columns.getColumn(2).setPreferredWidth(320);
        columns.getColumn(3).setPreferredWidth(220);
        columns.getColumn(4).setPreferredWidth(70);

        result.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && event.getButton() == MouseEvent.BUTTON1) {
                    openSelectedTableEntry();
                }
            }

            @Override
            public void mousePressed(MouseEvent event) {
                maybeShowPopup(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                maybeShowPopup(event);
            }
        });
        return result;
    }

    private void maybeShowPopup(@NotNull MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        int viewRow = table.rowAtPoint(event.getPoint());
        if (viewRow < 0) {
            return;
        }
        if (!table.isRowSelected(viewRow)) {
            table.setRowSelectionInterval(viewRow, viewRow);
        }
        EntryTableModel.Row row = selectedTableRow();
        if (row == null) {
            return;
        }
        boolean decrypted = row.entry().decrypt().success();

        JPopupMenu menu = new JPopupMenu();
        JMenuItem copyPlain = new JMenuItem(JasyptBundle.message("action.copyPlain"));
        copyPlain.setEnabled(decrypted);
        copyPlain.addActionListener(action -> copy(
                row.entry().decrypt().plainText()
        ));
        menu.add(copyPlain);

        JMenuItem copyCipher = new JMenuItem(JasyptBundle.message("action.copyCipher"));
        copyCipher.addActionListener(action -> copy(row.entry().entry().cipherText()));
        menu.add(copyCipher);

        JMenuItem copyToken = new JMenuItem(JasyptBundle.message("action.copyToken"));
        copyToken.addActionListener(action -> copy(row.entry().entry().rawToken()));
        menu.add(copyToken);

        menu.addSeparator();
        JMenuItem open = new JMenuItem(JasyptBundle.message("action.open"));
        open.addActionListener(action -> openRow(row));
        menu.add(open);

        menu.show(table, event.getX(), event.getY());
    }

    private void refresh() {
        if (disposed || project.isDisposed()) {
            return;
        }
        service.invalidateConfig();
        statusLabel.setForeground(JBColor.GRAY);
        statusLabel.setText(JasyptBundle.message("toolwindow.loading"));
        service.refreshAsync(this::onSnapshot, this::onScanError);
    }

    private void onSnapshot(@NotNull ScanSnapshot newSnapshot) {
        if (disposed) {
            return;
        }
        this.snapshot = newSnapshot;
        rebuildTree(newSnapshot);
        applyFilter();
        updateStatus(newSnapshot);
    }

    private void onScanError(@NotNull Throwable error) {
        if (disposed) {
            return;
        }
        statusLabel.setForeground(JBColor.RED);
        statusLabel.setText(JasyptBundle.message("error.scanFailed", error.getMessage()));
    }

    private void rebuildTree(@NotNull ScanSnapshot newSnapshot) {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(new RootNode(newSnapshot));
        for (ScanSnapshot.ScannedFile file : newSnapshot.files()) {
            DefaultMutableTreeNode fileNode = new DefaultMutableTreeNode(new FileNode(file));
            for (ScanSnapshot.ScannedEntry entry : file.entries()) {
                fileNode.add(new DefaultMutableTreeNode(new EntryNode(file, entry)));
            }
            root.add(fileNode);
        }
        tree.setModel(new DefaultTreeModel(root));
        for (int row = 0; row < tree.getRowCount(); row++) {
            tree.expandRow(row);
        }
        tree.setSelectionRow(0);
    }

    private void applyFilter() {
        ScanSnapshot current = snapshot;
        if (current == null) {
            tableModel.setRows(List.of());
            return;
        }

        SelectedNode selection = selectedNode();
        String fileFilter = selection == null ? null : selection.file().path();
        String query = searchField.getText() == null
                ? ""
                : searchField.getText().trim().toLowerCase(Locale.ROOT);

        List<EntryTableModel.Row> rows = new ArrayList<>();
        for (ScanSnapshot.ScannedFile file : current.files()) {
            if (fileFilter != null && !fileFilter.equals(file.path())) {
                continue;
            }
            for (ScanSnapshot.ScannedEntry entry : file.entries()) {
                EntryTableModel.Row row = new EntryTableModel.Row(file, entry);
                if (query.isEmpty() || matches(row, query)) {
                    rows.add(row);
                }
            }
        }
        rows.sort(Comparator
                .comparing((EntryTableModel.Row row) -> row.file().relativePath(), String.CASE_INSENSITIVE_ORDER)
                .thenComparingInt(row -> row.entry().entry().lineNumber()));
        tableModel.setRows(rows);
        tableModel.setShowPlaintext(showPlaintext.isSelected());

        if (selection != null && selection.entry() != null) {
            selectTableEntry(selection.entry());
        }
    }

    private boolean matches(@NotNull EntryTableModel.Row row, @NotNull String query) {
        if (contains(row.file().relativePath(), query)
                || contains(row.entry().entry().keyPath(), query)
                || contains(row.entry().entry().cipherText(), query)) {
            return true;
        }
        return row.entry().decrypt().success() && contains(row.entry().decrypt().plainText(), query);
    }

    private static boolean contains(@Nullable String value, @NotNull String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private void selectTableEntry(@NotNull ScanSnapshot.ScannedEntry target) {
        for (int modelRow = 0; modelRow < tableModel.getRowCount(); modelRow++) {
            if (tableModel.getRow(modelRow).entry() == target) {
                int viewRow = table.convertRowIndexToView(modelRow);
                if (viewRow >= 0) {
                    table.setRowSelectionInterval(viewRow, viewRow);
                    table.scrollRectToVisible(table.getCellRect(viewRow, 0, true));
                }
                return;
            }
        }
    }

    private @Nullable SelectedNode selectedNode() {
        TreePath path = tree.getSelectionPath();
        if (path == null) {
            return null;
        }
        Object userObject = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        if (userObject instanceof FileNode fileNode) {
            return new SelectedNode(fileNode.file(), null);
        }
        if (userObject instanceof EntryNode entryNode) {
            return new SelectedNode(entryNode.file(), entryNode.entry());
        }
        return null;
    }

    private @Nullable EntryTableModel.Row selectedTableRow() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            return null;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        if (modelRow < 0 || modelRow >= tableModel.getRowCount()) {
            return null;
        }
        return tableModel.getRow(modelRow);
    }

    private void openSelectedTableEntry() {
        EntryTableModel.Row row = selectedTableRow();
        if (row != null) {
            openRow(row);
        }
    }

    private void openSelectedTreeEntry() {
        TreePath path = tree.getSelectionPath();
        if (path == null) {
            return;
        }
        Object userObject = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        if (userObject instanceof EntryNode entryNode) {
            openRow(new EntryTableModel.Row(entryNode.file(), entryNode.entry()));
        } else if (userObject instanceof FileNode fileNode && !fileNode.file().entries().isEmpty()) {
            openRow(new EntryTableModel.Row(fileNode.file(), fileNode.file().entries().get(0)));
        }
    }

    private void openRow(@NotNull EntryTableModel.Row row) {
        VirtualFile file = row.file().virtualFile();
        if (!file.isValid()) {
            return;
        }
        int line = Math.max(0, row.entry().entry().lineNumber() - 1);
        OpenFileDescriptor descriptor = new OpenFileDescriptor(project, file, line, 0);
        FileEditorManager.getInstance(project).openTextEditor(descriptor, true);
    }

    private void copy(@Nullable String value) {
        if (value == null) {
            return;
        }
        CopyPasteManager.getInstance().setContents(new StringSelection(value));
        statusLabel.setForeground(JBColor.GRAY);
        statusLabel.setText(JasyptBundle.message("action.copied"));
        Timer timer = new Timer(1500, event -> updateStatus(snapshot));
        timer.setRepeats(false);
        timer.start();
    }

    private void openSettings() {
        ShowSettingsUtil.getInstance().showSettingsDialog(project, JasyptConfigurable.class);
    }

    private void openReEncryptDialog() {
        ScanSnapshot current = snapshot;
        if (current == null) {
            refresh();
            return;
        }
        ReEncryptDialog dialog = new ReEncryptDialog(project, current);
        if (dialog.showAndGet()) {
            refresh();
        }
    }

    private void updateStatus(@Nullable ScanSnapshot current) {
        if (current == null) {
            return;
        }
        if (!current.config().keyAvailable()) {
            statusLabel.setForeground(JBColor.RED);
            String detail = current.config().error();
            statusLabel.setText(JasyptBundle.message("toolwindow.keyMissing")
                    + (detail == null || detail.isBlank() ? "" : "：" + detail));
            return;
        }
        statusLabel.setForeground(JBColor.GRAY);
        String text = JasyptBundle.message("toolwindow.keySource", current.config().keySource())
                + "  ·  "
                + JasyptBundle.message("toolwindow.entries", current.fileCount(), current.totalEntries());
        if (current.failureCount() > 0) {
            text += "  ·  " + JasyptBundle.message("toolwindow.failures", current.failureCount());
        }
        statusLabel.setText(text);
    }

    @Override
    public void dispose() {
        disposed = true;
        service.removeChangeListener(changeListener);
        searchField.getDocument().removeDocumentListener(inputListener);
    }

    private final class InputListener implements DocumentListener {
        @Override
        public void insertUpdate(DocumentEvent event) {
            applyFilter();
        }

        @Override
        public void removeUpdate(DocumentEvent event) {
            applyFilter();
        }

        @Override
        public void changedUpdate(DocumentEvent event) {
            applyFilter();
        }
    }

    private record SelectedNode(
            @NotNull ScanSnapshot.ScannedFile file,
            @Nullable ScanSnapshot.ScannedEntry entry
    ) {
    }

    private record RootNode(@NotNull ScanSnapshot snapshot) {
        @Override
        public String toString() {
            return JasyptBundle.message("toolwindow.root");
        }
    }

    private record FileNode(@NotNull ScanSnapshot.ScannedFile file) {
        @Override
        public String toString() {
            return JasyptBundle.message(
                    "toolwindow.fileNode",
                    file.relativePath(),
                    file.entries().size()
            );
        }
    }

    private record EntryNode(
            @NotNull ScanSnapshot.ScannedFile file,
            @NotNull ScanSnapshot.ScannedEntry entry
    ) {
        @Override
        public String toString() {
            return entry.entry().keyPath();
        }
    }

    private static final class EntryTreeCellRenderer extends DefaultTreeCellRenderer {
        private EntryTreeCellRenderer() {
            setBackgroundNonSelectionColor(UIUtil.getPanelBackground());
        }

        @Override
        public Component getTreeCellRendererComponent(
                JTree tree,
                Object value,
                boolean selected,
                boolean expanded,
                boolean leaf,
                int row,
                boolean hasFocus
        ) {
            super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
            Object userObject = value instanceof DefaultMutableTreeNode node ? node.getUserObject() : null;
            if (userObject instanceof RootNode) {
                setIcon(AllIcons.Nodes.Module);
            } else if (userObject instanceof FileNode) {
                setIcon(AllIcons.Nodes.Folder);
            } else if (userObject instanceof EntryNode entryNode) {
                boolean ok = entryNode.entry().decrypt().success();
                setIcon(ok ? AllIcons.General.InspectionsOK : AllIcons.General.Error);
                if (!selected && !ok) {
                    setForeground(JBColor.RED);
                }
            }
            return this;
        }
    }
}
