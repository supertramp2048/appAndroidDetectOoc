package com.socialapp.core.prefetch;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.socialapp.MyApplication;
import com.socialapp.core.di.AppContainer;

/**
 * Cửa nạp dữ liệu thống nhất cho các màn hình sử dụng bộ nhớ đệm tải trước.
 */
public final class Repository {

    public interface RealDataLoader<T> {
        void execute(@NonNull ScreenLoadCallback<T> callback);
    }

    private Repository() {
    }

    @SuppressWarnings("unchecked")
    public static <T> void load(
            @NonNull ScreenId screen,
            @Nullable Bundle params,
            @NonNull RealDataLoader<T> realDataLoader,
            @NonNull ScreenLoadCallback<T> callback
    ) {
        PrefetchCache cache = getPrefetchCache();
        String postCacheKey = null;

        if (screen == ScreenId.POST_DETAIL && params != null) {
            int postId = params.getInt("postId", -1);
            if (postId > 0) {
                postCacheKey = PrefetchEngine.buildPostKey(postId);
                if (cache != null) {
                    Object cached = cache.get(postCacheKey);
                    if (cached != null) {
                        callback.onLoaded((T) cached);
                        return;
                    }
                }
            }
        }

        final String keyToCache = postCacheKey;
        realDataLoader.execute(new ScreenLoadCallback<T>() {
            @Override
            public void onLoaded(@Nullable T data) {
                if (keyToCache != null && cache != null && data != null) {
                    cache.put(keyToCache, data);
                }
                callback.onLoaded(data);
            }

            @Override
            public void onError(@NonNull Throwable error) {
                callback.onError(error);
            }

            @Override
            public void onCancelled(@NonNull Throwable error) {
                callback.onCancelled(error);
            }
        });
    }

    @Nullable
    private static PrefetchCache getPrefetchCache() {
        MyApplication app = MyApplication.getInstance();
        AppContainer container = app != null ? app.getAppContainer() : null;
        return container != null ? container.getPrefetchCache() : null;
    }
}
