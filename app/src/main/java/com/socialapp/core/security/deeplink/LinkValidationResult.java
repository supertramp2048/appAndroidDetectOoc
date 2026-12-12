package com.socialapp.core.security.deeplink;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.List;

/**
 * Kết quả quét toàn bộ liên kết / Deep Link trong tiêu đề và nội dung HTML bài viết trước khi đăng.
 */
public final class LinkValidationResult {

    public final boolean valid;
    @NonNull
    public final List<LinkViolation> violations;

    public LinkValidationResult(@NonNull List<LinkViolation> violations) {
        this.violations = Collections.unmodifiableList(violations);
        this.valid = this.violations.isEmpty();
    }

    public boolean hasViolations() {
        return !violations.isEmpty();
    }

    @NonNull
    public String buildDialogMessage() {
        if (violations.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Bài viết chứa liên kết hoặc Deep Link không an toàn và đã bị chặn:\n\n");
        int limit = Math.min(violations.size(), 5);
        for (int i = 0; i < limit; i++) {
            sb.append(violations.get(i).formatDisplayLine());
            if (i < limit - 1) {
                sb.append("\n\n");
            }
        }
        if (violations.size() > limit) {
            sb.append("\n\n... và ").append(violations.size() - limit).append(" liên kết vi phạm khác.");
        }
        sb.append("\n\nVui lòng xóa hoặc thay thế bằng liên kết https:// hợp lệ trước khi đăng.");
        return sb.toString();
    }
}
