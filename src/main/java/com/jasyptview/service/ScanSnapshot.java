package com.jasyptview.service;

import com.intellij.openapi.vfs.VirtualFile;
import com.jasyptview.core.DecryptResult;
import com.jasyptview.scan.EncryptedEntry;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public record ScanSnapshot(
        @NotNull List<ScannedFile> files,
        int totalEntries,
        int failureCount,
        @NotNull JasyptProjectService.EffectiveConfig config,
        long timestamp
) {
    public int fileCount() {
        return files.size();
    }

    public boolean hasEntries() {
        return totalEntries > 0;
    }

    public record ScannedFile(
            @NotNull String path,
            @NotNull String relativePath,
            @NotNull VirtualFile virtualFile,
            @NotNull List<ScannedEntry> entries
    ) {
    }

    public record ScannedEntry(
            @NotNull EncryptedEntry entry,
            @NotNull DecryptResult decrypt
    ) {
    }
}
