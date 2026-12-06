package com.socialapp.core.prefetch;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Định danh các màn hình chính trong ứng dụng.
 */
public enum ScreenId {
    FEED_NEWEST("FEED_NEWEST", "Trang chủ - Mới nhất", "home?tab=newest"),
    FEED_HOT("FEED_HOT", "Trang chủ - Nổi bật", "home?tab=hot"),
    FEED_FOLLOWING("FEED_FOLLOWING", "Trang chủ - Đang theo dõi", "home?tab=following"),
    SEARCH("SEARCH", "Tìm kiếm", "search"),
    POST_DETAIL("POST_DETAIL", "Chi tiết bài viết", "post/1"),
    COMMENTS("COMMENTS", "Bình luận bài viết", "post/1/comments"),
    PROFILE("PROFILE", "Trang cá nhân", "profile/1"),
    CHAT("CHAT", "Tin nhắn", "chat"),
    FACT_CHECK("FACT_CHECK", "Kiểm chứng tin giả", "factcheck"),
    SETTINGS("SETTINGS", "Cài đặt tài khoản", "settings");

    private final String id;
    private final String displayName;
    private final String defaultRoute;

    ScreenId(String id, String displayName, String defaultRoute) {
        this.id = id;
        this.displayName = displayName;
        this.defaultRoute = defaultRoute;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDefaultRoute() {
        return defaultRoute;
    }

    @NonNull
    public static ScreenId fromRoute(@Nullable String route) {
        if (route == null || route.isEmpty()) {
            return FEED_NEWEST;
        }
        String lower = route.toLowerCase().trim();
        if (lower.contains("tab=hot") || lower.contains("feed_hot")) return FEED_HOT;
        if (lower.contains("tab=following") || lower.contains("feed_following")) return FEED_FOLLOWING;
        if (lower.contains("comments")) return COMMENTS;
        if (lower.startsWith("post/") || lower.contains("post_detail")) return POST_DETAIL;
        if (lower.startsWith("profile")) return PROFILE;
        if (lower.startsWith("chat")) return CHAT;
        if (lower.startsWith("factcheck") || lower.contains("fact_check")) return FACT_CHECK;
        if (lower.startsWith("search")) return SEARCH;
        if (lower.startsWith("settings")) return SETTINGS;
        return FEED_NEWEST;
    }
}
