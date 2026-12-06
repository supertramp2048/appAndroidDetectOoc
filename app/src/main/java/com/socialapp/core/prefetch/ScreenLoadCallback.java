package com.socialapp.core.prefetch;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Callback nhận kết quả tải dữ liệu từ {@link Repository}.
 */
public interface ScreenLoadCallback<T> {

    void onLoaded(@Nullable T data);

    void onError(@NonNull Throwable error);

    default void onCancelled(@NonNull Throwable error) {
        onError(error);
    }
}
