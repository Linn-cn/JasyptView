package com.jasyptview.cache;

import com.jasyptview.core.DecryptResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class DecryptCache {
    private final LruCache<String, DecryptResult> cache;

    public DecryptCache(int maxSize) {
        this.cache = new LruCache<>(maxSize);
    }

    public @Nullable DecryptResult get(@NotNull String settingsFingerprint, @NotNull String cipherText) {
        return cache.get(key(settingsFingerprint, cipherText));
    }

    public void put(@NotNull String settingsFingerprint, @NotNull String cipherText, @NotNull DecryptResult result) {
        cache.put(key(settingsFingerprint, cipherText), result);
    }

    public void clear() {
        cache.clear();
    }

    public int size() {
        return cache.size();
    }

    private static String key(String settingsFingerprint, String cipherText) {
        return settingsFingerprint + '\u0000' + cipherText;
    }
}
