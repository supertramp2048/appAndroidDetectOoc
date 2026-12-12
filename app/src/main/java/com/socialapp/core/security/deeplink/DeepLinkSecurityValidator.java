package com.socialapp.core.security.deeplink;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * [Kỹ thuật 1] Kiểm tra và bảo vệ Deep Link cho bài viết SocialApp (Client Pre-check + Runtime Guard).
 *
 * Thiết kế thuần Java (dùng java.net.URI) để chạy đồng nhất trên cả Android Runtime và JVM Unit Test:
 * - Allowlist scheme: chỉ chấp nhận https:// cho liên kết trong bài viết.
 * - Chặn triệt để custom scheme / scheme nguy hiểm (socialapp://, intent://, javascript:, file://, content://, tel:, sms:...).
 * - Chống giả mạo userinfo (https://trusted.com@evil.com), SSRF tới IP nội bộ, tên miền Punycode (xn--) và link rút gọn che đích.
 */
public final class DeepLinkSecurityValidator {

    private static final Set<String> ALLOWED_SCHEMES = Collections.singleton("https");

    private static final Set<String> BLOCKED_SCHEMES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "socialapp", "intent", "android-app", "javascript", "vbscript",
            "data", "file", "content", "tel", "sms", "smsto", "mailto",
            "market", "geo", "ftp", "blob", "about", "chrome"
    )));

    private static final Set<String> SHORTENER_HOSTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "bit.ly", "tinyurl.com", "t.co", "goo.gl", "rb.gy", "cutt.ly",
            "is.gd", "shorturl.at", "ow.ly", "s.id", "rebrand.ly", "tiny.cc"
    )));

    // Trích thuộc tính href="..." / href='...' / href=... trong thẻ <a> hoặc <area>
    private static final Pattern HREF_ATTR_PATTERN = Pattern.compile(
            "(?is)<a\\b[^>]*?\\bhref\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))"
    );

    // Trích các URL có scheme trong văn bản thuần (bao gồm custom scheme như socialapp://, intent://, javascript:, tel:)
    private static final Pattern PLAIN_URI_PATTERN = Pattern.compile(
            "(?i)\\b((?:https?|socialapp|intent|android-app|file|content|ftp)://[^\\s<>\"'()]+|(?:javascript|vbscript|data|tel|sms|smsto):[^\\s<>\"'()]+)"
    );

    // Phát hiện mẫu scheme tổng quát <scheme>:// ở đầu chuỗi (bắt mọi custom app scheme lạ như momo://, vcb://...)
    private static final Pattern GENERIC_CUSTOM_SCHEME_PATTERN = Pattern.compile(
            "(?i)\\b([a-z][a-z0-9+.-]{1,24})://[^\\s<>\"'()]+"
    );

    private static final Pattern SCHEME_PREFIX_PATTERN = Pattern.compile(
            "^([a-zA-Z][a-zA-Z0-9+.-]*):"
    );

    private static final Pattern INTERNAL_POST_PATH_PATTERN = Pattern.compile(
            "^/posts?/(\\d+)/?$"
    );

    private static final Pattern IPV4_PATTERN = Pattern.compile(
            "^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$"
    );

    @Nullable
    private final String trustedInternalHost;

    public DeepLinkSecurityValidator() {
        this("socialappbe-8tjc.onrender.com");
    }

    public DeepLinkSecurityValidator(@Nullable String trustedInternalHost) {
        this.trustedInternalHost = trustedInternalHost != null
                ? trustedInternalHost.trim().toLowerCase(Locale.US)
                : null;
    }

    /**
     * Pha 1 (Pre-publish): Quét toàn bộ liên kết trong tiêu đề và nội dung HTML bài viết trước khi đăng/sửa.
     */
    @NonNull
    public LinkValidationResult scanHtmlLinks(@Nullable String title, @Nullable String contentHtml) {
        Set<String> extractedUrls = new LinkedHashSet<>();

        if (contentHtml != null && !contentHtml.trim().isEmpty()) {
            Matcher hrefMatcher = HREF_ATTR_PATTERN.matcher(contentHtml);
            while (hrefMatcher.find()) {
                String href = firstNonNull(hrefMatcher.group(1), hrefMatcher.group(2), hrefMatcher.group(3));
                if (href != null) {
                    String decoded = decodeBasicHtmlEntities(href).trim();
                    if (!decoded.isEmpty()) {
                        extractedUrls.add(decoded);
                    }
                }
            }

            // Quét thêm URL / Deep Link dạng text thuần (loại bỏ thẻ HTML trước để không lặp thuộc tính <img src>)
            String plainBody = stripHtmlTags(contentHtml);
            collectPlainUris(plainBody, extractedUrls);
        }

        if (title != null && !title.trim().isEmpty()) {
            collectPlainUris(title, extractedUrls);
        }

        List<LinkViolation> violations = new ArrayList<>();
        for (String url : extractedUrls) {
            LinkViolation violation = validateSingleUrl(url);
            if (violation != null) {
                violations.add(violation);
            }
        }
        return new LinkValidationResult(violations);
    }

    /**
     * Kiểm tra một URL đơn lẻ theo chính sách bảo mật đăng bài.
     *
     * @return null nếu URL hợp lệ; ngược lại trả về {@link LinkViolation}.
     */
    @Nullable
    public LinkViolation validateSingleUrl(@Nullable String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return new LinkViolation("", LinkViolation.ViolationType.MALFORMED_URI,
                    "Liên kết rỗng hoặc không hợp lệ.");
        }

        String cleaned = stripControlChars(decodeBasicHtmlEntities(rawUrl)).trim();
        if (cleaned.isEmpty()) {
            return new LinkViolation(rawUrl, LinkViolation.ViolationType.MALFORMED_URI,
                    "Liên kết chứa ký tự điều khiển không hợp lệ.");
        }

        // Bắt sớm scheme trước khi URI.create() có thể ném ngoại lệ với javascript:, tel:, intent://...
        String detectedScheme = extractScheme(cleaned);
        if (detectedScheme == null) {
            return new LinkViolation(cleaned, LinkViolation.ViolationType.MALFORMED_URI,
                    "Liên kết thiếu giao thức https:// hợp lệ.");
        }

        if ("http".equals(detectedScheme)) {
            return new LinkViolation(cleaned, LinkViolation.ViolationType.INSECURE_HTTP_SCHEME,
                    "Không cho phép liên kết http:// chưa mã hóa; chỉ chấp nhận https://.");
        }

        if (BLOCKED_SCHEMES.contains(detectedScheme) || !ALLOWED_SCHEMES.contains(detectedScheme)) {
            return new LinkViolation(cleaned, LinkViolation.ViolationType.BLOCKED_SCHEME,
                    "Giao thức '" + detectedScheme + "://' không được phép (chặn Deep Link / scheme tùy chỉnh).");
        }

        URI uri;
        try {
            uri = URI.create(cleaned);
        } catch (IllegalArgumentException e) {
            return new LinkViolation(cleaned, LinkViolation.ViolationType.MALFORMED_URI,
                    "Cấu trúc URL không hợp lệ.");
        }

        if (uri.getRawUserInfo() != null && !uri.getRawUserInfo().isEmpty()) {
            return new LinkViolation(cleaned, LinkViolation.ViolationType.USERINFO_SPOOFING,
                    "URL chứa thông tin xác thực dạng 'user@host' có nguy cơ giả mạo tên miền (Phishing).");
        }

        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            return new LinkViolation(cleaned, LinkViolation.ViolationType.MALFORMED_URI,
                    "URL không chứa tên miền đích hợp lệ.");
        }

        String lowerHost = host.trim().toLowerCase(Locale.US);
        if (isPrivateOrLocalHost(lowerHost)) {
            return new LinkViolation(cleaned, LinkViolation.ViolationType.PRIVATE_HOST_SSRF,
                    "Không được phép liên kết tới địa chỉ nội bộ hoặc loopback (" + lowerHost + ").");
        }

        if (isPunycodeHost(lowerHost)) {
            return new LinkViolation(cleaned, LinkViolation.ViolationType.PUNYCODE_HOMOGLYPH,
                    "Tên miền sử dụng mã hóa Punycode (xn--) có nguy cơ giả mạo đồng hình.");
        }

        if (isShortenerHost(lowerHost)) {
            return new LinkViolation(cleaned, LinkViolation.ViolationType.SUSPICIOUS_SHORTENER,
                    "Không cho phép dùng dịch vụ rút gọn liên kết (" + lowerHost + ") che giấu đích đến.");
        }

        return null;
    }

    /**
     * Pha 2 (Runtime Guard trong PostDetailActivity): Kiểm tra URL trước khi mở bằng Chrome Custom Tabs.
     * Tuyệt đối chặn custom scheme / intent:// / file:// / javascript: và không cho phép fallback ACTION_VIEW.
     */
    @NonNull
    public OpenLinkDecision validateForOpen(@Nullable String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return OpenLinkDecision.block("Liên kết trống hoặc không hợp lệ.");
        }

        String cleaned = stripControlChars(decodeBasicHtmlEntities(rawUrl)).trim();
        if (cleaned.isEmpty()) {
            return OpenLinkDecision.block("Liên kết chứa ký tự điều khiển không hợp lệ.");
        }

        // Nếu người dùng/bài cũ viết domain thuần không có scheme (VD: "example.com/news"), chỉ tự gắn https://
        // khi chuỗi hoàn toàn không chứa dấu ':' trước dấu '/' đầu tiên (tránh che giấu custom scheme).
        String candidate = cleaned;
        String detectedScheme = extractScheme(candidate);
        if (detectedScheme == null) {
            int colonIdx = candidate.indexOf(':');
            int slashIdx = candidate.indexOf('/');
            if (colonIdx >= 0 && (slashIdx < 0 || colonIdx < slashIdx)) {
                return OpenLinkDecision.block("Liên kết có giao thức không hợp lệ và đã bị chặn.");
            }
            candidate = "https://" + candidate;
        }

        LinkViolation violation = validateSingleUrl(candidate);
        if (violation != null) {
            return OpenLinkDecision.block(violation.reasonVi);
        }

        URI uri = URI.create(candidate);
        String lowerHost = uri.getHost().toLowerCase(Locale.US);

        // Kiểm tra xem có phải liên kết trỏ tới chính bài viết nội bộ SocialApp không
        if (trustedInternalHost != null && trustedInternalHost.equalsIgnoreCase(lowerHost)) {
            String path = uri.getPath();
            if (path != null) {
                Matcher postMatcher = INTERNAL_POST_PATH_PATTERN.matcher(path);
                if (postMatcher.matches()) {
                    try {
                        int postId = Integer.parseInt(postMatcher.group(1));
                        if (postId > 0) {
                            return OpenLinkDecision.allowInternalPost(candidate, lowerHost, postId);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }

        return OpenLinkDecision.allowExternal(candidate, lowerHost);
    }

    private void collectPlainUris(@NonNull String text, @NonNull Set<String> out) {
        Matcher m1 = PLAIN_URI_PATTERN.matcher(text);
        while (m1.find()) {
            String found = trimTrailingPunctuation(m1.group(1));
            if (!found.isEmpty()) {
                out.add(found);
            }
        }
        Matcher m2 = GENERIC_CUSTOM_SCHEME_PATTERN.matcher(text);
        while (m2.find()) {
            String found = trimTrailingPunctuation(m2.group(0));
            if (!found.isEmpty()) {
                out.add(found);
            }
        }
    }

    @Nullable
    private static String extractScheme(@NonNull String url) {
        // Loại bỏ toàn bộ khoảng trắng chèn giữa tên scheme (kỹ thuật lách kiểu "java\tscript:")
        int colonIdx = url.indexOf(':');
        if (colonIdx <= 0) {
            return null;
        }
        String beforeColon = url.substring(0, colonIdx).replaceAll("\\s+", "");
        Matcher m = SCHEME_PREFIX_PATTERN.matcher(beforeColon + ":");
        if (m.find()) {
            return m.group(1).toLowerCase(Locale.US);
        }
        return null;
    }

    private static boolean isPrivateOrLocalHost(@NonNull String host) {
        String normalized = host;
        if (normalized.startsWith("[") && normalized.endsWith("]")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        if ("localhost".equals(normalized)
                || "::1".equals(normalized)
                || "0:0:0:0:0:0:0:1".equals(normalized)
                || normalized.endsWith(".localhost")
                || normalized.endsWith(".local")
                || normalized.endsWith(".internal")) {
            return true;
        }

        Matcher ipv4 = IPV4_PATTERN.matcher(normalized);
        if (ipv4.matches()) {
            try {
                int a = Integer.parseInt(ipv4.group(1));
                int b = Integer.parseInt(ipv4.group(2));
                int c = Integer.parseInt(ipv4.group(3));
                int d = Integer.parseInt(ipv4.group(4));
                if (a > 255 || b > 255 || c > 255 || d > 255) {
                    return true;
                }
                if (a == 0 || a == 10 || a == 127) return true;
                if (a == 169 && b == 254) return true;
                if (a == 192 && b == 168) return true;
                if (a == 172 && b >= 16 && b <= 31) return true;
            } catch (NumberFormatException e) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPunycodeHost(@NonNull String host) {
        String[] labels = host.split("\\.");
        for (String label : labels) {
            if (label.startsWith("xn--")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isShortenerHost(@NonNull String host) {
        if (SHORTENER_HOSTS.contains(host)) {
            return true;
        }
        for (String shortener : SHORTENER_HOSTS) {
            if (host.endsWith("." + shortener)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private static String stripHtmlTags(@NonNull String html) {
        return html.replaceAll("(?is)<[^>]+>", " ");
    }

    @NonNull
    private static String stripControlChars(@NonNull String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c >= 0x20 && c != 0x7F) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    @NonNull
    private static String decodeBasicHtmlEntities(@NonNull String input) {
        String decoded = input
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&#58;", ":")
                .replace("&#x3a;", ":")
                .replace("&#x3A;", ":");
        return decoded;
    }

    @NonNull
    private static String trimTrailingPunctuation(@NonNull String url) {
        int end = url.length();
        while (end > 0) {
            char c = url.charAt(end - 1);
            if (c == '.' || c == ',' || c == ';' || c == '!' || c == '?') {
                end--;
            } else {
                break;
            }
        }
        return url.substring(0, end);
    }

    @Nullable
    private static String firstNonNull(@Nullable String a, @Nullable String b, @Nullable String c) {
        if (a != null) return a;
        if (b != null) return b;
        return c;
    }
}
