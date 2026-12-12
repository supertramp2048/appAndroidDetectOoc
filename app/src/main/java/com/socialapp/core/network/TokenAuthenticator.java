package com.socialapp.core.network;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.socialapp.core.network.dto.AuthResponse;
import com.socialapp.core.network.dto.RefreshTokenRequest;
import com.socialapp.core.security.DeviceIdProvider;
import com.socialapp.core.session.SessionManager;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Authenticator;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.Route;

public class TokenAuthenticator implements Authenticator {

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    private final SessionManager sessionManager;
    private final DeviceIdProvider deviceIdProvider;
    private final String refreshUrl;
    @Nullable
    private final HmacSigningInterceptor hmacSigningInterceptor;
    private final OkHttpClient refreshClient;
    private final Gson gson = new Gson();
    private final Object refreshLock = new Object();

    public TokenAuthenticator(@NonNull SessionManager sessionManager,
                              @NonNull DeviceIdProvider deviceIdProvider,
                              @NonNull String baseUrl) {
        this(sessionManager, deviceIdProvider, baseUrl, null);
    }

    public TokenAuthenticator(@NonNull SessionManager sessionManager,
                              @NonNull DeviceIdProvider deviceIdProvider,
                              @NonNull String baseUrl,
                              @Nullable HmacSigningInterceptor hmacSigningInterceptor) {
        this.sessionManager = sessionManager;
        this.deviceIdProvider = deviceIdProvider;
        this.hmacSigningInterceptor = hmacSigningInterceptor;
        String normalizedBase = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
        this.refreshUrl = normalizedBase + "api/auth/refresh";
        OkHttpClient.Builder refreshClientBuilder = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS);
        if (hmacSigningInterceptor != null) {
            refreshClientBuilder.addInterceptor(hmacSigningInterceptor.asAppModeInterceptor());
        }
        this.refreshClient = refreshClientBuilder.build();
    }

    @Nullable
    @Override
    public Request authenticate(@Nullable Route route, @NonNull Response response) throws IOException {
        String path = response.request().url().encodedPath();
        if (path.endsWith("/api/auth/refresh")
                || path.endsWith("/api/login")
                || path.endsWith("/api/login/2fa-verify")
                || path.endsWith("/api/register")) {
            return null;
        }

        if (responseCount(response) >= 2) {
            return null;
        }

        String failedAuthHeader = response.request().header("Authorization");
        String failedToken = (failedAuthHeader != null && failedAuthHeader.startsWith("Bearer "))
                ? failedAuthHeader.substring("Bearer ".length()).trim()
                : null;

        synchronized (refreshLock) {
            String currentToken = sessionManager.getAuthToken();
            if (currentToken != null && !currentToken.trim().isEmpty()
                    && (failedToken == null || !currentToken.equals(failedToken))) {
                Request retriedRequest = response.request().newBuilder()
                        .header("Authorization", "Bearer " + currentToken)
                        .build();
                return hmacSigningInterceptor != null
                        ? hmacSigningInterceptor.signForRetry(retriedRequest)
                        : retriedRequest;
            }

            String refreshToken = sessionManager.getRefreshToken();
            if (refreshToken == null || refreshToken.trim().isEmpty()) {
                sessionManager.handleGlobalUnauthorized();
                return null;
            }

            String payload = gson.toJson(new RefreshTokenRequest(refreshToken));
            Request refreshRequest = new Request.Builder()
                    .url(refreshUrl)
                    .header("Accept", "application/json")
                    .header("X-Device-Id", deviceIdProvider.getDeviceId())
                    .header("X-Device-Name", deviceIdProvider.getDeviceName())
                    .post(RequestBody.create(payload, JSON))
                    .build();

            try (Response refreshResponse = refreshClient.newCall(refreshRequest).execute()) {
                if (refreshResponse.isSuccessful() && refreshResponse.body() != null) {
                    AuthResponse authResponse = gson.fromJson(refreshResponse.body().string(), AuthResponse.class);
                    String newAccessToken = authResponse != null ? authResponse.getEffectiveAccessToken() : null;
                    if (newAccessToken != null && !newAccessToken.trim().isEmpty()) {
                        sessionManager.updateTokens(newAccessToken, authResponse.refreshToken, authResponse.signingKey);
                        Request retriedRequest = response.request().newBuilder()
                                .header("Authorization", "Bearer " + newAccessToken)
                                .build();
                        return hmacSigningInterceptor != null
                                ? hmacSigningInterceptor.signForRetry(retriedRequest)
                                : retriedRequest;
                    }
                }
            } catch (Exception ignored) {
            }

            sessionManager.handleGlobalUnauthorized();
            return null;
        }
    }

    private static int responseCount(@NonNull Response response) {
        int count = 1;
        Response prior = response.priorResponse();
        while (prior != null) {
            count++;
            prior = prior.priorResponse();
        }
        return count;
    }
}
