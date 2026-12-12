package com.socialapp.core.security.exif;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ImageSanitizerHelperTest {

    @Test
    public void isAllowedMimeType_acceptsStandardImagesAndRejectsScripts() {
        assertTrue(ImageSanitizer.isAllowedMimeType("image/jpeg"));
        assertTrue(ImageSanitizer.isAllowedMimeType("image/png"));
        assertTrue(ImageSanitizer.isAllowedMimeType("image/webp"));
        assertTrue(ImageSanitizer.isAllowedMimeType("IMAGE/JPEG"));

        assertFalse(ImageSanitizer.isAllowedMimeType("image/svg+xml"));
        assertFalse(ImageSanitizer.isAllowedMimeType("text/html"));
        assertFalse(ImageSanitizer.isAllowedMimeType("application/x-php"));
        assertFalse(ImageSanitizer.isAllowedMimeType(null));
    }

    @Test
    public void isWithinLimits_blocksOversizedAndDecompressionBombImages() {
        assertTrue(ImageSanitizer.isWithinRawSizeLimit(5L * 1024L * 1024L));
        assertFalse(ImageSanitizer.isWithinRawSizeLimit(20L * 1024L * 1024L));
        assertFalse(ImageSanitizer.isWithinRawSizeLimit(0));

        assertTrue(ImageSanitizer.isWithinPixelLimit(4000, 3000));   // 12 MP
        assertFalse(ImageSanitizer.isWithinPixelLimit(10000, 10000)); // 100 MP (Decompression Bomb)
        assertFalse(ImageSanitizer.isWithinPixelLimit(-1, 500));
    }

    @Test
    public void calculateInSampleSize_scalesPowerOfTwoProperly() {
        assertEquals(1, ImageSanitizer.calculateInSampleSize(1200, 800, 2048));
        assertEquals(2, ImageSanitizer.calculateInSampleSize(4096, 3072, 2048));
        assertEquals(4, ImageSanitizer.calculateInSampleSize(4096, 4096, 1024));
    }

    @Test
    public void sanitizeConfigPresets_haveExpectedDimensions() {
        assertEquals(2048, SanitizeConfig.forPostImage().maxDimensionPx);
        assertEquals(1024, SanitizeConfig.forAvatar().maxDimensionPx);
        assertEquals(1600, SanitizeConfig.forCoverPhoto().maxDimensionPx);
    }
}
