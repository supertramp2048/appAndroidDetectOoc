package com.socialapp.core.security.moderation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.socialapp.core.network.AppError;

import java.util.ArrayList;
import java.util.List;

/**
 * [Kỹ thuật 2] Điều phối đường ống kiểm duyệt bài viết phía Android Client (Tầng 0 -> Tầng 1 -> Tầng 2)
 * kết hợp phân tích phản hồi kiểm duyệt bắt buộc từ Backend (HTTP 422 / 202).
 *
 * Lưu ý kiến trúc:
 * - Lớp này thực hiện kiểm tra sớm (UX + HTML Sanitization + Anti-Evasion + DLP) trước khi gửi request.
 * - Quyền quyết định cuối cùng và gọi AI Moderation Service (hf.space) được thực thi Server-to-Server
 *   tại Backend chính (socialappbe) để chống bypass và không nhúng khóa bí mật AI vào APK.
 */
public final class ContentModerationPipeline {

    /**
     * Chạy Tầng 0 (HTML Sanitization), Tầng 1 (Anti-Evasion Normalization) và Tầng 2 (Rule & PII/Luhn)
     * trước khi gửi bài viết lên máy chủ.
     */
    @NonNull
    public ModerationResult inspectBeforeSubmit(@Nullable String title, @Nullable String contentHtml) {
        List<ModerationResult.Finding> allFindings = new ArrayList<>();

        // Tầng 0: Kiểm tra và làm sạch HTML độc hại
        allFindings.addAll(HtmlInputSanitizer.detectDangerousHtml(contentHtml));
        String sanitizedHtml = HtmlInputSanitizer.sanitizeHtml(contentHtml);

        // Tầng 1: Chuẩn hóa Anti-Evasion (NFKC, xóa zero-width, khử homoglyph)
        String normalizedPolicyText = TextAntiEvasionNormalizer.normalizeForPolicyScan(title, sanitizedHtml);
        String cleanPlainText = TextAntiEvasionNormalizer.extractCleanPlainText(title, sanitizedHtml);

        // Tầng 2: Quét từ khóa vi phạm nghiêm trọng & dữ liệu nhạy cảm PII/Luhn/Token
        allFindings.addAll(PolicyAndPiiScanner.scan(normalizedPolicyText, cleanPlainText));

        ModerationResult.Decision decision = allFindings.isEmpty()
                ? ModerationResult.Decision.ALLOW
                : ModerationResult.Decision.REJECT;

        return new ModerationResult(decision, sanitizedHtml, allFindings);
    }

    /**
     * Trích xuất thông điệp kiểm duyệt rõ ràng từ phản hồi lỗi 422 của Backend (errors.moderation / errors.content_html / errors.title).
     */
    @NonNull
    public String formatServerModerationError(@Nullable AppError error) {
        if (error == null) {
            return "Bài viết không thể đăng do lỗi kiểm duyệt từ máy chủ.";
        }
        String moderationErr = error.getFirstFieldError("moderation");
        if (moderationErr != null && !moderationErr.trim().isEmpty()) {
            return moderationErr;
        }
        String htmlErr = error.getFirstFieldError("content_html");
        if (htmlErr != null && !htmlErr.trim().isEmpty()) {
            return htmlErr;
        }
        String titleErr = error.getFirstFieldError("title");
        if (titleErr != null && !titleErr.trim().isEmpty()) {
            return titleErr;
        }
        return error.getMessage();
    }
}
