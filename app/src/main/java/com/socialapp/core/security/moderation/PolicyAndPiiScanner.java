package com.socialapp.core.security.moderation;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * [Kỹ thuật 2 - Tầng 2] Bộ lọc quy tắc nhanh (Rule-based Policy) và phát hiện rò rỉ dữ liệu nhạy cảm (PII / DLP):
 * - Phát hiện cụm từ lừa đảo / cá độ / kích động vi phạm chính sách nghiêm trọng.
 * - Phát hiện rò rỉ số CCCD/CMND (12 chữ số kèm ngữ cảnh), số thẻ ngân hàng (xác thực thuật toán Luhn),
 *   và chuỗi khóa bí mật / Bearer JWT / API Key.
 */
public final class PolicyAndPiiScanner {

    private static final List<String> SCAM_PHRASES = Collections.unmodifiableList(Arrays.asList(
            "chuyển khoản nhận thưởng",
            "chuyen khoan nhan thuong",
            "nạp tiền nhận thưởng",
            "nap tien nhan thuong",
            "nhận quà miễn phí click",
            "tuyển cộng tác viên làm việc tại nhà thu nhập khủng",
            "cá độ bóng đá",
            "ca do bong da",
            "tài xỉu online",
            "tai xiu online",
            "đánh bạc trực tuyến",
            "vay tiền nóng không cần thế chấp",
            "bán tài khoản ngân hàng",
            "mua bán cccd"
    ));

    private static final List<String> SEVERE_POLICY_PHRASES = Collections.unmodifiableList(Arrays.asList(
            "mua bán ma túy",
            "mua ban ma tuy",
            "bán súng quân dụng",
            "chế tạo bom",
            "hướng dẫn chế tạo chất nổ",
            "mua bán vũ khí",
            "kích động khủng bố",
            "hack tài khoản ngân hàng",
            "bán phần mềm nghe lén"
    ));

    // CCCD Việt Nam: 12 chữ số đi kèm ngữ cảnh cccd/cmnd/căn cước
    private static final Pattern CCCD_CONTEXT_PATTERN = Pattern.compile(
            "(?i)\\b(?:cccd|cmnd|căn\\s*cước|can\\s*cuoc|số\\s*định\\s*danh)\\s*[:#\\-]?\\s*(\\d{12})\\b"
    );

    // Ứng viên số thẻ thanh toán (13-19 chữ số, có thể ngăn cách bởi khoảng trắng hoặc dấu gạch ngang)
    private static final Pattern PAYMENT_CARD_CANDIDATE_PATTERN = Pattern.compile(
            "(?<!\\d)((?:\\d[\\s-]?){13,19})(?!\\d)"
    );

    // Rò rỉ chuỗi bí mật / Bearer JWT / Private Key / API key phổ biến
    private static final Pattern SECRET_TOKEN_PATTERN = Pattern.compile(
            "(?i)(?:bearer\\s+[a-z0-9\\-_]{16,}\\.[a-z0-9\\-_]{16,}\\.[a-z0-9\\-_]{16,}|"
                    + "-----BEGIN\\s+(?:RSA\\s+)?PRIVATE\\s+KEY-----|"
                    + "\\b(?:sk_live_|ghp_|AIza)[A-Za-z0-9_\\-]{16,}\\b)"
    );

    private PolicyAndPiiScanner() {
    }

    @NonNull
    public static List<ModerationResult.Finding> scan(
            @NonNull String normalizedPolicyText,
            @NonNull String cleanPlainText
    ) {
        List<ModerationResult.Finding> findings = new ArrayList<>();

        // 1. Quét cụm từ lừa đảo / cá độ / phishing
        for (String phrase : SCAM_PHRASES) {
            if (normalizedPolicyText.contains(phrase)) {
                findings.add(new ModerationResult.Finding(
                        ModerationResult.Category.SCAM_PHISHING,
                        "Nội dung có dấu hiệu lừa đảo hoặc quảng bá cờ bạc trái phép",
                        phrase
                ));
                break;
            }
        }

        // 2. Quét cụm từ vi phạm chính sách nghiêm trọng
        for (String phrase : SEVERE_POLICY_PHRASES) {
            if (normalizedPolicyText.contains(phrase)) {
                findings.add(new ModerationResult.Finding(
                        ModerationResult.Category.POLICY_VIOLATION,
                        "Nội dung chứa từ khóa vi phạm nghiêm trọng chính sách cộng đồng",
                        phrase
                ));
                break;
            }
        }

        // 3. Quét rò rỉ CCCD (DLP)
        Matcher cccdMatcher = CCCD_CONTEXT_PATTERN.matcher(cleanPlainText);
        if (cccdMatcher.find()) {
            findings.add(new ModerationResult.Finding(
                    ModerationResult.Category.PII_SENSITIVE_DATA,
                    "Phát hiện rò rỉ số CCCD/CMND cá nhân trong bài viết",
                    maskDigits(cccdMatcher.group(1))
            ));
        }

        // 4. Quét rò rỉ số thẻ thanh toán hợp lệ theo thuật toán Luhn (DLP)
        Matcher cardMatcher = PAYMENT_CARD_CANDIDATE_PATTERN.matcher(cleanPlainText);
        while (cardMatcher.find()) {
            String digitsOnly = cardMatcher.group(1).replaceAll("[^0-9]", "");
            if (digitsOnly.length() >= 13 && digitsOnly.length() <= 19 && isValidLuhn(digitsOnly)) {
                findings.add(new ModerationResult.Finding(
                        ModerationResult.Category.PII_SENSITIVE_DATA,
                        "Phát hiện rò rỉ số thẻ thanh toán/ngân hàng trong bài viết",
                        maskDigits(digitsOnly)
                ));
                break;
            }
        }

        // 5. Quét rò rỉ Token / Private Key / API Key
        Matcher secretMatcher = SECRET_TOKEN_PATTERN.matcher(cleanPlainText);
        if (secretMatcher.find()) {
            findings.add(new ModerationResult.Finding(
                    ModerationResult.Category.SECRET_TOKEN_LEAK,
                    "Phát hiện chuỗi khóa bí mật / JWT Token / API Key nhạy cảm trong bài viết",
                    null
            ));
        }

        return findings;
    }

    /**
     * Thuật toán Luhn kiểm tra tính hợp lệ của số thẻ thanh toán (giảm cảnh báo giả với dãy số ngẫu nhiên).
     */
    public static boolean isValidLuhn(@NonNull String digits) {
        if (digits.length() < 13 || digits.length() > 19) {
            return false;
        }
        int sum = 0;
        boolean doubleDigit = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            char c = digits.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
            int d = c - '0';
            if (doubleDigit) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleDigit = !doubleDigit;
        }
        return sum > 0 && (sum % 10 == 0);
    }

    @NonNull
    private static String maskDigits(@NonNull String digits) {
        if (digits.length() <= 4) {
            return "****";
        }
        return "****" + digits.substring(digits.length() - 4);
    }
}
