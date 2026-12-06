package com.socialapp.core.prefetch;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.socialapp.core.network.SocialAppApiService;
import com.socialapp.core.network.dto.PostDetailResponse;
import com.socialapp.core.network.dto.PostResource;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Tải trước dữ liệu chi tiết bài viết và ảnh khi người dùng dừng mắt trên bài viết trong feed.
 */
public final class PrefetchEngine {

    private final Context applicationContext;
    private final PrefetchCache cache;
    @Nullable
    private SocialAppApiService apiService;
    private final Set<Integer> inFlightPostIds = ConcurrentHashMap.newKeySet();

    public PrefetchEngine(@NonNull Context context, @NonNull PrefetchCache cache) {
        this.applicationContext = context.getApplicationContext();
        this.cache = cache;
    }

    public void attachApiService(@NonNull SocialAppApiService apiService) {
        this.apiService = apiService;
    }

    public void onPostViewportDwell(@Nullable PostResource post, long dwellMs) {
        if (post == null || post.id <= 0 || dwellMs < PrefetchConfig.VIEWPORT_DWELL_THRESHOLD_MS) {
            return;
        }

        preloadImage(post.thumbnailUrl);
        if (post.author != null) {
            preloadImage(post.author.getAvatarUrl());
        }

        String cacheKey = buildPostKey(post.id);
        if (cache.containsFresh(cacheKey) || apiService == null || !inFlightPostIds.add(post.id)) {
            return;
        }

        apiService.getPostDetail(post.id).enqueue(new Callback<PostDetailResponse>() {
            @Override
            public void onResponse(@NonNull Call<PostDetailResponse> call, @NonNull Response<PostDetailResponse> response) {
                inFlightPostIds.remove(post.id);
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    cache.put(cacheKey, response.body().data);
                }
            }

            @Override
            public void onFailure(@NonNull Call<PostDetailResponse> call, @NonNull Throwable t) {
                inFlightPostIds.remove(post.id);
            }
        });
    }

    @NonNull
    public static String buildPostKey(int postId) {
        return "post:" + postId;
    }

    private void preloadImage(@Nullable String url) {
        if (url == null || url.trim().isEmpty()) {
            return;
        }
        try {
            Glide.with(applicationContext).load(url).preload();
        } catch (Throwable ignored) {
        }
    }
}
