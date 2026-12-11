package com.jasyptview.service;

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectFileIndex;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileManager;
import com.intellij.openapi.vfs.newvfs.BulkFileListener;
import com.intellij.openapi.vfs.newvfs.events.VFileEvent;
import com.jasyptview.JasyptBundle;
import com.jasyptview.cache.DecryptCache;
import com.jasyptview.core.CryptoException;
import com.jasyptview.core.DecryptResult;
import com.jasyptview.core.JasyptCipher;
import com.jasyptview.core.JasyptSettings;
import com.jasyptview.key.KeyResolution;
import com.jasyptview.key.KeyResolver;
import com.jasyptview.scan.EncryptedEntry;
import com.jasyptview.scan.EncryptedScanner;
import com.jasyptview.settings.JasyptProjectSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

@Service(Service.Level.PROJECT)
public final class JasyptProjectService implements Disposable {
    private static final long MAX_FILE_BYTES = 2 * 1024 * 1024;
    private static final long CONFIG_TTL_MILLIS = 30_000;

    private final Project project;
    private final JasyptProjectSettings settings;
    private final DecryptCache decryptCache = new DecryptCache(4000);
    private final Map<String, CachedScan> scanCache = new ConcurrentHashMap<>();
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();
    private final Object configLock = new Object();
    private final Object decryptLock = new Object();
    private final ExecutorService executor;
    private final AtomicLong refreshGeneration = new AtomicLong();
    private final AtomicBoolean disposed = new AtomicBoolean();

    private volatile EffectiveConfig cachedConfig;
    private volatile long cachedRevision = Long.MIN_VALUE;
    private volatile long cachedAt;
    private volatile Future<?> pendingRefresh;

    public JasyptProjectService(@NotNull Project project) {
        this.project = project;
        this.settings = JasyptProjectSettings.getInstance(project);
        this.executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "JasyptView-" + project.getName());
            thread.setDaemon(true);
            return thread;
        });
        project.getMessageBus().connect(this).subscribe(VirtualFileManager.VFS_CHANGES, new BulkFileListener() {
            @Override
            public void after(@NotNull List<? extends VFileEvent> events) {
                boolean configChanged = false;
                for (VFileEvent event : events) {
                    VirtualFile file = event.getFile();
                    if (file == null) {
                        continue;
                    }
                    scanCache.remove(file.getPath());
                    if (isConfigFile(file)) {
                        configChanged = true;
                    }
                }
                if (configChanged) {
                    invalidateAll();
                }
            }
        });
        // Startup resolves the key while indexing may still be running; retry once the IDE is smart.
        DumbService.getInstance(project).runWhenSmart(this::invalidateAll);
    }

    public static @NotNull JasyptProjectService getInstance(@NotNull Project project) {
        return project.getService(JasyptProjectService.class);
    }

    public @NotNull JasyptProjectSettings getSettings() {
        return settings;
    }

    public @NotNull EffectiveConfig getEffectiveConfig() {
        return getEffectiveConfig(false);
    }

    public @NotNull EffectiveConfig getEffectiveConfig(boolean force) {
        long revision = settings.getRevision();
        long now = System.currentTimeMillis();
        EffectiveConfig current = cachedConfig;
        if (!force
                && current != null
                && cachedRevision == revision
                && now - cachedAt < CONFIG_TTL_MILLIS) {
            return current;
        }

        synchronized (configLock) {
            current = cachedConfig;
            if (!force
                    && current != null
                    && cachedRevision == settings.getRevision()
                    && System.currentTimeMillis() - cachedAt < CONFIG_TTL_MILLIS) {
                return current;
            }

            KeyResolution resolution = new KeyResolver(project, settings).resolve();
            JasyptSettings effectiveSettings = settings.effectiveSettings(resolution.overrides());
            JasyptCipher cipher = null;
            String error = null;
            if (!resolution.available()) {
                error = resolution.detail();
            } else {
                try {
                    cipher = new JasyptCipher(effectiveSettings, resolution.password());
                } catch (Throwable failure) {
                    error = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                }
            }
            EffectiveConfig config = new EffectiveConfig(
                    cipher != null,
                    resolution.source(),
                    resolution.detail(),
                    error,
                    effectiveSettings,
                    cipher,
                    UUID.randomUUID().toString()
            );
            cachedConfig = config;
            cachedRevision = settings.getRevision();
            cachedAt = System.currentTimeMillis();
            return config;
        }
    }

    public @NotNull DecryptResult decrypt(@NotNull String cipherText) {
        return decrypt(getEffectiveConfig(), cipherText);
    }

    public @NotNull String encrypt(@NotNull String plainText) {
        EffectiveConfig config = getEffectiveConfig();
        if (config.cipher() == null) {
            throw new CryptoException(config.error() == null ? JasyptBundle.message("error.noKey") : config.error());
        }
        return config.cipher().encrypt(plainText);
    }

    public @NotNull String encrypt(@NotNull String plainText, @Nullable String algorithm) {
        EffectiveConfig config = getEffectiveConfig();
        if (config.cipher() == null) {
            throw new CryptoException(config.error() == null ? JasyptBundle.message("error.noKey") : config.error());
        }
        return config.cipher().encrypt(plainText, algorithm);
    }

    public @NotNull ScanSnapshot scanAll(@Nullable ProgressIndicator indicator) {
        EffectiveConfig config = getEffectiveConfig();
        return ReadAction.compute(() -> scanInReadAction(config, indicator));
    }

    public @NotNull List<EncryptedEntry> scanFile(
            @NotNull VirtualFile file,
            @NotNull JasyptSettings settings
    ) {
        String basePath = project.getBasePath();
        VirtualFile baseDir = basePath == null
                ? null
                : com.intellij.openapi.vfs.LocalFileSystem.getInstance().findFileByPath(basePath);
        return ReadAction.compute(() -> scanFile(file, relativePath(file, baseDir), settings));
    }

    public void refreshAsync(
            @NotNull Consumer<ScanSnapshot> onSuccess,
            @NotNull Consumer<Throwable> onError
    ) {
        long generation = refreshGeneration.incrementAndGet();
        Future<?> previous = pendingRefresh;
        if (previous != null) {
            previous.cancel(true);
        }
        pendingRefresh = executor.submit(() -> {
            try {
                Thread.sleep(150);
                ScanSnapshot snapshot = scanAll(null);
                if (disposed.get() || generation != refreshGeneration.get()) {
                    return;
                }
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (!disposed.get() && generation == refreshGeneration.get() && !project.isDisposed()) {
                        onSuccess.accept(snapshot);
                    }
                });
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } catch (Throwable error) {
                if (disposed.get() || generation != refreshGeneration.get()) {
                    return;
                }
                ApplicationManager.getApplication().invokeLater(() -> {
                    if (!disposed.get() && !project.isDisposed()) {
                        onError.accept(error);
                    }
                });
            }
        });
    }

    public void invalidateAll() {
        decryptCache.clear();
        scanCache.clear();
        cachedConfig = null;
        cachedRevision = Long.MIN_VALUE;
        refreshOpenEditors();
        notifyListeners();
    }

    public void invalidateConfig() {
        cachedConfig = null;
        cachedRevision = Long.MIN_VALUE;
    }

    public void invalidateFile(@NotNull VirtualFile file) {
        scanCache.remove(file.getPath());
        if (isConfigFile(file)) {
            invalidateAll();
        }
    }

    public void addChangeListener(@NotNull Runnable listener) {
        changeListeners.add(listener);
    }

    public void removeChangeListener(@NotNull Runnable listener) {
        changeListeners.remove(listener);
    }

    public void notifyListeners() {
        if (disposed.get()) {
            return;
        }
        ApplicationManager.getApplication().invokeLater(() -> {
            if (disposed.get() || project.isDisposed()) {
                return;
            }
            for (Runnable listener : changeListeners) {
                try {
                    listener.run();
                } catch (Throwable ignore) {
                    // One UI listener must not break the others.
                }
            }
        });
    }

    public void refreshOpenEditors() {
        ApplicationManager.getApplication().invokeLater(() -> {
            if (disposed.get() || project.isDisposed()) {
                return;
            }
            try {
                DaemonCodeAnalyzer.getInstance(project).restart();
            } catch (Throwable ignore) {
                // The project may be closing.
            }
        });
    }

    @Override
    public void dispose() {
        disposed.set(true);
        Future<?> refresh = pendingRefresh;
        if (refresh != null) {
            refresh.cancel(true);
        }
        executor.shutdownNow();
        changeListeners.clear();
        decryptCache.clear();
        scanCache.clear();
    }

    private @NotNull DecryptResult decrypt(@NotNull EffectiveConfig config, @NotNull String cipherText) {
        if (config.cipher() == null) {
            return DecryptResult.failure(config.error() == null ? JasyptBundle.message("error.noKey") : config.error());
        }
        DecryptResult cached = decryptCache.get(config.cacheId(), cipherText);
        if (cached != null) {
            return cached;
        }
        synchronized (decryptLock) {
            cached = decryptCache.get(config.cacheId(), cipherText);
            if (cached != null) {
                return cached;
            }
            DecryptResult result = config.cipher().decrypt(cipherText);
            decryptCache.put(config.cacheId(), cipherText, result);
            return result;
        }
    }

    private @NotNull ScanSnapshot scanInReadAction(
            @NotNull EffectiveConfig config,
            @Nullable ProgressIndicator indicator
    ) {
        List<VirtualFile> candidates = collectCandidates(indicator);
        String basePath = project.getBasePath();
        VirtualFile baseDir = basePath == null
                ? null
                : com.intellij.openapi.vfs.LocalFileSystem.getInstance().findFileByPath(basePath);
        List<ScanSnapshot.ScannedFile> files = new ArrayList<>();
        int totalEntries = 0;
        int failures = 0;

        for (int i = 0; i < candidates.size(); i++) {
            ProgressManager.checkCanceled();
            VirtualFile file = candidates.get(i);
            if (indicator != null) {
                indicator.setFraction(candidates.isEmpty() ? 1.0 : (double) i / candidates.size());
                indicator.setText2(relativePath(file, baseDir));
            }
            if (!file.isValid() || file.getLength() <= 0 || file.getLength() > MAX_FILE_BYTES) {
                continue;
            }

            String relative = relativePath(file, baseDir);
            List<EncryptedEntry> entries = scanFile(file, relative, config.settings());
            if (entries.isEmpty()) {
                continue;
            }

            List<ScanSnapshot.ScannedEntry> scanned = new ArrayList<>(entries.size());
            for (EncryptedEntry entry : entries) {
                DecryptResult result = decrypt(config, entry.cipherText());
                if (!result.success()) {
                    failures++;
                }
                scanned.add(new ScanSnapshot.ScannedEntry(entry, result));
            }
            totalEntries += scanned.size();
            files.add(new ScanSnapshot.ScannedFile(file.getPath(), relative, file, List.copyOf(scanned)));
        }

        files.sort(Comparator.comparing(ScanSnapshot.ScannedFile::relativePath, String.CASE_INSENSITIVE_ORDER));
        if (indicator != null) {
            indicator.setFraction(1.0);
        }
        return new ScanSnapshot(List.copyOf(files), totalEntries, failures, config, System.currentTimeMillis());
    }

    private @NotNull List<VirtualFile> collectCandidates(@Nullable ProgressIndicator indicator) {
        List<VirtualFile> result = new ArrayList<>();
        ProjectFileIndex index = ProjectFileIndex.getInstance(project);
        index.iterateContent(file -> {
            ProgressManager.checkCanceled();
            if (file.isDirectory()) {
                return true;
            }
            String name = file.getName().toLowerCase(Locale.ROOT);
            if (!(name.endsWith(".yml")
                    || name.endsWith(".yaml")
                    || name.endsWith(".properties"))) {
                return true;
            }
            if (isIgnoredPath(file.getPath())) {
                return true;
            }
            long length = file.getLength();
            if (length > 0 && length <= MAX_FILE_BYTES) {
                result.add(file);
            }
            return true;
        });
        result.sort(Comparator.comparing(VirtualFile::getPath, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    private @NotNull List<EncryptedEntry> scanFile(
            @NotNull VirtualFile file,
            @NotNull String relativePath,
            @NotNull JasyptSettings settings
    ) {
        String content;
        String stamp;
        try {
            FileDocumentManager documentManager = FileDocumentManager.getInstance();
            Document document = documentManager.getCachedDocument(file);
            if (document != null && documentManager.isDocumentUnsaved(document)) {
                content = document.getText();
                stamp = file.getModificationStamp() + ":" + document.getModificationStamp();
            } else {
                content = VfsUtilCore.loadText(file);
                stamp = Long.toString(file.getModificationStamp());
            }
        } catch (Throwable error) {
            return List.of();
        }

        String cacheKey = stamp + ':' + settings.propertyPrefix() + ':' + settings.propertySuffix();
        CachedScan cached = scanCache.get(file.getPath());
        if (cached != null && cached.key().equals(cacheKey)) {
            return cached.entries();
        }
        List<EncryptedEntry> entries = EncryptedScanner.scan(content, file.getPath(), relativePath, settings);
        scanCache.put(file.getPath(), new CachedScan(cacheKey, List.copyOf(entries)));
        return entries;
    }

    private static boolean isConfigFile(VirtualFile file) {
        String name = file.getName().toLowerCase(Locale.ROOT);
        return name.endsWith(".yml")
                || name.endsWith(".yaml")
                || name.endsWith(".properties")
                || name.equals(".env")
                || name.startsWith(".env.");
    }

    private static boolean isIgnoredPath(String path) {
        String normalized = path.replace('\\', '/').toLowerCase(Locale.ROOT);
        return normalized.contains("/node_modules/")
                || normalized.contains("/build/")
                || normalized.contains("/target/")
                || normalized.contains("/out/")
                || normalized.contains("/.git/")
                || normalized.contains("/.gradle/")
                || normalized.contains("/.idea/");
    }

    private static String relativePath(VirtualFile file, @Nullable VirtualFile baseDir) {
        if (baseDir == null) {
            return file.getPath();
        }
        String relative = VfsUtilCore.getRelativePath(file, baseDir, '/');
        return relative == null ? file.getPath() : relative;
    }

    private record CachedScan(String key, List<EncryptedEntry> entries) {
    }

    public record EffectiveConfig(
            boolean keyAvailable,
            @NotNull String keySource,
            @NotNull String keyDetail,
            @Nullable String error,
            @NotNull JasyptSettings settings,
            @Nullable JasyptCipher cipher,
            @NotNull String cacheId
    ) {
    }
}
