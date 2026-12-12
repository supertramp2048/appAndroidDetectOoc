package com.socialapp.core.network;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.socialapp.core.security.HmacClockSync;
import com.socialapp.core.security.HmacSigner;
import com.socialapp.core.session.SessionManager;

import java.io.IOException;
import java.util.UUID;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Interceptor ký số mọi HTTP request tới Laravel Backend bằng HMAC-SHA256
 * (Hybrid Dual-Scope: session signing_key sau đăng nhập, app secret khi chưa đăng nhập)
 * và tự động hiệu chỉnh độ lệch đồng hồ UTC khi nhận 403 HMAC_TIMESTAMP_EXPIRED.
 */
public class HmacSigningInterceptor implements Interceptor {

    private static final String TAG = "HmacSigningInterceptor";

    public static final String HEADER_VERSION = "X-Signature-Version";
    public static final String HEADER_MODE = "X-Signature-Mode";
    public static final String HEADER_TIMESTAMP = "X-Timestamp";
    public static final String HEADER_NONCE = "X-Nonce";
    public static final String HEADER_CONTENT_SHA256 = "X-Content-SHA256";
    public static final String HEADER_SIGNATURE = "X-Signature";
    public static final String HEADER_SERVER_TIME = "X-Server-Time";

    private static final String ERROR_TIMESTAMP_EXPIRED = "HMAC_TIMESTAMP_EXPIRED";
    private static final String ERROR_INVALID_SIGNATURE = "HMAC_INVALID_SIGNATURE";
    private static final String ERROR_MISSING_HEADERS = "HMAC_MISSING_HEADERS";

    @Nullable
    private final SessionManager sessionManager;
    @NonNull
    private final String appKey;
    @NonNull
    private final HmacClockSync clockSync;

    public HmacSigningInterceptor(
            @Nullable SessionManager sessionManager,
            @Nullable String appKey,
            @NonNull HmacClockSync clockSync
    ) {
        this.sessionManager = sessionManager;
        this.appKey = appKey != null ? appKey.trim() : "";
        this.clockSync = clockSync;
    }

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request baseRequest = chain.request();

        boolean hasBearer = hasBearerAuthorization(baseRequest);
        String sessionSigningKey = hasBearer && sessionManager != null ? sessionManager.getSigningKey() : null;
        if (sessionSigningKey != null && sessionSigningKey.isEmpty()) {
            sessionSigningKey = null;
        }

        String mode;
        String signingKey;
        if (hasBearer) {
            if (sessionSigningKey == null) {
                // Legacy Part-1 session without local signing_key: do not downgrade to app key.
                Response legacyResponse = chain.proceed(baseRequest);
                syncServerTimeHeader(legacyResponse);
                if (legacyResponse.code() == 403 && sessionManager != null) {
                    ErrorPayload error = peekHmacError(legacyResponse);
                    if (error != null && (ERROR_INVALID_SIGNATURE.equals(error.errorCode)
                            || ERROR_MISSING_HEADERS.equals(error.errorCode))) {
                        Log.w(TAG, "Legacy session rejected by HMAC enforce; clearing session for re-login.");
                        sessionManager.handleGlobalUnauthorized();
                    }
                }
                return legacyResponse;
            }
            mode = "session";
            signingKey = sessionSigningKey;
        } else {
            if (appKey.isEmpty()) {
                return chain.proceed(baseRequest);
            }
            mode = "app";
            signingKey = appKey;
        }

        String contentDigest = HmacSigner.computeContentDigest(baseRequest.body());
        String canonicalPath = HmacSigner.canonicalPath(baseRequest.url());
        String canonicalQuery = HmacSigner.canonicalQuery(baseRequest.url());

        Request signedRequest = buildSignedRequest(
                baseRequest,
                canonicalPath,
                canonicalQuery,
                contentDigest,
                mode,
                signingKey
        );

        Response response = chain.proceed(signedRequest);
        syncServerTimeHeader(response);

        if (response.code() == 403) {
            ErrorPayload error = peekHmacError(response);
            if (error != null && ERROR_TIMESTAMP_EXPIRED.equals(error.errorCode) && error.serverTime > 0L) {
                clockSync.updateFromServerTime(error.serverTime);
                response.close();

                Request retriedRequest = buildSignedRequest(
                        baseRequest,
                        canonicalPath,
                        canonicalQuery,
                        contentDigest,
                        mode,
                        signingKey
                );
                Response retryResponse = chain.proceed(retriedRequest);
                syncServerTimeHeader(retryResponse);
                return retryResponse;
            }
        }

        return response;
    }

    @NonNull
    public HmacSigningInterceptor asAppModeInterceptor() {
        return new HmacSigningInterceptor(null, this.appKey, this.clockSync);
    }

    @NonNull
    public Request signForRetry(@NonNull Request request) throws IOException {
        String mode;
        String signingKey;
        if (hasBearerAuthorization(request)) {
            String sessionSigningKey = sessionManager != null ? sessionManager.getSigningKey() : null;
            if (sessionSigningKey == null || sessionSigningKey.isEmpty()) {
                return request.newBuilder()
                        .removeHeader(HEADER_VERSION)
                        .removeHeader(HEADER_MODE)
                        .removeHeader(HEADER_TIMESTAMP)
                        .removeHeader(HEADER_NONCE)
                        .removeHeader(HEADER_CONTENT_SHA256)
                        .removeHeader(HEADER_SIGNATURE)
                        .build();
            }
            mode = "session";
            signingKey = sessionSigningKey;
        } else {
            if (appKey.isEmpty()) {
                return request;
            }
            mode = "app";
            signingKey = appKey;
        }

        String contentDigest = HmacSigner.computeContentDigest(request.body());
        String canonicalPath = HmacSigner.canonicalPath(request.url());
        String canonicalQuery = HmacSigner.canonicalQuery(request.url());
        return buildSignedRequest(
                request,
                canonicalPath,
                canonicalQuery,
                contentDigest,
                mode,
                signingKey
        );
    }

    @NonNull
    private Request buildSignedRequest(
            @NonNull Request baseRequest,
            @NonNull String canonicalPath,
            @NonNull String canonicalQuery,
            @NonNull String contentDigest,
            @NonNull String mode,
            @NonNull String signingKey
    ) {
        String timestamp = String.valueOf(clockSync.currentUnixSeconds());
        String nonce = UUID.randomUUID().toString().replace("-", "");

        String canonicalString = HmacSigner.buildCanonicalString(
                baseRequest.method(),
                canonicalPath,
                canonicalQuery,
                timestamp,
                nonce,
                contentDigest
        );
        String signature = HmacSigner.hmacSha256Hex(signingKey, canonicalString);

        return baseRequest.newBuilder()
                .header(HEADER_VERSION, HmacSigner.SIGNATURE_VERSION)
                .header(HEADER_MODE, mode)
                .header(HEADER_TIMESTAMP, timestamp)
                .header(HEADER_NONCE, nonce)
                .header(HEADER_CONTENT_SHA256, contentDigest)
                .header(HEADER_SIGNATURE, signature)
                .build();
    }

    private void syncServerTimeHeader(@NonNull Response response) {
        String headerVal = response.header(HEADER_SERVER_TIME);
        if (headerVal == null || headerVal.isEmpty()) {
            return;
        }
        try {
            long serverTime = Long.parseLong(headerVal.trim());
            clockSync.updateFromServerTime(serverTime);
        } catch (NumberFormatException ignored) {
        }
    }

    @Nullable
    private ErrorPayload peekHmacError(@NonNull Response response) {
        try {
            ResponseBody peeked = response.peekBody(4096L);
            String json = peeked.string();
            if (json.isEmpty()) {
                return null;
            }
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) {
                return null;
            }
            JsonObject obj = root.getAsJsonObject();
            String errorCode = obj.has("error_code") && !obj.get("error_code").isJsonNull()
                    ? obj.get("error_code").getAsString()
                    : null;
            long serverTime = obj.has("server_time") && !obj.get("server_time").isJsonNull()
                    ? obj.get("server_time").getAsLong()
                    : 0L;
            return new ErrorPayload(errorCode, serverTime);
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean hasBearerAuthorization(@NonNull Request request) {
        String auth = request.header("Authorization");
        return auth != null
                && auth.length() > 7
                && auth.regionMatches(true, 0, "Bearer ", 0, 7)
                && !auth.substring(7).trim().isEmpty();
    }

    private static final class ErrorPayload {
        @Nullable
        final String errorCode;
        final long serverTime;

        ErrorPayload(@Nullable String errorCode, long serverTime) {
            this.errorCode = errorCode;
            this.serverTime = serverTime;
        }
    }
}
