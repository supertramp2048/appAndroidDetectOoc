package com.socialapp.core.security.exif;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * [Kỹ thuật 3] Xóa bỏ Metadata ảnh (EXIF Data Stripping) ngay trên thiết bị Android trước khi upload.
 *
 * Quy trình 6 bước theo nguyên tắc Data Minimization:
 * 1. Kiểm tra MIME type hợp lệ (JPEG/PNG/WebP) và giới hạn dung lượng tệp gốc (<= 15MB).
 * 2. Decode biên kích thước (inJustDecodeBounds=true) kiểm tra tổng pixel <= 50MP (chống Decompression Bomb).
 * 3. Đọc thẻ ExifInterface.TAG_ORIENTATION và tính inSampleSize phù hợp.
 * 4. Decode Bitmap và áp dụng Matrix xoay/lật đúng hướng hiển thị gốc.
 * 5. Mã hóa lại pixel bằng Bitmap.compress() ra file tạm trong getCacheDir() -> xóa sạch 100% EXIF,
 *    GPS, MakerNote, XMP, IPTC, ICC Profile và ảnh thumbnail nhúng.
 * 6. Cung cấp deleteTempFile() để dọn sạch file tạm sau khi upload hoàn tất (Cache Hygiene).
 */
public final class ImageSanitizer {

    private static final String TAG = "ImageSanitizer";

    public static final long MAX_RAW_BYTES = 15L * 1024L * 1024L; // 15 MB
    public static final long MAX_INPUT_PIXELS = 50_000_000L;      // 50 MP

    private static final Set<String> ALLOWED_MIME_TYPES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp"
    )));

    public static final class ImageSanitizeException extends Exception {
        public ImageSanitizeException(@NonNull String message) {
            super(message);
        }

        public ImageSanitizeException(@NonNull String message, @Nullable Throwable cause) {
            super(message, cause);
        }
    }

    public interface SanitizeCallback {
        void onSuccess(@NonNull SanitizedImageResult result);

        void onError(@NonNull String errorMessage);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "SocialApp-ImageSanitizer");
        t.setDaemon(true);
        return t;
    });

    /**
     * Thực thi làm sạch EXIF trên luồng nền và trả kết quả về Main Thread (không chặn UI).
     */
    public void sanitizeAsync(
            @NonNull Context context,
            @NonNull Uri uri,
            @NonNull SanitizeConfig config,
            @NonNull SanitizeCallback callback
    ) {
        Context appContext = context.getApplicationContext();
        Handler mainHandler = new Handler(Looper.getMainLooper());
        executor.execute(() -> {
            try {
                SanitizedImageResult result = sanitize(appContext, uri, config);
                mainHandler.post(() -> callback.onSuccess(result));
            } catch (ImageSanitizeException e) {
                mainHandler.post(() -> callback.onError(e.getMessage() != null ? e.getMessage() : "Không thể xử lý ảnh."));
            } catch (Throwable t) {
                Log.e(TAG, "Unexpected error while sanitizing image", t);
                mainHandler.post(() -> callback.onError("Lỗi xử lý ảnh an toàn: " + t.getMessage()));
            }
        });
    }

    /**
     * Quy trình làm sạch ảnh đồng bộ (chỉ gọi từ Background Thread).
     */
    @NonNull
    public SanitizedImageResult sanitize(
            @NonNull Context context,
            @NonNull Uri uri,
            @NonNull SanitizeConfig config
    ) throws ImageSanitizeException {
        ContentResolver resolver = context.getContentResolver();

        // Bước 1: Kiểm tra MIME type & dung lượng gốc
        validateMimeAndSize(resolver, uri);

        // Bước 2: Đọc kích thước biên (chống OutOfMemoryError / Decompression Bomb)
        BitmapFactory.Options boundsOpts = new BitmapFactory.Options();
        boundsOpts.inJustDecodeBounds = true;
        try (InputStream boundsStream = resolver.openInputStream(uri)) {
            if (boundsStream == null) {
                throw new ImageSanitizeException("Không thể mở dữ liệu ảnh từ thiết bị.");
            }
            BitmapFactory.decodeStream(boundsStream, null, boundsOpts);
        } catch (IOException e) {
            throw new ImageSanitizeException("Không thể đọc kích thước ảnh.", e);
        }

        int rawWidth = boundsOpts.outWidth;
        int rawHeight = boundsOpts.outHeight;
        if (rawWidth <= 0 || rawHeight <= 0) {
            throw new ImageSanitizeException("Tệp đã chọn không phải là hình ảnh hợp lệ.");
        }
        if (!isWithinPixelLimit(rawWidth, rawHeight)) {
            throw new ImageSanitizeException("Độ phân giải ảnh vượt quá giới hạn an toàn (tối đa 50MP).");
        }

        // Bước 3: Đọc thẻ EXIF Orientation trước khi re-encode xóa sạch metadata
        int orientation = readOrientation(resolver, uri);
        int inSampleSize = calculateInSampleSize(rawWidth, rawHeight, config.maxDimensionPx);

        // Bước 4: Giải mã Bitmap & áp dụng Matrix xoay đúng chiều hiển thị
        BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
        decodeOpts.inSampleSize = inSampleSize;
        decodeOpts.inPreferredConfig = Bitmap.Config.ARGB_8888;

        Bitmap decodedBitmap;
        try (InputStream decodeStream = resolver.openInputStream(uri)) {
            if (decodeStream == null) {
                throw new ImageSanitizeException("Không thể đọc tệp ảnh để xử lý.");
            }
            decodedBitmap = BitmapFactory.decodeStream(decodeStream, null, decodeOpts);
        } catch (IOException e) {
            throw new ImageSanitizeException("Lỗi giải mã ảnh.", e);
        }

        if (decodedBitmap == null) {
            throw new ImageSanitizeException("Không thể giải mã nội dung hình ảnh.");
        }

        Bitmap orientedBitmap = null;
        Bitmap finalBitmap = null;
        File cleanFile = new File(
                context.getCacheDir(),
                config.filePrefix + UUID.randomUUID().toString() + ".jpg"
        );

        try {
            orientedBitmap = applyOrientationMatrix(decodedBitmap, orientation);
            if (orientedBitmap != decodedBitmap) {
                decodedBitmap.recycle();
                decodedBitmap = null;
            }

            finalBitmap = scaleDownIfNeeded(orientedBitmap, config.maxDimensionPx);
            if (finalBitmap != orientedBitmap) {
                orientedBitmap.recycle();
                orientedBitmap = null;
            }

            // Bước 5: Re-encode từ dữ liệu pixel thuần -> xóa tuyệt đối 100% EXIF, GPS, XMP, IPTC, Thumbnail
            try (FileOutputStream out = new FileOutputStream(cleanFile)) {
                boolean compressed = finalBitmap.compress(Bitmap.CompressFormat.JPEG, config.jpegQuality, out);
                out.flush();
                if (!compressed) {
                    deleteTempFile(cleanFile);
                    throw new ImageSanitizeException("Không thể mã hóa lại ảnh sạch metadata.");
                }
            } catch (IOException e) {
                deleteTempFile(cleanFile);
                throw new ImageSanitizeException("Không thể ghi tệp ảnh tạm đã làm sạch.", e);
            }

            int outWidth = finalBitmap.getWidth();
            int outHeight = finalBitmap.getHeight();
            long cleanBytes = cleanFile.length();
            return new SanitizedImageResult(cleanFile, outWidth, outHeight, cleanBytes, orientation);
        } finally {
            if (finalBitmap != null && !finalBitmap.isRecycled()) {
                finalBitmap.recycle();
            }
            if (orientedBitmap != null && !orientedBitmap.isRecycled()) {
                orientedBitmap.recycle();
            }
            if (decodedBitmap != null && !decodedBitmap.isRecycled()) {
                decodedBitmap.recycle();
            }
        }
    }

    /**
     * Bước 6 (Cache Hygiene): Xóa tệp tạm đã dùng cho upload khỏi getCacheDir().
     */
    public void deleteTempFile(@Nullable File file) {
        if (file == null || !file.exists()) {
            return;
        }
        try {
            if (!file.delete()) {
                file.deleteOnExit();
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to delete temp sanitized image: " + file.getName(), e);
        }
    }

    private void validateMimeAndSize(@NonNull ContentResolver resolver, @NonNull Uri uri)
            throws ImageSanitizeException {
        String mimeType = resolver.getType(uri);
        if (mimeType != null && !isAllowedMimeType(mimeType)) {
            throw new ImageSanitizeException(
                    "Định dạng ảnh không được hỗ trợ (" + mimeType + "). Chỉ chấp nhận JPEG, PNG hoặc WebP."
            );
        }

        long fileSize = queryFileSize(resolver, uri);
        if (fileSize > 0 && !isWithinRawSizeLimit(fileSize)) {
            throw new ImageSanitizeException("Dung lượng ảnh gốc vượt quá giới hạn 15MB.");
        }
    }

    private long queryFileSize(@NonNull ContentResolver resolver, @NonNull Uri uri) {
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !cursor.isNull(idx)) {
                    return cursor.getLong(idx);
                }
            }
        } catch (Exception ignored) {
        }
        return -1L;
    }

    private int readOrientation(@NonNull ContentResolver resolver, @NonNull Uri uri) {
        try (InputStream exifStream = resolver.openInputStream(uri)) {
            if (exifStream != null) {
                ExifInterface exif = new ExifInterface(exifStream);
                return exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                );
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not read EXIF orientation; defaulting to NORMAL", e);
        }
        return ExifInterface.ORIENTATION_NORMAL;
    }

    @NonNull
    private Bitmap applyOrientationMatrix(@NonNull Bitmap source, int orientation) {
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.setScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.setRotate(180f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.setRotate(180f);
                matrix.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                matrix.setRotate(90f);
                matrix.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.setRotate(90f);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                matrix.setRotate(-90f);
                matrix.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.setRotate(270f);
                break;
            case ExifInterface.ORIENTATION_NORMAL:
            case ExifInterface.ORIENTATION_UNDEFINED:
            default:
                return source;
        }
        return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
    }

    @NonNull
    private Bitmap scaleDownIfNeeded(@NonNull Bitmap source, int maxDimensionPx) {
        int width = source.getWidth();
        int height = source.getHeight();
        int longest = Math.max(width, height);
        if (maxDimensionPx <= 0 || longest <= maxDimensionPx) {
            return source;
        }
        float ratio = (float) maxDimensionPx / (float) longest;
        int targetW = Math.max(1, Math.round(width * ratio));
        int targetH = Math.max(1, Math.round(height * ratio));
        return Bitmap.createScaledBitmap(source, targetW, targetH, true);
    }

    // ==================== Pure-JVM Testable Helpers ====================

    public static boolean isAllowedMimeType(@Nullable String mimeType) {
        if (mimeType == null) {
            return false;
        }
        return ALLOWED_MIME_TYPES.contains(mimeType.trim().toLowerCase(Locale.US));
    }

    public static boolean isWithinRawSizeLimit(long sizeBytes) {
        return sizeBytes > 0 && sizeBytes <= MAX_RAW_BYTES;
    }

    public static boolean isWithinPixelLimit(int width, int height) {
        if (width <= 0 || height <= 0) {
            return false;
        }
        long pixels = (long) width * (long) height;
        return pixels > 0 && pixels <= MAX_INPUT_PIXELS;
    }

    public static int calculateInSampleSize(int width, int height, int maxDimensionPx) {
        int inSampleSize = 1;
        if (width <= 0 || height <= 0 || maxDimensionPx <= 0) {
            return inSampleSize;
        }
        while ((width / (inSampleSize * 2)) >= maxDimensionPx
                || (height / (inSampleSize * 2)) >= maxDimensionPx) {
            inSampleSize *= 2;
        }
        return inSampleSize;
    }
}
