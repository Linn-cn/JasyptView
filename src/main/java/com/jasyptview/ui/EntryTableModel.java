package com.jasyptview.ui;

import com.jasyptview.JasyptBundle;
import com.jasyptview.service.ScanSnapshot;
import org.jetbrains.annotations.NotNull;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;

/**
 * Flat table model over the current scan snapshot. File grouping is rendered by
 * the tree on the left; this model can also show a cross-file search result.
 */
public final class EntryTableModel extends AbstractTableModel {
    public record Row(
            @NotNull ScanSnapshot.ScannedFile file,
            @NotNull ScanSnapshot.ScannedEntry entry
    ) {
    }

    private static final String[] COLUMN_KEYS = {
            "table.file",
            "table.key",
            "table.cipher",
            "table.plain",
            "table.status"
    };

    private List<Row> rows = List.of();
    private boolean showPlaintext;

    public void setRows(@NotNull List<Row> rows) {
        this.rows = List.copyOf(rows);
        fireTableDataChanged();
    }

    public @NotNull List<Row> getRows() {
        return rows;
    }

    public @NotNull Row getRow(int index) {
        return rows.get(index);
    }

    public void setShowPlaintext(boolean showPlaintext) {
        if (this.showPlaintext == showPlaintext) {
            return;
        }
        this.showPlaintext = showPlaintext;
        fireTableDataChanged();
    }

    public boolean isShowPlaintext() {
        return showPlaintext;
    }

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
        return String.class;
    }

    @Override
    public boolean isCellEditable(int rowIndex, int columnIndex) {
        return false;
    }

    @Override
    public @NotNull Object getValueAt(int rowIndex, int columnIndex) {
        Row row = rows.get(rowIndex);
        return switch (columnIndex) {
            case 0 -> row.file().relativePath();
            case 1 -> row.entry().entry().keyPath();
            case 2 -> row.entry().entry().cipherText();
            case 3 -> plaintextCell(row);
            case 4 -> row.entry().decrypt().success()
                    ? JasyptBundle.message("status.ok")
                    : JasyptBundle.message("status.failed");
            default -> "";
        };
    }

    private @NotNull String plaintextCell(@NotNull Row row) {
        if (!row.entry().decrypt().success()) {
            String error = row.entry().decrypt().error();
            return error == null ? JasyptBundle.message("status.failed") : error;
        }
        if (!showPlaintext) {
            return JasyptBundle.message("inlay.masked");
        }
        String plain = row.entry().decrypt().plainText();
        return plain == null ? "" : plain;
    }

    public static @NotNull List<Row> flatten(@NotNull ScanSnapshot snapshot) {
        List<Row> rows = new ArrayList<>(snapshot.totalEntries());
        for (ScanSnapshot.ScannedFile file : snapshot.files()) {
            for (ScanSnapshot.ScannedEntry entry : file.entries()) {
                rows.add(new Row(file, entry));
            }
        }
        return rows;
    }
}
