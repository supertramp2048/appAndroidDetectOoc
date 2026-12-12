package com.socialapp.core.security.exif;

import androidx.annotation.NonNull;

/**
 * Cấu hình làm sạch & nén lại ảnh theo từng mục đích tải lên (bài viết, avatar, ảnh bìa).
 */
public final class SanitizeConfig {

    public final int maxDimensionPx;
    public final int jpegQuality;
    @NonNull
    public final String filePrefix;

    public SanitizeConfig(int maxDimensionPx, int jpegQuality, @NonNull String filePrefix) {
        this.maxDimensionPx = maxDimensionPx;
        this.jpegQuality = jpegQuality;
        this.filePrefix = filePrefix;
    }

    @NonNull
    public static SanitizeConfig forPostImage() {
        return new SanitizeConfig(2048, 88, "clean_post_");
    }

    @NonNull
    public static SanitizeConfig forAvatar() {
        return new SanitizeConfig(1024, 88, "clean_avatar_");
    }

    @NonNull
    public static SanitizeConfig forCoverPhoto() {
        return new SanitizeConfig(1600, 88, "clean_cover_");
    }
}
