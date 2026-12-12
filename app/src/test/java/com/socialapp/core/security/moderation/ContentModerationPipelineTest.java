package com.socialapp.core.security.moderation;

import com.socialapp.core.network.AppError;

import org.junit.Before;
import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ContentModerationPipelineTest {

    private ContentModerationPipeline pipeline;

    @Before
    public void setUp() {
        pipeline = new ContentModerationPipeline();
    }

    @Test
    public void inspectBeforeSubmit_allowsCleanArticle() {
        ModerationResult result = pipeline.inspectBeforeSubmit(
                "Hướng dẫn bảo mật Android Keystore",
                "<p>Sử dụng AES/GCM giúp bảo vệ token cục bộ an toàn.</p>"
        );
        assertTrue(result.isAllowed());
        assertTrue(result.findings.isEmpty());
    }

    @Test
    public void inspectBeforeSubmit_detectsAndSanitizesXssPayload() {
        String rawHtml = "<p>Xin chào</p><script>alert(1)</script><img src=\"x\" onerror=\"steal()\">";
        ModerationResult result = pipeline.inspectBeforeSubmit("Bài thử", rawHtml);

        assertTrue(result.isRejected());
        assertFalse(result.sanitizedHtml.contains("<script>"));
        assertFalse(result.sanitizedHtml.contains("onerror"));
    }

    @Test
    public void escapeToParagraphHtml_escapesScriptTagsSafely() {
        String escaped = HtmlInputSanitizer.escapeToParagraphHtml("<script>alert('xss')</script>");
        assertEquals("<p>&lt;script&gt;alert(&#39;xss&#39;)&lt;/script&gt;</p>", escaped);
    }

    @Test
    public void antiEvasionNormalizer_catchesZeroWidthFullwidthAndHomoglyph() {
        // Chèn zero-width space (\u200B) trong từ + ký tự Cyrillic 'с' (\u0441), 'о' (\u043E)
        String obfuscated = "<p>\u0441huy\u200Bển kh\u043Eản nh\u200Bận thưởng ngay hôm nay!</p>";
        ModerationResult result = pipeline.inspectBeforeSubmit("Khuyến mãi", obfuscated);

        assertTrue(result.isRejected());
        assertEquals(ModerationResult.Category.SCAM_PHISHING, result.findings.get(0).category);

        // Chuỗi fullwidth Unicode (NFKC -> "chuyen khoan nhan thuong")
        String fullwidth = "<p>\uFF43\uFF48\uFF55\uFF59\uFF45\uFF4E \uFF4B\uFF48\uFF4F\uFF41\uFF4E \uFF4E\uFF48\uFF41\uFF4E \uFF54\uFF48\uFF55\uFF4F\uFF4E\uFF47</p>";
        ModerationResult nfkcResult = pipeline.inspectBeforeSubmit("Ưu đãi", fullwidth);
        assertTrue(nfkcResult.isRejected());
        assertEquals(ModerationResult.Category.SCAM_PHISHING, nfkcResult.findings.get(0).category);
    }

    @Test
    public void piiScanner_detectsCccdAndLuhnCardAndJwtSecret() {
        ModerationResult cccdResult = pipeline.inspectBeforeSubmit(
                "Hồ sơ",
                "<p>Số CCCD: 079203012345 của mình nhé.</p>"
        );
        assertTrue(cccdResult.isRejected());
        assertEquals(ModerationResult.Category.PII_SENSITIVE_DATA, cccdResult.findings.get(0).category);

        // Số thẻ thử nghiệm hợp lệ theo thuật toán Luhn
        assertTrue(PolicyAndPiiScanner.isValidLuhn("4111111111111111"));
        assertFalse(PolicyAndPiiScanner.isValidLuhn("4111111111111112"));

        ModerationResult cardResult = pipeline.inspectBeforeSubmit(
                "Thanh toán",
                "<p>Thẻ của tôi là 4111-1111-1111-1111</p>"
        );
        assertTrue(cardResult.isRejected());
        assertEquals(ModerationResult.Category.PII_SENSITIVE_DATA, cardResult.findings.get(0).category);

        ModerationResult tokenResult = pipeline.inspectBeforeSubmit(
                "Debug",
                "<p>Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U</p>"
        );
        assertTrue(tokenResult.isRejected());
        assertEquals(ModerationResult.Category.SECRET_TOKEN_LEAK, tokenResult.findings.get(0).category);
    }

    @Test
    public void formatServerModerationError_extractsModerationFieldMessage() {
        Map<String, List<String>> fieldErrors = new HashMap<>();
        fieldErrors.put("moderation", Collections.singletonList("AI phát hiện nội dung vi phạm chính sách (score 0.92)."));
        AppError error = AppError.validation(422, "Validation failed", fieldErrors);

        assertEquals(
                "AI phát hiện nội dung vi phạm chính sách (score 0.92).",
                pipeline.formatServerModerationError(error)
        );
    }
}
