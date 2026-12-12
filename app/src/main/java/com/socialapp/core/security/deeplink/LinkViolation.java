package com.socialapp.core.security.deeplink;

import androidx.annotation.NonNull;

/**
 * Mô tả một đường dẫn / Deep Link vi phạm chính sách bảo mật trong bài viết.
 */
public final class LinkViolation {

    public enum ViolationType {
        BLOCKED_SCHEME,
        INSECURE_HTTP_SCHEME,
        MALFORMED_URI,
        USERINFO_SPOOFING,
        PRIVATE_HOST_SSRF,
        PUNYCODE_HOMOGLYPH,
        SUSPICIOUS_SHORTENER
    }

    @NonNull
    public final String rawUrl;
    @NonNull
    public final ViolationType type;
    @NonNull
    public final String reasonVi;

    public LinkViolation(
            @NonNull String rawUrl,
            @NonNull ViolationType type,
            @NonNull String reasonVi
    ) {
        this.rawUrl = rawUrl;
        this.type = type;
        this.reasonVi = reasonVi;
    }

    @NonNull
    public String formatDisplayLine() {
        return "• " + rawUrl + "\n  Lý do: " + reasonVi;
    }
}
