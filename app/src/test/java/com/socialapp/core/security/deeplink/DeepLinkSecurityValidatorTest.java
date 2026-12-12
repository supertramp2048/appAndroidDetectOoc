package com.socialapp.core.security.deeplink;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class DeepLinkSecurityValidatorTest {

    private DeepLinkSecurityValidator validator;

    @Before
    public void setUp() {
        validator = new DeepLinkSecurityValidator("socialappbe-8tjc.onrender.com");
    }

    @Test
    public void scanHtmlLinks_allowsSafeHttpsLinks() {
        String html = "<p>Xem chi tiết tại <a href=\"https://vnexpress.net/tin-tuc\">VNExpress</a>.</p>";
        LinkValidationResult result = validator.scanHtmlLinks("Tin công nghệ", html);
        assertTrue(result.valid);
        assertFalse(result.hasViolations());
    }

    @Test
    public void scanHtmlLinks_blocksCustomDeepLinkSchemes() {
        String html = "<p><a href=\"socialapp://reset-password?token=abc\">Reset</a> "
                + "<a href=\"intent://scan/#Intent;scheme=zxing;end\">Intent</a> "
                + "<a href=\"tel:*21*0901234567#\">Call</a></p>";
        LinkValidationResult result = validator.scanHtmlLinks("Bài thử nghiệm", html);
        assertFalse(result.valid);
        assertEquals(3, result.violations.size());
        for (LinkViolation v : result.violations) {
            assertEquals(LinkViolation.ViolationType.BLOCKED_SCHEME, v.type);
        }
    }

    @Test
    public void validateSingleUrl_blocksJavascriptAndFileAndHttp() {
        LinkViolation js = validator.validateSingleUrl("javascript:alert(1)");
        assertNotNull(js);
        assertEquals(LinkViolation.ViolationType.BLOCKED_SCHEME, js.type);

        LinkViolation file = validator.validateSingleUrl("file:///etc/hosts");
        assertNotNull(file);
        assertEquals(LinkViolation.ViolationType.BLOCKED_SCHEME, file.type);

        LinkViolation http = validator.validateSingleUrl("http://example.com/news");
        assertNotNull(http);
        assertEquals(LinkViolation.ViolationType.INSECURE_HTTP_SCHEME, http.type);
    }

    @Test
    public void validateSingleUrl_blocksPhishingUserinfoPrivateIpPunycodeShortener() {
        assertEquals(
                LinkViolation.ViolationType.USERINFO_SPOOFING,
                validator.validateSingleUrl("https://google.com@evil.example/login").type
        );
        assertEquals(
                LinkViolation.ViolationType.PRIVATE_HOST_SSRF,
                validator.validateSingleUrl("https://127.0.0.1/admin").type
        );
        assertEquals(
                LinkViolation.ViolationType.PRIVATE_HOST_SSRF,
                validator.validateSingleUrl("https://192.168.1.10/router").type
        );
        assertEquals(
                LinkViolation.ViolationType.PUNYCODE_HOMOGLYPH,
                validator.validateSingleUrl("https://xn--pple-43d.com/verify").type
        );
        assertEquals(
                LinkViolation.ViolationType.SUSPICIOUS_SHORTENER,
                validator.validateSingleUrl("https://bit.ly/3xyzFake").type
        );
        assertNull(validator.validateSingleUrl("https://developer.android.com/training/app-links"));
    }

    @Test
    public void validateForOpen_routesInternalPostAndBlocksDangerousSchemes() {
        OpenLinkDecision internal = validator.validateForOpen("https://socialappbe-8tjc.onrender.com/posts/42");
        assertTrue(internal.allowed);
        assertTrue(internal.isInternalPost);
        assertEquals(42, internal.internalPostId);

        OpenLinkDecision external = validator.validateForOpen("https://openai.com/research");
        assertTrue(external.allowed);
        assertFalse(external.isInternalPost);
        assertEquals("openai.com", external.targetHost);

        OpenLinkDecision blocked = validator.validateForOpen("intent://evil/#Intent;end");
        assertFalse(blocked.allowed);
        assertNotNull(blocked.blockReason);
    }
}
