package com.socialapp.core.security.exif;

import androidx.annotation.NonNull;

import java.io.File;

/**
 * Kết quả sau khi giải mã, xoay đúng chiều và mã hóa lại ảnh sạch 100% siêu dữ liệu EXIF/GPS.
 */
public final class SanitizedImageResult {

    @NonNull
    public final File cleanFile;
    public final int width;
    public final int height;
    public final long cleanSizeBytes;
    public final int originalExifOrientation;

    public SanitizedImageResult(
            @NonNull File cleanFile,
            int width,
            int height,
            long cleanSizeBytes,
            int originalExifOrientation
    ) {
        this.cleanFile = cleanFile;
        this.width = width;
        this.height = height;
        this.cleanSizeBytes = cleanSizeBytes;
        this.originalExifOrientation = originalExifOrientation;
    }
}
