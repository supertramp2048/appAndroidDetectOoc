package com.socialapp.core.security;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import okhttp3.HttpUrl;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okio.Buffer;
import okio.BufferedSink;
import okio.Okio;
import okio.Sink;
import okio.Timeout;

/**
 * Thực thi chuẩn hóa Request (Canonical String v1, RFC 3986 Query, multipart-v1) và ký HMAC-SHA256.
 */
public final class HmacSigner {

    public static final String SIGNATURE_VERSION = "v1";
    public static final String EMPTY_BODY_SHA256 =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
    public static final String MULTIPART_V1_PREFIX = "multipart-v1:";

    private static final char[] HEX_UPPER = "0123456789ABCDEF".toCharArray();
    private static final char[] HEX_LOWER = "0123456789abcdef".toCharArray();

    private static final Pattern DISPOSITION_NAME_QUOTED =
            Pattern.compile("(?i)(?:^|;\\s*)name\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern DISPOSITION_NAME_UNQUOTED =
            Pattern.compile("(?i)(?:^|;\\s*)name\\s*=\\s*([^;\\s]+)");
    private static final Pattern DISPOSITION_FILENAME =
            Pattern.compile("(?i)(?:^|;\\s*)filename\\*?\\s*=");

    private HmacSigner() {
    }

    @NonNull
    public static String canonicalPath(@NonNull HttpUrl url) {
        String path = url.encodedPath();
        if (path.isEmpty()) {
            return "/";
        }
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    @NonNull
    public static String canonicalQuery(@NonNull HttpUrl url) {
        String rawQuery = url.encodedQuery();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return "";
        }

        List<String> pairs = new ArrayList<>();
        String[] segments = rawQuery.split("&", -1);
        for (String segment : segments) {
            if (segment.isEmpty()) {
                continue;
            }

            int eqIdx = segment.indexOf('=');
            String rawKey;
            String rawValue;
            if (eqIdx < 0) {
                rawKey = segment;
                rawValue = "";
            } else {
                rawKey = segment.substring(0, eqIdx);
                rawValue = segment.substring(eqIdx + 1);
            }

            String decodedKey = percentDecodeQueryComponent(rawKey);
            String decodedValue = percentDecodeQueryComponent(rawValue);
            pairs.add(rfc3986Encode(decodedKey) + "=" + rfc3986Encode(decodedValue));
        }

        Collections.sort(pairs);
        return String.join("&", pairs);
    }

    @NonNull
    public static String rfc3986Encode(@Nullable String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte rawByte : bytes) {
            int b = rawByte & 0xFF;
            if ((b >= 'A' && b <= 'Z')
                    || (b >= 'a' && b <= 'z')
                    || (b >= '0' && b <= '9')
                    || b == '-'
                    || b == '.'
                    || b == '_'
                    || b == '~') {
                out.append((char) b);
            } else {
                out.append('%');
                out.append(HEX_UPPER[(b >>> 4) & 0x0F]);
                out.append(HEX_UPPER[b & 0x0F]);
            }
        }
        return out.toString();
    }

    @NonNull
    public static String computeContentDigest(@Nullable RequestBody body) throws IOException {
        if (body == null) {
            return EMPTY_BODY_SHA256;
        }
        if (body instanceof MultipartBody) {
            return computeMultipartDigest((MultipartBody) body);
        }
        if (body.isOneShot()) {
            return EMPTY_BODY_SHA256;
        }
        return hashRequestBody(body);
    }

    @NonNull
    public static String buildCanonicalString(
            @NonNull String method,
            @NonNull String canonicalPath,
            @NonNull String canonicalQuery,
            @NonNull String timestamp,
            @NonNull String nonce,
            @NonNull String contentSha256
    ) {
        return method.toUpperCase(java.util.Locale.US)
                + "\n"
                + canonicalPath
                + "\n"
                + canonicalQuery
                + "\n"
                + timestamp
                + "\n"
                + nonce
                + "\n"
                + contentSha256;
    }

    @NonNull
    public static String hmacSha256Hex(@NonNull String key, @NonNull String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec secretKey = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(secretKey);
            return toHexLower(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    @NonNull
    public static String sha256Hex(@NonNull byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return toHexLower(md.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    @NonNull
    private static String computeMultipartDigest(@NonNull MultipartBody multipartBody) throws IOException {
        List<String> entries = new ArrayList<>();
        for (MultipartBody.Part part : multipartBody.parts()) {
            String disposition = part.headers() != null ? part.headers().get("Content-Disposition") : null;
            String partName = extractPartName(disposition);
            boolean isFilePart = disposition != null && DISPOSITION_FILENAME.matcher(disposition).find();

            if (isFilePart) {
                String fileSha256 = hashRequestBody(part.body());
                entries.add("file:" + rfc3986Encode(partName) + "=" + fileSha256);
            } else {
                Buffer buffer = new Buffer();
                part.body().writeTo(buffer);
                String fieldValue = buffer.readUtf8();
                entries.add("field:" + rfc3986Encode(partName) + "=" + rfc3986Encode(fieldValue));
            }
        }

        Collections.sort(entries);
        String manifest = String.join("\n", entries);
        return MULTIPART_V1_PREFIX + sha256Hex(manifest.getBytes(StandardCharsets.UTF_8));
    }

    @NonNull
    private static String extractPartName(@Nullable String disposition) {
        if (disposition == null || disposition.isEmpty()) {
            return "";
        }
        Matcher quoted = DISPOSITION_NAME_QUOTED.matcher(disposition);
        if (quoted.find()) {
            String group = quoted.group(1);
            return group != null ? group : "";
        }
        Matcher unquoted = DISPOSITION_NAME_UNQUOTED.matcher(disposition);
        if (unquoted.find()) {
            String group = unquoted.group(1);
            return group != null ? group : "";
        }
        return "";
    }

    @NonNull
    private static String hashRequestBody(@NonNull RequestBody body) throws IOException {
        try {
            DigestSink digestSink = new DigestSink();
            try (BufferedSink bufferedSink = Okio.buffer(digestSink)) {
                body.writeTo(bufferedSink);
                bufferedSink.flush();
            }
            return digestSink.hexLower();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    @NonNull
    private static String percentDecodeQueryComponent(@NonNull String raw) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(raw.length());
        int len = raw.length();
        for (int i = 0; i < len; i++) {
            char ch = raw.charAt(i);
            if (ch == '+') {
                bytes.write(' ');
            } else if (ch == '%' && i + 2 < len) {
                int hi = Character.digit(raw.charAt(i + 1), 16);
                int lo = Character.digit(raw.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    bytes.write((hi << 4) | lo);
                    i += 2;
                } else {
                    writeUtf8Char(bytes, ch);
                }
            } else {
                writeUtf8Char(bytes, ch);
            }
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void writeUtf8Char(@NonNull ByteArrayOutputStream out, char ch) {
        if (ch < 0x80) {
            out.write(ch);
        } else {
            byte[] encoded = String.valueOf(ch).getBytes(StandardCharsets.UTF_8);
            out.write(encoded, 0, encoded.length);
        }
    }

    @NonNull
    private static String toHexLower(@NonNull byte[] bytes) {
        char[] chars = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            chars[i * 2] = HEX_LOWER[v >>> 4];
            chars[i * 2 + 1] = HEX_LOWER[v & 0x0F];
        }
        return new String(chars);
    }

    private static final class DigestSink implements Sink {
        private final MessageDigest digest;
        private final byte[] scratch = new byte[8192];

        DigestSink() throws NoSuchAlgorithmException {
            this.digest = MessageDigest.getInstance("SHA-256");
        }

        @Override
        public void write(@NonNull Buffer source, long byteCount) throws IOException {
            long remaining = byteCount;
            while (remaining > 0L) {
                int toRead = (int) Math.min(remaining, scratch.length);
                int read = source.read(scratch, 0, toRead);
                if (read == -1) {
                    throw new EOFException("Unexpected EOF while hashing request body");
                }
                digest.update(scratch, 0, read);
                remaining -= read;
            }
        }

        @Override
        public void flush() {
        }

        @NonNull
        @Override
        public Timeout timeout() {
            return Timeout.NONE;
        }

        @Override
        public void close() {
        }

        @NonNull
        String hexLower() {
            return toHexLower(digest.digest());
        }
    }
}
