package com.socialapp.core.security.moderation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Kết quả phân tích của đường ống kiểm duyệt nội dung trước khi đăng bài.
 */
public final class ModerationResult {

    public enum Decision {
        ALLOW,
        PENDING_REVIEW,
        REJECT
    }

    public enum Category {
        XSS_HTML_INJECTION,
        SCAM_PHISHING,
        POLICY_VIOLATION,
        PII_SENSITIVE_DATA,
        SECRET_TOKEN_LEAK
    }

    public static final class Finding {
        @NonNull
        public final Category category;
        @NonNull
        public final String reasonVi;
        @Nullable
        public final String matchedSnippet;

        public Finding(
                @NonNull Category category,
                @NonNull String reasonVi,
                @Nullable String matchedSnippet
        ) {
            this.category = category;
            this.reasonVi = reasonVi;
            this.matchedSnippet = matchedSnippet;
        }
    }

    @NonNull
    public final Decision decision;
    @NonNull
    public final String sanitizedHtml;
    @NonNull
    public final List<Finding> findings;

    public ModerationResult(
            @NonNull Decision decision,
            @NonNull String sanitizedHtml,
            @NonNull List<Finding> findings
    ) {
        this.decision = decision;
        this.sanitizedHtml = sanitizedHtml;
        this.findings = Collections.unmodifiableList(findings);
    }

    public boolean isAllowed() {
        return decision == Decision.ALLOW;
    }

    public boolean isRejected() {
        return decision == Decision.REJECT;
    }

    @NonNull
    public String buildDialogMessage() {
        if (findings.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Bài viết chưa đáp ứng chính sách an toàn nội dung và đã bị chặn trước khi đăng:\n\n");
        int limit = Math.min(findings.size(), 5);
        for (int i = 0; i < limit; i++) {
            Finding finding = findings.get(i);
            sb.append("• ").append(finding.reasonVi);
            if (finding.matchedSnippet != null && !finding.matchedSnippet.trim().isEmpty()) {
                sb.append(" (\"").append(finding.matchedSnippet).append("\")");
            }
            if (i < limit - 1) {
                sb.append("\n");
            }
        }
        sb.append("\n\nBản nháp của bạn vẫn được giữ nguyên. Vui lòng chỉnh sửa lại nội dung.");
        return sb.toString();
    }
}
