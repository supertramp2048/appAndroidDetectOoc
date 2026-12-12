package com.socialapp.core.security.deeplink;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Quyết định bảo mật tại thời điểm Runtime (PostDetailActivity) khi người đọc bấm vào liên kết trong bài viết.
 */
public final class OpenLinkDecision {

    public final boolean allowed;
    @Nullable
    public final String normalizedUrl;
    @Nullable
    public final String targetHost;
    public final boolean isInternalPost;
    public final int internalPostId;
    @Nullable
    public final String blockReason;

    private OpenLinkDecision(
            boolean allowed,
            @Nullable String normalizedUrl,
            @Nullable String targetHost,
            boolean isInternalPost,
            int internalPostId,
            @Nullable String blockReason
    ) {
        this.allowed = allowed;
        this.normalizedUrl = normalizedUrl;
        this.targetHost = targetHost;
        this.isInternalPost = isInternalPost;
        this.internalPostId = internalPostId;
        this.blockReason = blockReason;
    }

    @NonNull
    public static OpenLinkDecision allowExternal(@NonNull String normalizedUrl, @NonNull String targetHost) {
        return new OpenLinkDecision(true, normalizedUrl, targetHost, false, -1, null);
    }

    @NonNull
    public static OpenLinkDecision allowInternalPost(
            @NonNull String normalizedUrl,
            @NonNull String targetHost,
            int postId
    ) {
        return new OpenLinkDecision(true, normalizedUrl, targetHost, true, postId, null);
    }

    @NonNull
    public static OpenLinkDecision block(@NonNull String reason) {
        return new OpenLinkDecision(false, null, null, false, -1, reason);
    }
}
