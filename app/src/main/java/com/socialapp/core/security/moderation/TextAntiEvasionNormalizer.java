package com.socialapp.core.security.moderation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * [Kỹ thuật 2 - Tầng 1] Chuẩn hóa văn bản chống kỹ thuật lách bộ lọc (Anti-Evasion Normalization):
 * - Tách văn bản thuần từ HTML.
 * - Chuẩn hóa Unicode NFKC (khử fullwidth, ký tự toán học, tổ hợp lạ).
 * - Xóa ký tự ẩn độ rộng bằng 0 (zero-width characters, soft hyphen, bidi overrides).
 * - Khử ký tự đồng hình (Cyrillic/Greek homoglyphs -> Latin).
 * - Gộp khoảng trắng và ký tự lặp bất thường.
 */
public final class TextAntiEvasionNormalizer {

    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("(?is)<[^>]+>");
    private static final Pattern ZERO_WIDTH_PATTERN = Pattern.compile(
            "[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\uFEFF\\u00AD]"
    );
    private static final Pattern MULTI_SPACE_PATTERN = Pattern.compile("\\s+");
    private static final Pattern EXCESSIVE_REPEAT_PATTERN = Pattern.compile("([\\p{L}])\\1{2,}");

    private static final Map<Character, Character> HOMOGLYPH_MAP = new HashMap<>();

    static {
        // Cyrillic -> Latin homoglyphs phổ biến dùng để lách bộ lọc từ khóa
        HOMOGLYPH_MAP.put('\u0430', 'a'); // а
        HOMOGLYPH_MAP.put('\u0410', 'A'); // А
        HOMOGLYPH_MAP.put('\u0435', 'e'); // е
        HOMOGLYPH_MAP.put('\u0415', 'E'); // Е
        HOMOGLYPH_MAP.put('\u043E', 'o'); // о
        HOMOGLYPH_MAP.put('\u041E', 'O'); // О
        HOMOGLYPH_MAP.put('\u0440', 'p'); // р
        HOMOGLYPH_MAP.put('\u0420', 'P'); // Р
        HOMOGLYPH_MAP.put('\u0441', 'c'); // с
        HOMOGLYPH_MAP.put('\u0421', 'C'); // С
        HOMOGLYPH_MAP.put('\u0443', 'y'); // у
        HOMOGLYPH_MAP.put('\u0445', 'x'); // х
        HOMOGLYPH_MAP.put('\u0425', 'X'); // Х
        HOMOGLYPH_MAP.put('\u0456', 'i'); // і
        HOMOGLYPH_MAP.put('\u0406', 'I'); // І
        HOMOGLYPH_MAP.put('\u043A', 'k'); // к
        HOMOGLYPH_MAP.put('\u041A', 'K'); // К
        HOMOGLYPH_MAP.put('\u043C', 'm'); // м
        HOMOGLYPH_MAP.put('\u041C', 'M'); // М
        HOMOGLYPH_MAP.put('\u0442', 't'); // т
        HOMOGLYPH_MAP.put('\u0422', 'T'); // Т
        HOMOGLYPH_MAP.put('\u041D', 'H'); // Н
        HOMOGLYPH_MAP.put('\u0412', 'B'); // В

        // Greek -> Latin homoglyphs phổ biến
        HOMOGLYPH_MAP.put('\u03B1', 'a'); // α
        HOMOGLYPH_MAP.put('\u03BF', 'o'); // ο
        HOMOGLYPH_MAP.put('\u039F', 'O'); // Ο
        HOMOGLYPH_MAP.put('\u0391', 'A'); // Α
        HOMOGLYPH_MAP.put('\u0395', 'E'); // Ε
    }

    private TextAntiEvasionNormalizer() {
    }

    /**
     * Tách văn bản thuần từ tiêu đề + HTML và áp dụng đầy đủ các bước chuẩn hóa Anti-Evasion.
     */
    @NonNull
    public static String normalizeForPolicyScan(@Nullable String title, @Nullable String contentHtml) {
        StringBuilder combined = new StringBuilder();
        if (title != null && !title.trim().isEmpty()) {
            combined.append(title).append('\n');
        }
        if (contentHtml != null && !contentHtml.trim().isEmpty()) {
            combined.append(extractPlainText(contentHtml));
        }
        return normalizeText(combined.toString());
    }

    /**
     * Chuẩn hóa giữ nguyên chữ hoa/thường và số để quét PII/Token chính xác (chỉ bỏ HTML, NFKC và zero-width).
     */
    @NonNull
    public static String extractCleanPlainText(@Nullable String title, @Nullable String contentHtml) {
        StringBuilder combined = new StringBuilder();
        if (title != null && !title.trim().isEmpty()) {
            combined.append(title).append('\n');
        }
        if (contentHtml != null && !contentHtml.trim().isEmpty()) {
            combined.append(extractPlainText(contentHtml));
        }
        String nfkc = Normalizer.normalize(combined.toString(), Normalizer.Form.NFKC);
        String noZeroWidth = ZERO_WIDTH_PATTERN.matcher(nfkc).replaceAll("");
        return MULTI_SPACE_PATTERN.matcher(noZeroWidth).replaceAll(" ").trim();
    }

    @NonNull
    public static String normalizeText(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        // 1. Chuẩn hóa Unicode NFKC
        String step1 = Normalizer.normalize(raw, Normalizer.Form.NFKC);
        // 2. Xóa ký tự độ rộng bằng 0 & ký tự điều khiển ẩn
        String step2 = ZERO_WIDTH_PATTERN.matcher(step1).replaceAll("");
        // 3. Ánh xạ homoglyph Cyrillic/Greek -> Latin
        StringBuilder step3 = new StringBuilder(step2.length());
        for (int i = 0; i < step2.length(); i++) {
            char c = step2.charAt(i);
            Character mapped = HOMOGLYPH_MAP.get(c);
            step3.append(mapped != null ? mapped : c);
        }
        // 4. Đưa về chữ thường và gộp ký tự lặp kéo dài bất thường (VD: "lừaaaa" -> "lừa")
        String lower = step3.toString().toLowerCase(Locale.ROOT);
        String collapsedRepeats = EXCESSIVE_REPEAT_PATTERN.matcher(lower).replaceAll("$1");
        return MULTI_SPACE_PATTERN.matcher(collapsedRepeats).replaceAll(" ").trim();
    }

    @NonNull
    private static String extractPlainText(@NonNull String html) {
        String text = html
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
        return HTML_TAG_PATTERN.matcher(text).replaceAll(" ");
    }
}
