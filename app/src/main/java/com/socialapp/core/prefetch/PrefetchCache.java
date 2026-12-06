package com.socialapp.core.prefetch;

import android.os.SystemClock;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Bộ nhớ đệm RAM ngắn hạn cho dữ liệu tải trước (chi tiết bài viết).
 */
public final class PrefetchCache {

    private static final class Entry {
        final Object value;
        final long expiresAtMs;

        Entry(@NonNull Object value, long expiresAtMs) {
            this.value = value;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private final LruCache<String, Entry> cache = new LruCache<>(PrefetchConfig.MAX_CACHE_ENTRIES);

    public void put(@NonNull String key, @Nullable Object value) {
        if (value == null) {
            return;
        }
        long expiresAt = SystemClock.elapsedRealtime() + PrefetchConfig.DEFAULT_TTL_MS;
        cache.put(key, new Entry(value, expiresAt));
    }

    @Nullable
    public Object get(@NonNull String key) {
        Entry entry = cache.get(key);
        if (entry == null) {
            return null;
        }
        if (SystemClock.elapsedRealtime() > entry.expiresAtMs) {
            cache.remove(key);
            return null;
        }
        return entry.value;
    }

    public boolean containsFresh(@NonNull String key) {
        return get(key) != null;
    }

    public void invalidate(@NonNull String key) {
        cache.remove(key);
    }

    public void clear() {
        cache.evictAll();
    }
}
