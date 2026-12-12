package com.socialapp.core.security.moderation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * [Kỹ thuật 2 - Tầng 0] Làm sạch HTML và phát hiện payload XSS / Script Injection trước khi nạp WebView hoặc gửi bài.
 */
public final class HtmlInputSanitizer {

    // Các thẻ có khả năng thực thi mã hoặc nhúng khung ngoài nguy hiểm
    private static final Pattern DANGEROUS_BLOCK_TAG_PATTERN = Pattern.compile(
            "(?is)<(script|iframe|object|embed|applet|form|svg|math|base|meta|link|style)\\b[^>]*>.*?</\\1\\s*>|"
                    + "<(script|iframe|object|embed|applet|form|svg|math|base|meta|link|input)\\b[^>]*/?>"
    );

    // Các thuộc tính sự kiện inline dạng onclick=, onerror=, onload=...
    private static final Pattern EVENT_HANDLER_ATTR_PATTERN = Pattern.compile(
            "(?is)\\s+on[a-z]{2,24}\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)"
    );

    // Giao thức thực thi mã trong thuộc tính src/href/action
    private static final Pattern DANGEROUS_PROTOCOL_ATTR_PATTERN = Pattern.compile(
            "(?is)\\b(href|src|action|formaction)\\s*=\\s*(?:\"\\s*(?:javascript|vbscript|data\\s*:\\s*text/html)[^\"]*\"|'\\s*(?:javascript|vbscript|data\\s*:\\s*text/html)[^']*')"
    );

    private HtmlInputSanitizer() {
    }

    /**
     * Escape văn bản thuần (ví dụ EXTRA_PREFILL_BODY) thành đoạn HTML an toàn trước khi nạp vào WebView Editor.
     */
    @NonNull
    public static String escapeToParagraphHtml(@Nullable String plainText) {
        if (plainText == null || plainText.isEmpty()) {
            return "";
        }
        String escaped = escapeHtml(plainText).replace("\r\n", "\n").replace("\n", "<br>");
        return "<p>" + escaped + "</p>";
    }

    @NonNull
    public static String escapeHtml(@Nullable String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '&':
                    sb.append("&amp;");
                    break;
                case '<':
                    sb.append("&lt;");
                    break;
                case '>':
                    sb.append("&gt;");
                    break;
                case '"':
                    sb.append("&quot;");
                    break;
                case '\'':
                    sb.append("&#39;");
                    break;
                default:
                    sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Phát hiện các thành phần HTML/XSS nguy hiểm có trong nội dung bài viết.
     */
    @NonNull
    public static List<ModerationResult.Finding> detectDangerousHtml(@Nullable String html) {
        List<ModerationResult.Finding> findings = new ArrayList<>();
        if (html == null || html.trim().isEmpty()) {
            return findings;
        }

        Matcher blockMatcher = DANGEROUS_BLOCK_TAG_PATTERN.matcher(html);
        if (blockMatcher.find()) {
            String tag = blockMatcher.group(1) != null ? blockMatcher.group(1) : blockMatcher.group(2);
            findings.add(new ModerationResult.Finding(
                    ModerationResult.Category.XSS_HTML_INJECTION,
                    "Phát hiện thẻ HTML nguy hiểm có nguy cơ chèn mã độc (XSS/Injection)",
                    tag != null ? "<" + tag + ">" : null
            ));
        }

        Matcher eventMatcher = EVENT_HANDLER_ATTR_PATTERN.matcher(html);
        if (eventMatcher.find()) {
            findings.add(new ModerationResult.Finding(
                    ModerationResult.Category.XSS_HTML_INJECTION,
                    "Phát hiện thuộc tính sự kiện JavaScript bị cấm trong HTML",
                    eventMatcher.group(0).trim()
            ));
        }

        Matcher protoMatcher = DANGEROUS_PROTOCOL_ATTR_PATTERN.matcher(html);
        if (protoMatcher.find()) {
            findings.add(new ModerationResult.Finding(
                    ModerationResult.Category.XSS_HTML_INJECTION,
                    "Phát hiện giao thức thực thi mã (javascript:/vbscript:) trong thuộc tính HTML",
                    protoMatcher.group(1)
            ));
        }

        return findings;
    }

    /**
     * Tước bỏ toàn bộ thẻ nguy hiểm, thuộc tính sự kiện on* và thuộc tính giao thức javascript:.
     */
    @NonNull
    public static String sanitizeHtml(@Nullable String html) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        String sanitized = DANGEROUS_BLOCK_TAG_PATTERN.matcher(html).replaceAll("");
        sanitized = EVENT_HANDLER_ATTR_PATTERN.matcher(sanitized).replaceAll("");
        sanitized = DANGEROUS_PROTOCOL_ATTR_PATTERN.matcher(sanitized).replaceAll("");
        return sanitized.trim();
    }
}
