package com.jasyptview.cache;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Small synchronized LRU cache. Concurrency here is low, and a single lock keeps eviction and
 * hit-ratio behaviour predictable.
 */
public final class LruCache<K, V> {
    private final int maxSize;
    private final LinkedHashMap<K, V> entries;

    public LruCache(int maxSize) {
        this.maxSize = Math.max(16, maxSize);
        this.entries = new LinkedHashMap<>(Math.min(this.maxSize, 256), 0.75f, true);
    }

    public synchronized V get(K key) {
        return entries.get(key);
    }

    public synchronized void put(K key, V value) {
        entries.put(key, value);
        while (entries.size() > maxSize) {
            Map.Entry<K, V> eldest = entries.entrySet().iterator().next();
            entries.remove(eldest.getKey());
        }
    }

    public synchronized void clear() {
        entries.clear();
    }

    public synchronized int size() {
        return entries.size();
    }
}
